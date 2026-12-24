package com.victorious.victorroot

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.net.ssl.HttpsURLConnection

// Optional module catalog. A listing is accepted only when its detached P-256 signature
// matches a publisher key the owner entered, it is current, and it is not older than the
// last listing accepted for that key. Network use happens only on an explicit tap.

internal const val INDEX_LIMIT = 1024 * 1024
internal const val SIGNATURE_LIMIT = 72
internal const val ARTIFACT_LIMIT = 64L * 1024 * 1024
internal const val MAX_LIFETIME_SECONDS = 90L * 24 * 3600
private const val CLOCK_SKEW_SECONDS = 300L
private const val SIGNING_CONTEXT = "VictorRootCatalog/v1\u0000"

internal data class CatalogModule(
    val id: String, val name: String, val version: String, val versionCode: Long,
    val url: String, val sha256: String, val size: Long, val changelog: String
)

internal data class Catalog(
    val publisher: String, val issued: Long, val expires: Long,
    val modules: List<CatalogModule>, val keySha256: String, val indexSha256: String
)

private val catalogModuleId = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")
private val hex64 = Regex("[0-9a-f]{64}")
private val digits = Regex("0|[1-9][0-9]{0,15}")

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Accepts only an https URL with a host, no user info and no fragment. */
internal fun checkUrl(text: String): URL {
    require(text.length in 9..512 && text.none { it.isWhitespace() || it.isISOControl() })
    val uri = URI(text)
    require(uri.scheme == "https" && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null && uri.rawFragment == null)
    return uri.toURL()
}

internal fun decodePublisherKey(base64: String): ECPublicKey {
    val bytes = try {
        java.util.Base64.getDecoder().decode(base64.trim())
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("Key is not base64", e)
    }
    require(bytes.size in 60..120)
    val key = try {
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes)) as? ECPublicKey
    } catch (e: java.security.GeneralSecurityException) {
        null
    } ?: throw IllegalArgumentException("Not an EC public key")
    val expected = AlgorithmParameters.getInstance("EC").apply {
        init(ECGenParameterSpec("secp256r1"))
    }.getParameterSpec(ECParameterSpec::class.java)
    val actual = key.params
    require(actual.curve == expected.curve && actual.generator == expected.generator &&
        actual.order == expected.order && actual.cofactor == expected.cofactor) { "Expected a P-256 key" }
    return key
}

internal fun verifyCatalog(index: ByteArray, signature: ByteArray, key: ECPublicKey) {
    require(index.size in 1..INDEX_LIMIT && signature.size in 8..SIGNATURE_LIMIT)
    val verifier = Signature.getInstance("SHA256withECDSA")
    verifier.initVerify(key)
    verifier.update(SIGNING_CONTEXT.toByteArray(Charsets.US_ASCII))
    verifier.update(index)
    val ok = try {
        verifier.verify(signature)
    } catch (e: java.security.SignatureException) {
        false
    }
    require(ok) { "Signature does not match the saved publisher key" }
}

private fun JsonReader.value(depth: Int): Any {
    require(depth <= 3) { "Excessive nesting" }
    return when (peek()) {
        JsonToken.BEGIN_OBJECT -> {
            beginObject()
            val fields = linkedMapOf<String, Any>()
            while (hasNext()) {
                val key = nextName()
                require(fields.size < 16 && key !in fields) { "Duplicate or extra field" }
                fields[key] = value(depth + 1)
            }
            endObject()
            fields
        }
        JsonToken.BEGIN_ARRAY -> {
            beginArray()
            val entries = mutableListOf<Any>()
            while (hasNext()) {
                require(entries.size < 200) { "Too many entries" }
                entries.add(value(depth + 1))
            }
            endArray()
            entries
        }
        JsonToken.NUMBER -> nextString().also { require(digits.matches(it)) }.toLong()
        JsonToken.STRING -> nextString()
        else -> throw IllegalArgumentException("Unsupported JSON value")
    }
}

private fun Any?.fields(vararg keys: String): Map<String, Any> {
    require(this is Map<*, *> && this.keys == keys.toSet()) { "Unexpected fields" }
    return entries.associate { (k, v) -> k as String to requireNotNull(v) }
}

private fun Map<String, Any>.number(key: String) = requireNotNull(this[key] as? Long)

private fun Map<String, Any>.text(key: String, max: Int, lines: Boolean = false): String {
    val value = requireNotNull(this[key] as? String)
    require(value.length <= max && (lines || value.isNotBlank()) && value.trim() == value)
    require(value.none { (it.isISOControl() && !(lines && it == '\n')) || Character.getType(it) == Character.FORMAT.toInt() })
    return value
}

