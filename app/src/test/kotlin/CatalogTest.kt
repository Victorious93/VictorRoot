package com.victorious.victorroot

import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CatalogTest {
    private val now = 1_800_000_000L
    private val pair: KeyPair = keys()
    private val key = Base64.getEncoder().encodeToString(pair.public.encoded)

    private fun keys(curve: String = "secp256r1") =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }.generateKeyPair()

    private fun sign(bytes: ByteArray, with: KeyPair = pair, context: String = "VictorRootCatalog/v1\u0000") =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(with.private)
            update(context.toByteArray(Charsets.US_ASCII))
            update(bytes)
            sign()
        }

    private val module = """{"id":"demo","name":"Demo","version":"1.2","versionCode":12,
        "url":"https://example.org/demo.zip","sha256":"${"a".repeat(64)}","size":10,"changelog":"Fixes\nMore"}"""

    private fun listing(issued: Long = now - 60, expires: Long = now + 86400, modules: String = module,
                        extra: String = "") =
        """{"schema":1,"publisher":"Victorious Labs","issued":$issued,"expires":$expires,"modules":[$modules]$extra}""".toByteArray()

    private fun parse(bytes: ByteArray, sig: ByteArray = sign(bytes), last: Long? = null, k: String = key) =
        parseCatalog(bytes, sig, k, now, last)

    @Test fun acceptsASignedCurrentListing() {
        val bytes = listing()
        val result = parse(bytes)
        assertEquals("Victorious Labs", result.publisher)
        assertEquals(listOf("demo"), result.modules.map { it.id })
        assertEquals("Fixes\nMore", result.modules.single().changelog)
        assertEquals(sha256Hex(pair.public.encoded), result.keySha256)
        assertEquals(sha256Hex(bytes), result.indexSha256)
        assertEquals(now - 60, parse(bytes, last = now - 60).issued)
    }

    @Test fun rejectsWrongKeysAndSignatures() {
        val bytes = listing()
        val other = Base64.getEncoder().encodeToString(keys().public.encoded)
        assertThrows(IllegalArgumentException::class.java) { parse(bytes, k = other) }
        assertThrows(IllegalArgumentException::class.java) { parse(bytes, sign(bytes, context = "VictorExtensions/v1\u0000")) }
        assertThrows(IllegalArgumentException::class.java) { parse(bytes, ByteArray(70)) }
        assertThrows(IllegalArgumentException::class.java) { parse(listing(issued = now - 61), sign(bytes)) }
        assertThrows(IllegalArgumentException::class.java) { parse(bytes, k = "not base64!") }
        val p384 = Base64.getEncoder().encodeToString(keys("secp384r1").public.encoded)
        assertThrows(IllegalArgumentException::class.java) { parse(bytes, k = p384) }
    }

    @Test fun rejectsStaleFutureAndRolledBackListings() {
        assertThrows(IllegalArgumentException::class.java) { parse(listing(expires = now)) }
        assertThrows(IllegalArgumentException::class.java) { parse(listing(issued = now + 301)) }
        assertThrows(IllegalArgumentException::class.java) {
            parse(listing(issued = now - 100, expires = now - 100 + MAX_LIFETIME_SECONDS + 1))
        }
        assertThrows(IllegalArgumentException::class.java) { parse(listing(), last = now) }
    }

    @Test fun rejectsMalformedEntries() {
        val bad = listOf(
            listing(extra = ""","x":1"""),
            listing(modules = "$module,$module"),
            listing(modules = module.replace("https://example.org", "http://example.org")),
            listing(modules = module.replace("https://example.org", "https://user@example.org")),
            listing(modules = module.replace("\"size\":10", "\"size\":0")),
            listing(modules = module.replace("\"size\":10", "\"size\":${ARTIFACT_LIMIT + 1}")),
            listing(modules = module.replace("a".repeat(64), "A".repeat(64))),
            listing(modules = module.replace("\"id\":\"demo\"", "\"id\":\"../x\"")),
            listing(modules = module.replace("\"name\":\"Demo\"", "\"name\":\"De\u202Emo\"")),
            listing(modules = module.replace("\"versionCode\":12", "\"versionCode\":-1")),
            listing(modules = module.replace("\"versionCode\":12", "\"versionCode\":1.5")),
            listing().decodeToString().replace("\"schema\":1", "\"schema\":2").toByteArray(),
            (listing().decodeToString() + " {}").toByteArray())
        for (bytes in bad) assertThrows(IllegalArgumentException::class.java, { parse(bytes) }, bytes.decodeToString())
    }

    @Test fun checksUrls() {
        assertEquals("example.org", checkUrl("https://example.org/a.json").host)
        for (url in listOf("http://example.org/a", "https:///a", "https://u:p@example.org/a",
                "https://example.org/a#x", "ftp://example.org/a", "https://example.org/a b", "file:///sdcard/a")) {
            assertThrows(Exception::class.java, { checkUrl(url) }, url)
        }
    }

    @Test fun artifactMustMatchSizeAndDigest(@TempDir dir: File) {
        val content = "0123456789".toByteArray()
        val good = CatalogModule("demo", "Demo", "1", 1, "https://example.org/d.zip", sha256Hex(content), 10, "")
        fun serve(bytes: ByteArray): (String, Long, (ByteArray, Int) -> Unit) -> Unit = { _, limit, sink ->
            require(bytes.size <= limit)
            sink(bytes, bytes.size)
        }
        val file = File(dir, "a.zip")
        fetchArtifact(good, file, serve(content))
        assertArrayEquals(content, file.readBytes())
        assertThrows(IllegalArgumentException::class.java) { fetchArtifact(good, file, serve("0123456780".toByteArray())) }
        assertThrows(IllegalArgumentException::class.java) { fetchArtifact(good, file, serve("012345678".toByteArray())) }
    }
}
