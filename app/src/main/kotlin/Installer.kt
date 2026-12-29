package com.victorious.victorroot

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException

@Composable
internal fun Installer(initialMethod: RootMethod = RootMethod.MAGISK) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { bundledEngine(context) }
    var confirmPatch by remember { mutableStateOf<StockImage?>(null) }
    var patchDigest by rememberSaveable { mutableStateOf<String?>(null) }
    var route by rememberSaveable { mutableStateOf(initialMethod) }
    var partition by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("boot") }
    var work by remember { mutableStateOf<Job?>(null) }
    var stored by remember { mutableStateOf(emptyList<String>()) }
    var current by remember { mutableStateOf<StockImage?>(null) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var requireBuild by rememberSaveable { mutableStateOf(false) }
    var buildResult by remember { mutableStateOf<BuildCheck?>(null) }
    var configResult by remember { mutableStateOf<String?>(null) }
    var reference by remember { mutableStateOf("") }
    var romComparison by remember { mutableStateOf<RomComparison?>(null) }
    var requestedPartition by remember { mutableStateOf<String?>(null) }
    var backupResult by remember { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<StockImage?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    var selfTest by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val dir = remember { File(context.noBackupFilesDir, "installer") }
    fun refreshList(): List<String> = dir.listFiles().orEmpty()
        .filter { it.name.matches(Regex("stock-[0-9a-f]{64}\\.img")) }
        .sortedByDescending { it.lastModified() }.map { it.name.removePrefix("stock-").removeSuffix(".img") }
    LaunchedEffect(Unit) { stored = withContext(Dispatchers.IO) { refreshList() } }

    fun applyEvidence(item: ImageEvidence) {
        buildResult = item.importedBuild
        reference = item.reference
        romComparison = item.rom
        backupResult = item.backup
        configResult = item.externalConfig
    }

    fun runTask(newSource: Boolean = false, ota: (() -> BuildCheck)? = null, restoring: Boolean = false, exporting: Boolean = false, compared: (() -> StockImage?)? = null, task: () -> StockImage?) {
        if (busy) return
        busy = true
        candidate = null
        val previous = ImageEvidence(current?.digest, buildResult, reference, romComparison, backupResult, configResult)
        applyEvidence(ImageEvidence(null))
        current = null
        status = ""
        work = scope.launch {
            try {
                current = runInterruptible(Dispatchers.IO) { task() }
                val selected = current
                applyEvidence(previous.afterTask(selected?.digest, newSource || restoring, ota?.invoke()))
                candidate = compared?.invoke()
                status = if (restoring) "Private copy verified against the included checksum. Confirm the original source separately." else if (exporting) "Export verified by reading back the saved file." else if (current == null) "Private copy deleted." else "Image read and checksum verified."
                stored = withContext(Dispatchers.IO) { refreshList() }
            } catch (e: PatchProblem) {
                status = e.message ?: "Engine failed."
            } catch (e: OtaProblem) {
                status = e.message ?: "Unsupported ROM package."
            } catch (e: CancellationException) {
                status = "Operation canceled."
                throw e
            } catch (_: IllegalArgumentException) {
                status = if (restoring) "Invalid VictorRoot backup or checksum mismatch." else "Invalid, incomplete or unsupported image, checksum mismatch, or larger than 512 MiB."
            } catch (_: IOException) {
                status = "Could not access image. Check the file and free space."
            } catch (_: UnsupportedOperationException) {
                status = "This file provider does not support the operation."
            } catch (_: SecurityException) {
                status = "File access denied."
            } finally {
                if (exporting && current == null) status = "Export unverified. Discard any partial output. " + status
                busy = false
            }
        }
    }

    fun chooseMethod(method: RootMethod) {
        if (route == method) return
        route = method
        if (method == RootMethod.APATCH) partition = "boot"
    }

    val phoneRelease = remember { System.getProperty("os.version").orEmpty() }
    val kernel = remember { kernelCheck(phoneRelease) }
    var moduleFile by remember { mutableStateOf<ModuleInspection?>(null) }
    var moduleReference by remember { mutableStateOf("") }
    val moduleCheck = moduleFile?.let { checkReference(moduleReference, it.digest) }
    val arm64 = remember { "arm64-v8a" in Build.SUPPORTED_ABIS }
    var moduleResult by remember { mutableStateOf("") }
    val modulePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            moduleResult = ""
            moduleFile = null
            moduleReference = ""
            work = scope.launch {
                try {
                    val inspectedModule = runInterruptible(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { inspectModuleFile(it) }
                            ?: throw IOException()
                    }
                    moduleFile = inspectedModule
                    moduleResult = if (arm64) compareModule(kernel, inspectedModule.release) else "ARM64 device support unconfirmed."
                } catch (e: CancellationException) {
                    moduleResult = "Module check canceled."
                    throw e
                } catch (_: IllegalArgumentException) {
                    moduleResult = "Expected an uncompressed ARM64 kernelsu.ko with readable metadata, up to 16 MiB."
                } catch (_: IOException) {
                    moduleResult = "Could not read the module."
                } catch (_: SecurityException) {
                    moduleResult = "Module access denied."
                } catch (_: UnsupportedOperationException) {
                    moduleResult = "This provider cannot open the module."
                } finally {
                    busy = false
                }
            }
        }
    }

    val configPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy && route == RootMethod.APATCH) {
            busy = true
            configResult = null
            work = scope.launch {
                try {
                    configResult = runInterruptible(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { inspectConfig(it).message }
                            ?: throw IOException()
                    }
                } catch (e: CancellationException) {
                    configResult = "Configuration check canceled."
                    throw e
                } catch (_: IOException) {
                    configResult = "Cannot read this file as UTF-8 text."
                } catch (_: IllegalArgumentException) {
                    configResult = "Select a plain-text configuration up to 2 MiB."
                } catch (_: SecurityException) {
                    configResult = "File access denied."
                } catch (_: UnsupportedOperationException) {
                    configResult = "The document provider cannot open this file."
                } finally {
                    busy = false
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask(newSource = true) {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException()
            context.contentResolver.openInputStream(uri)?.use { StockStore.stage(dir, it) } ?: throw IOException()
        }
    }

    val verifyBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val selected = current
        if (selected != null && uri != null && !busy) {
            busy = true
            status = ""
            work = scope.launch {
                try {
                    val same = runInterruptible(Dispatchers.IO) {
                        require(uri.scheme == "content")
                        context.contentResolver.openInputStream(uri)?.use {
                            ImageBackup.matches(it, selected)
                        } ?: throw IOException()
                    }
                    backupResult = if (same) "Last backup check · Image and checksum matched this selection."
                        else "Different image. The backup checksum is consistent but the image differs from this selection."
                } catch (e: CancellationException) {
                    backupResult = "Backup check canceled."
                    throw e
                } catch (_: IllegalArgumentException) {
                    backupResult = "Invalid backup contents or checksum."
                } catch (_: IOException) {
                    backupResult = "Cannot read the backup. Check the ZIP and storage connection."
                } catch (_: SecurityException) {
                    backupResult = "Backup access denied."
                } catch (_: UnsupportedOperationException) {
                    backupResult = "The file provider cannot read this backup."
                } finally {
                    busy = false
                }
            }
        }
    }

    val comparePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val digest = pending
        pending = null
        if (uri != null && digest != null) {
            val resolver = context.contentResolver
            var inspected: StockImage? = null
            runTask(compared = { inspected }) {
                val source = StockStore.recheck(dir, digest)
                inspected = resolver.openInputStream(uri)?.use { StockStore.inspect(it) } ?: throw IOException()
                source
            }
        }
    }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val digest = pending
        pending = null
        if (uri != null && digest != null) runTask(exporting = true) {
            val resolver = context.contentResolver
            StockStore.export(dir, digest,
                { resolver.openOutputStream(uri, "wt") ?: throw IOException() },
                { resolver.openInputStream(uri) ?: throw IOException() })
        }
    }
    val backupPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val digest = pending
        pending = null
        if (uri != null && digest != null) runTask(exporting = true) {
            val resolver = context.contentResolver
            ImageBackup.export(dir, digest,
                { resolver.openOutputStream(uri, "wt") ?: throw IOException() },
                { resolver.openInputStream(uri) ?: throw IOException() })
        }
    }

    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask(restoring = true) {
            context.contentResolver.openInputStream(uri)?.use { ImageBackup.restore(dir, it) }
                ?: throw IOException()
        }
    }

    val patchPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val digest = patchDigest
        patchDigest = null
        if (uri != null && digest != null && engine) {
            val resolver = context.contentResolver
            var result: StockImage? = null
            runTask(exporting = true, compared = { result }) {
                checkWorkspace(storedImage(dir, digest).length().takeIf { it in 1L..(512L * 1024 * 1024) }
                    ?: throw PatchProblem("Recheck the original file."), dir.usableSpace)
                val pair = patchCopy(dir, digest, { runMagiskPreview(context, it) },
                    { resolver.openOutputStream(uri, "wt") ?: throw IOException() },
                    { resolver.openInputStream(uri) ?: throw IOException() })
                result = pair.second
                pair.first
            }
        }
    }
    confirmPatch?.let { stock ->
        AlertDialog(
            onDismissRequest = { confirmPatch = null },
            title = { Text("Create a test image?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Magisk-V · ${ENGINE_REV.take(12)} · ARM64")
                    Text("Input SHA-256\n${stock.digest}")
                    Text("Use only trusted original firmware. Keep a separate off-device backup. The engine works on a copy. Use a new destination file. No partitions will be written.")
                    Text("Experimental. A matching checksum does not prove this image will boot. Do not flash this preview.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmPatch = null
                    patchDigest = stock.digest
                    patchPicker.launch("magisk-v-preview-${stock.digest.take(12)}.img")
                }) { Text("Choose new file") }
            },
            dismissButton = { TextButton(onClick = { confirmPatch = null }) { Text("Cancel") } }
        )
    }
    val compareRom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = requestedPartition
        requestedPartition = null
        val selected = current
        if (uri != null && selected != null && target != null && !busy) {
            busy = true
            status = "Comparing the selected image with $target…"
            romComparison = null
            work = scope.launch {
                try {
                    val phone = PhoneBuild(Build.DEVICE, Build.FINGERPRINT, Build.VERSION.INCREMENTAL)
                    romComparison = runInterruptible(Dispatchers.IO) {
                        require(uri.scheme == "content")
                        context.contentResolver.openInputStream(uri)?.use {
                            OtaImage.compare(dir, it, target, selected.digest, phone)
                        } ?: throw IOException()
                    }
                    status = ""
                } catch (e: CancellationException) {
                    status = "ROM comparison canceled."
                    throw e
                } catch (e: OtaProblem) {
                    status = e.message ?: "Cannot compare this ROM."
                } catch (_: IOException) {
                    status = "Cannot read the private image or ROM. Check storage and file access."
                } catch (_: SecurityException) {
                    status = "ROM access denied."
                } catch (_: IllegalArgumentException) {
                    status = "Image or ROM validation failed. Recheck your private copy."
                } catch (_: UnsupportedOperationException) {
                    status = "This provider cannot read the file."
                } finally {
                    busy = false
                }
            }
        }
    }

    val rom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val target = if (route == RootMethod.APATCH) "boot" else partition
            val phone = PhoneBuild(Build.DEVICE, Build.FINGERPRINT, Build.VERSION.INCREMENTAL)
            val strict = requireBuild
            var outcome = BuildCheck.UNKNOWN
            runTask(ota = { outcome }) {
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException()
                context.contentResolver.openInputStream(uri)?.use { input ->
                    OtaImage.extract(dir, input, target) { metadata ->
                        outcome = compareBuild(phone, metadata)
                        if (strict && outcome != BuildCheck.MATCH) {
                            throw OtaProblem("Import stopped. " + outcome.summary)
                        }
                    }
                } ?: throw IOException()
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Root installer", style = MaterialTheme.typography.headlineMedium)
        Text(if (engine) "ARM64 file preview · No unlocking or flashing" else "Preparation only · No patching, unlocking or flashing")
        Text("${Build.MANUFACTURER} ${Build.MODEL} · ${Build.DEVICE}")
        Text("Build · ${Build.DISPLAY}\nIncremental · ${Build.VERSION.INCREMENTAL}\nKernel · ${System.getProperty("os.version", "Unknown")}")
        Text(if (nordTarget(Build.MODEL, Build.DEVICE)) "Original Nord identifiers detected. ROM and build match remain unverified."
            else "This phone does not report the expected original Nord identifiers. Check the target manually.")
        Text("First target · OnePlus Nord 5G (avicii), Project Infinity X. Use the unmodified image from the exact installed ROM build. Keep a separate off-device recovery copy.")
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            selfTest = "Checking sample files…"
            work = scope.launch {
                try {
                    runInterruptible(Dispatchers.IO) { recoverySelfTest(context.cacheDir) }
                    selfTest = "Recovery self-test passed"
                } catch (e: CancellationException) {
                    selfTest = "Recovery self-test canceled"
                    throw e
                } catch (_: IOException) {
                    selfTest = "Temporary file check failed. Check free space and retry."
                } catch (_: RuntimeException) {
                    selfTest = "Sample image verification failed."
                } finally {
                    busy = false
                }
            }
        }) { Text("Run recovery self-test") }
        if (selfTest.isNotEmpty()) Text(selfTest)
        Text("Sample image and ZIP only. This does not test phone recovery.")
        Text("Root method", style = MaterialTheme.typography.titleLarge)
        RootMethod.entries.forEach { method ->
            FilterChip(enabled = !busy, selected = method == route, onClick = { if (route != method) configResult = null; chooseMethod(method) }, label = { Text(method.label) })
        }
        Text(route.requirement)
        if (route == RootMethod.APATCH) {
            Text("APatch configuration", style = MaterialTheme.typography.titleMedium)
            Text(if (arm64) "This phone advertises ARM64." else "ARM64 support is unconfirmed on this phone.")
            Text("Select the plain-text .config for the exact target kernel, up to 2 MiB. This independent check cannot tie the file to your ROM or boot image.")
            OutlinedButton(enabled = !busy, onClick = {
                configResult = null
                configPicker.launch(arrayOf("*/*"))
            }) { Text("Check kernel configuration") }
            configResult?.let { Text("Last selected configuration · $it") }
        }
        if (route == RootMethod.KERNELSU) {
            Text("KernelSU-V · Loadable module", style = MaterialTheme.typography.titleMedium)
            Text(if (!arm64) "This check requires ARM64." else kernel.reason)
            if (arm64) {
                kernel.target?.let { Text("Running kernel target · $it") }
                OutlinedButton(enabled = !busy, onClick = {
                    moduleResult = ""
                    moduleFile = null
                    moduleReference = ""
                    modulePicker.launch(arrayOf("*/*"))
                }) { Text("Inspect KernelSU-V module") }
                moduleFile?.let { file ->
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text("Module SHA-256\n" + file.digest)
                    }
                    OutlinedTextField(value = moduleReference, singleLine = true,
                        onValueChange = { moduleReference = it.take(256) },
                        label = { Text("Expected module SHA-256 (optional)") },
                        isError = moduleCheck?.permitsPreview == false,
                        modifier = Modifier.fillMaxWidth())
                    Text(when (moduleCheck) {
                        ReferenceCheck.INVALID -> "Enter 64 hexadecimal characters."
                        ReferenceCheck.MISMATCH -> "Module digest differs. Check the file and source."
                        ReferenceCheck.MATCH -> "Module digest matches the reference. Publisher identity remains unverified."
                        else -> "Compare with a trusted digest for the uncompressed module."
                    })
                }
                if (moduleResult.isNotBlank() && moduleCheck?.permitsPreview != false) Text(moduleResult)
            }
            Text("Compares the running phone with module metadata. The selected boot image is checked separately. No module is loaded or installed.")
        }
        Text("An unlocked bootloader is generally required. Unlocking can erase user data. This screen cannot verify the lock state or kernel support.")
        Text("Full ROM package", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(checked = requireBuild, enabled = !busy, onCheckedChange = { requireBuild = it })
            Text("Require this phone’s build for the next OTA import")
        }
        Text("Checks ZIP metadata before payload.bin. A standalone payload has no ZIP metadata. Matching fields do not prove authenticity or bootability.")
        Text("Select the partition confirmed by your firmware. Extraction reads the OTA locally and may take several minutes. Stay on this screen. Allow space for two image copies.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (name in listOf("boot", "init_boot")) {
                FilterChip(enabled = !busy && (name == "boot" || route != RootMethod.APATCH),
                    selected = partition == name, onClick = { if (partition != name) candidate = null; partition = name }, label = { Text(name) })
            }
        }
        Button(enabled = !busy, onClick = { rom.launch(arrayOf("*/*")) }) {
            Text("Extract $partition from ZIP or payload.bin")
        }
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = { work?.cancel() }) { Text("Cancel operation") }
        }
        Text("VictorRoot backup", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(enabled = !busy, onClick = { restorePicker.launch(arrayOf("*/*")) }) {
            Text("Restore private copy from ZIP")
        }
        Text("Use your own VictorRoot backup. This only restores a file inside the app. The included checksum cannot prove authenticity.")
        Text("Raw image", style = MaterialTheme.typography.titleMedium)
        Button(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
            Text("Inspect and keep private copy")
        }
        Text("Reads a raw .img up to 512 MiB. Checks header layout and compares SHA-256 after copying. This cannot prove authenticity, build compatibility or absence of earlier patches.")
        if (status.isNotBlank()) Text(status)
        current?.let { image ->
            buildResult?.let {
                Text("Original OTA import · " + it.summary, style = MaterialTheme.typography.titleMedium)
            }
            TextButton(enabled = !busy, onClick = {
                applyEvidence(ImageEvidence(null))
                current = null
                candidate = null
                status = "Review closed. Private copies are unchanged."
            }) { Text("Close image review") }
            Text("Header v${image.version} · ${image.bytes} bytes\nKernel · ${image.kernel} bytes\nRamdisk · ${image.ramdisk} bytes")
            Text(image.assessment(route))
            OutlinedButton(enabled = !busy, onClick = {
                requestedPartition = partition
                compareRom.launch(arrayOf("*/*"))
            }) { Text("Compare with $partition from ROM") }
            Text("Select a full OTA ZIP or payload.bin. Uses temporary space for one partition. Your private copy stays unchanged.")
            romComparison?.takeIf { it.selectedDigest == image.digest && it.partition == partition }?.let { result ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("ROM comparison · " + result.partition, style = MaterialTheme.typography.titleMedium)
                        Text(if (result.matches) "Image SHA-256 matches the ROM partition."
                             else "Different image. The selected file differs from this ROM partition.")
                        Text("Phone build · " + result.build.summary)
                        Text("ROM partition SHA-256\n" + result.romDigest)
                        Text("This comparison cannot authenticate the ROM or establish bootability.")
                        TextButton(onClick = { romComparison = null }) { Text("Clear ROM comparison") }
                    }
                }
            }
            var comparing by remember(image.digest) { mutableStateOf(false) }
            TextButton(onClick = { comparing = !comparing }) {
                Text(if (comparing) "Hide method comparison" else "Compare all three methods")
            }
            if (comparing) {
                Text("Payload checks only. A changed ramdisk cannot identify Magisk or KernelSU. No method is confirmed bootable.")
                compareMethods(image, candidate, engine, arm64).forEach { row ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(row.method.label + " · " + row.target +
                                if (row.present) " present" else " absent", style = MaterialTheme.typography.titleMedium)
                            Text(row.limitation)
                            row.difference?.let { Text("Second image · " + it.message) }
                            TextButton(enabled = !busy && route != row.method, onClick = {
                                configResult = null
                                chooseMethod(row.method)
                            }) {
                                Text(if (route == row.method) "Selected" else "Select " + row.method.label)
                            }
                        }
                    }
                }
            }
            if ((route == RootMethod.KERNELSU && arm64) || route == RootMethod.APATCH) {
                if (image.kernel == 0L) {
                    Text("No kernel in this image. Inspect the matching boot.img to compare kernel targets.")
                } else {
                    var report by remember(image.digest) { mutableStateOf<KernelReport?>(null) }
                    var scan by remember(image.digest) { mutableStateOf("Reading the image kernel…") }
                    LaunchedEffect(image.digest) {
                        try {
                            report = runInterruptible(Dispatchers.IO) { inspectKernel(dir, image) }
                            scan = "Kernel scan unavailable. Raw, gzip, XZ and framed LZ4 scans are limited to 128 MiB."
                        } catch (_: IOException) {
                            scan = "Kernel read or checksum failed. Recheck the original image."
                        } catch (_: SecurityException) {
                            scan = "Kernel read denied."
                        }
                    }
                    val checked = report
                    if (checked == null) Text(scan) else {
                        Text("Image kernel · " + checked.format)
                        if (route == RootMethod.APATCH) {
                            Text("Embedded configuration · " + (checked.config?.message
                                ?: "No embedded settings found. Check a matching .config separately."))
                            Text("The embedded settings describe this image. They cannot confirm which kernel is running.")
                        } else if (moduleCheck?.permitsPreview == false) {
                            Text("Module comparison paused. Resolve the module checksum first.")
                        } else {
                            Text(checked.release?.let { kernelSummary(phoneRelease, it, moduleFile?.release) }
                                ?: "No unique kernel release found.")
                        }
                    }
                }
            }
            val check = checkReference(reference, image.digest)
            OutlinedTextField(
                value = reference,
                onValueChange = { reference = it.take(256) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Original image SHA-256 (optional)") },
                singleLine = true,
                isError = !check.permitsPreview
            )
            Text("Use the raw partition digest, not the ZIP checksum.")
            Text(check.explanation)

            if (route == RootMethod.MAGISK) {
                if (engine) {
                    Button(enabled = !busy && check.permitsPreview && image.ramdisk > 0L, onClick = { confirmPatch = image }) {
                        Text("Create Magisk-V test image")
                    }
                    val mib = 1024L * 1024
                    Text("Estimated workspace · ${(estimatedWorkspace(image.bytes) + mib - 1) / mib} MiB. Unpacking and the destination may require more.")
                    Text("File only. This build cannot manage superuser grants.")
                } else Text("Offline patching requires the separate ARM64 Magisk-V preview build.")
            }
            Text("Original SHA-256\n${image.digest}")
            OutlinedButton(enabled = !busy, onClick = {
                pending = image.digest
                exportPicker.launch("original-${image.digest.take(12)}.img")
            }) { Text("Export original image") }
            OutlinedButton(enabled = !busy, onClick = {
                pending = image.digest
                backupPicker.launch("victorroot-${image.digest.take(12)}.zip")
            }) { Text("Back up original and checksum") }
            OutlinedButton(enabled = !busy, onClick = {
                backupResult = null
                verifyBackup.launch(arrayOf("*/*"))
            }) { Text("Check backup against this image") }
            backupResult?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            Text("Reads the original image and checksum without restoring anything. A match cannot confirm the ROM source or prove recovery will work.")
            Text("Choose trusted offline storage. Keep a separate copy off the phone. An interrupted export may be incomplete.")
            OutlinedButton(enabled = !busy, onClick = {
                pending = image.digest
                comparePicker.launch(arrayOf("*/*"))
            }) { Text("Compare a patched image") }
            Text("Reads a second raw image without keeping it. KernelSU checks cover LKM mode only.")
            candidate?.let { other ->
                Text("${route.label} comparison", style = MaterialTheme.typography.titleMedium)
                Text(compareImages(image, other, route).message)
                Text("Candidate header v${other.version} · ${other.bytes} bytes")
                fun change(a: String?, b: String?) = when {
                    a == null && b == null -> "Absent in both"
                    a == b -> "Unchanged"
                    else -> "Changed"
                }
                Text("Kernel · ${change(image.kernelHash, other.kernelHash)}\nRamdisk · ${change(image.ramdiskHash, other.ramdiskHash)}")
                Text("Candidate SHA-256\n${other.digest}")
            }
        }
        if (stored.isNotEmpty()) Text("Private copies", style = MaterialTheme.typography.titleLarge)
        stored.forEach { digest ->
            Text(digest)
            Row {
                TextButton(enabled = !busy, onClick = {
                    runTask {
                        StockStore.recheck(dir, digest)
                    }
                }) { Text("Recheck") }
                TextButton(enabled = !busy, onClick = { removing = digest }) { Text("Delete copy") }
            }
        }
        Text("Private copies stay on this phone until deleted or app data is cleared. They cannot recover a phone that will not boot.")
    }
    removing?.let { digest ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Delete this private copy?") },
            text = { Text("The selected source file stays unchanged.\n$digest") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    runTask {
                        if (!storedImage(dir, digest).delete()) throw IOException()
                        null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}