/**
 * Throws IllegalArgumentException for any invalid, unsigned, expired or rolled-back listing.
 * [lastIssued] is the newest issue time already accepted for this key, or null.
 */
internal fun parseCatalog(index: ByteArray, signature: ByteArray, keyBase64: String,
                          nowSeconds: Long, lastIssued: Long?): Catalog {
    val key = decodePublisherKey(keyBase64)
    verifyCatalog(index, signature, key)
    val text = try {
        index.decodeToString(throwOnInvalidSequence = true)
    } catch (e: CharacterCodingException) {
        throw IllegalArgumentException("Listing is not UTF-8", e)
    }
    require(!text.startsWith('\uFEFF'))
    val parsed = try {
        JsonReader(StringReader(text)).use { reader ->
            reader.strictness = Strictness.STRICT
            reader.value(0).also { require(reader.peek() == JsonToken.END_DOCUMENT) { "Trailing data" } }
        }
    } catch (e: IOException) {
        throw IllegalArgumentException("Listing is not valid JSON", e)
    }
    val root = parsed.fields("schema", "publisher", "issued", "expires", "modules")
    require(root.number("schema") == 1L) { "Unsupported listing version" }
    val issued = root.number("issued")
    val expires = root.number("expires")
    require(issued <= nowSeconds + CLOCK_SKEW_SECONDS) { "Listing is dated in the future" }
    require(expires > nowSeconds) { "Listing has expired" }
    require(expires > issued && expires - issued <= MAX_LIFETIME_SECONDS) { "Listing lifetime is too long" }
    require(lastIssued == null || issued >= lastIssued) { "Listing is older than one already accepted" }
    val list = requireNotNull(root["modules"] as? List<*>)
    val ids = HashSet<String>()
    val modules = list.map { entry ->
        val m = entry.fields("id", "name", "version", "versionCode", "url", "sha256", "size", "changelog")
        val id = m.text("id", 64).also { require(catalogModuleId.matches(it) && ids.add(it.lowercase())) }
        val url = m.text("url", 512).also { checkUrl(it) }
        val size = m.number("size").also { require(it in 1..ARTIFACT_LIMIT) }
        CatalogModule(id, m.text("name", 80), m.text("version", 40), m.number("versionCode"), url,
            m.text("sha256", 64).also { require(hex64.matches(it)) }, size, m.text("changelog", 2000, lines = true))
    }
    return Catalog(root.text("publisher", 80), issued, expires, modules.sortedBy { it.name.lowercase() },
        sha256Hex(key.encoded), sha256Hex(index))
}

/**
 * GET over https only. Follows at most three redirects, each rechecked as https. Never sends
 * cookies or credentials. Calls [sink] with each chunk and fails once more than [limit] bytes arrive.
 */
internal fun download(url: String, limit: Long, sink: (ByteArray, Int) -> Unit) {
    var target = checkUrl(url)
    repeat(4) { hop ->
        val connection = target.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept-Encoding", "identity")
            val code = connection.responseCode
            if (code in 300..399) {
                require(hop < 3) { "Too many redirects" }
                val location = requireNotNull(connection.getHeaderField("Location")) { "Redirect without a location" }
                target = checkUrl(URI(target.toString()).resolve(location).toString())
                return@repeat
            }
            if (code != HttpURLConnection.HTTP_OK) throw IOException("Server answered $code")
            require(connection.contentLengthLong <= limit) { "Larger than the allowed size" }
            connection.inputStream.use { input ->
                val buf = ByteArray(32768)
                var total = 0L
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    val count = input.read(buf)
                    if (count < 0) break
                    total += count
                    require(total <= limit) { "Larger than the allowed size" }
                    sink(buf, count)
                }
            }
            return
        } finally {
            connection.disconnect()
        }
    }
}

internal fun downloadBytes(url: String, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    download(url, limit.toLong()) { buf, count -> out.write(buf, 0, count) }
    return out.toByteArray()
}

/** Writes the artifact to [file] and checks its size and SHA-256 against the signed listing. */
internal fun fetchArtifact(module: CatalogModule, file: File, get: (String, Long, (ByteArray, Int) -> Unit) -> Unit = ::download) {
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    file.outputStream().use { out ->
        get(module.url, module.size) { buf, count ->
            digest.update(buf, 0, count)
            out.write(buf, 0, count)
            total += count
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    require(total == module.size && actual == module.sha256) { "Download does not match the signed listing" }
}
