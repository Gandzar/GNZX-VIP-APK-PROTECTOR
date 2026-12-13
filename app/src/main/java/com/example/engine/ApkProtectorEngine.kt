package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.LogLevel
import com.example.domain.model.ProcessingResult
import com.example.domain.model.ProtectionConfig
import com.example.domain.model.SelectedApkInfo
import com.example.domain.model.TerminalLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Orchestrates APK inspection, ARSC & DEX binary hardening, Baseline Profile injection,
 * 4-byte Zipalign packaging, and automated RSA-2048 APK v2 signing.
 */
class ApkProtectorEngine(private val context: Context) {

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    suspend fun inspectApk(uri: Uri): Result<SelectedApkInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (fileName, reportedSize) = resolveFileMetadata(uri)
            var entryCount = 0
            var dexCount = 0
            var hasArsc = false
            var hasManifest = false
            var nativeLibCount = 0
            var totalBytesRead = 0L

            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            entryCount++
                            val name = entry.name
                            if (name.matches(Regex("^classes\\d*\\.dex$"))) dexCount++
                            if (name == "resources.arsc") hasArsc = true
                            if (name == "AndroidManifest.xml") hasManifest = true
                            if (name.startsWith("lib/") && name.endsWith(".so")) nativeLibCount++
                        }
                        if (entry.size > 0) totalBytesRead += entry.size
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Unable to open APK stream")

            require(entryCount > 0 && (hasManifest || dexCount > 0)) {
                "Selected file is not a valid Android APK archive"
            }

            val finalSize = if (reportedSize > 0L) reportedSize else totalBytesRead
            SelectedApkInfo(
                uriString = uri.toString(),
                fileName = fileName,
                sizeBytes = finalSize,
                entryCount = entryCount,
                dexCount = dexCount,
                hasArsc = hasArsc,
                hasManifest = hasManifest,
                nativeLibCount = nativeLibCount
            )
        }
    }

    suspend fun processApk(
        apkInfo: SelectedApkInfo,
        config: ProtectionConfig,
        onLog: suspend (TerminalLogEntry) -> Unit
    ): Result<ProcessingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(apkInfo.uriString)

            suspend fun log(level: LogLevel, msg: String) {
                onLog(TerminalLogEntry(timeFormat.format(Date()), level, msg))
            }

            log(LogLevel.INFO, "GNZX VIP PROTECTOR Binary Engine initialized")
            log(LogLevel.INFO, "Target: ${apkInfo.fileName} (${formatBytes(apkInfo.sizeBytes)})")
            log(LogLevel.INFO, "Profile: ${config.activeOptionsSummary().joinToString(" | ")}")

            // 1. Unpack ZIP entries into memory
            val rawEntries = mutableListOf<Pair<String, ByteArray>>()
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val name = entry.name
                            // Strip existing signature artifacts before re-signing
                            val isOldSignature = name.startsWith("META-INF/") && (
                                name.endsWith(".SF", true) ||
                                    name.endsWith(".RSA", true) ||
                                    name.endsWith(".DSA", true) ||
                                    name.endsWith(".EC", true) ||
                                    name.equals("META-INF/MANIFEST.MF", true)
                                )
                            if (!isOldSignature) {
                                rawEntries.add(name to zis.readBytes())
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Failed to read source APK stream")

            log(LogLevel.SUCCESS, "Unpacked ${rawEntries.size} archive entries (stripped legacy META-INF signatures)")

            val extremeId = config.selectedExtremeOptionId
            val perfId = config.selectedPerfOptionId
            val resId = config.selectedResourceOptionId

            val enableArscPadding = extremeId == "ext_arsc_padding" || config.selectedWallOptionId != "wall_v1"
            val enableArscNullByte = extremeId == "ext_arsc_nullbyte"
            val enableArscStrip = extremeId == "ext_arsc_strip"
            val enableFakeZipEnc = extremeId == "ext_fake_zip_enc"
            val enableDexTraps = extremeId == "ext_dex_illegal" || perfId == "perf_deadbranch"
            val enableDexCff = extremeId == "ext_dex_cff" || extremeId == "ext_inmemory_dex"
            val enableHotLocality = perfId == "perf_locality" || config.selectedWallOptionId != "wall_v1"
            val enableBaselineProf = perfId == "perf_baseline" || config.selectedWallOptionId != "wall_v1"
            val enableZipalign = perfId == "perf_zipalign" || config.selectedWallOptionId.isNotEmpty()

            val shrinkPrefix = when (resId) {
                "res_shrink" -> "all"
                "res_anim" -> "anim"
                "res_drawable" -> "drawable"
                "res_color" -> "color"
                "res_layout" -> "layout"
                "res_raw" -> "raw"
                "res_font" -> "font"
                "res_menu" -> "menu"
                "res_mipmap" -> "mipmap"
                "res_interpolator" -> "interpolator"
                "res_navigation" -> "navigation"
                "res_transition" -> "transition"
                "res_xml", "res_xml_v1", "res_xml_v2" -> "xml"
                else -> null
            }

            var totalArscChunks = 0
            var totalDexFixed = 0
            val processedInputs = mutableListOf<ZipEntryInput>()

            // 2. Transform resources.arsc, classes*.dex, and package entries
            for ((name, data) in rawEntries) {
                when {
                    name == "resources.arsc" -> {
                        log(LogLevel.INFO, "Parsing resources.arsc (${data.size} bytes)...")
                        val arscRes = ArscPatcher.patch(
                            rawBytes = data,
                            addHeaderPadding = enableArscPadding,
                            stripResourceNames = enableArscStrip,
                            nullByteOverflow = enableArscNullByte,
                            resourceShrinkTarget = shrinkPrefix
                        )
                        totalArscChunks += arscRes.chunksPatched
                        arscRes.notes.forEach { log(LogLevel.HEX, "ARSC: $it") }
                        processedInputs.add(
                            ZipEntryInput(
                                name = name,
                                data = arscRes.patchedBytes,
                                forceStored = enableZipalign,
                                alignBytes = if (enableZipalign) 4 else 1,
                                fakeEncryptedFlag = enableFakeZipEnc
                            )
                        )
                    }

                    name.matches(Regex("^classes\\d*\\.dex$")) -> {
                        log(LogLevel.INFO, "Hardening $name (${data.size} bytes)...")
                        val dexRes = DexPatcher.patch(
                            rawBytes = data,
                            injectDeadBranchTraps = enableDexTraps,
                            controlFlowHardening = enableDexCff,
                            hotMethodLocality = enableHotLocality
                        )
                        totalDexFixed++
                        dexRes.notes.forEach { log(LogLevel.HEX, "$name: $it") }
                        processedInputs.add(
                            ZipEntryInput(
                                name = name,
                                data = dexRes.patchedBytes,
                                forceStored = false,
                                alignBytes = 1,
                                fakeEncryptedFlag = false
                            )
                        )
                    }

                    name == "AndroidManifest.xml" -> {
                        processedInputs.add(
                            ZipEntryInput(
                                name = name,
                                data = data,
                                forceStored = false,
                                alignBytes = 1,
                                fakeEncryptedFlag = enableFakeZipEnc
                            )
                        )
                    }

                    name.startsWith("lib/") && name.endsWith(".so", ignoreCase = true) -> {
                        processedInputs.add(
                            ZipEntryInput(
                                name = name,
                                data = data,
                                forceStored = true,
                                alignBytes = 4096,
                                fakeEncryptedFlag = false
                            )
                        )
                    }

                    else -> {
                        processedInputs.add(ZipEntryInput(name = name, data = data))
                    }
                }
            }

            // 3. Inject ART Baseline Profile (if not already present or overwrite with optimized profile)
            if (enableBaselineProf) {
                processedInputs.removeAll {
                    it.name == "assets/dexopt/baseline.prof" || it.name == "assets/dexopt/baseline.profm"
                }
                val profBytes = BaselineProfileGenerator.generateBaselineProf(maxOf(1, apkInfo.dexCount))
                val profmBytes = BaselineProfileGenerator.generateBaselineProfMeta(maxOf(1, apkInfo.dexCount))
                processedInputs.add(ZipEntryInput("assets/dexopt/baseline.prof", profBytes))
                processedInputs.add(ZipEntryInput("assets/dexopt/baseline.profm", profmBytes))
                log(LogLevel.SUCCESS, "Injected ART Baseline Profile (assets/dexopt/baseline.prof, ${profBytes.size}B)")
            }

            // 4. Inject GNZX Guard Runtime Policy Blob
            processedInputs.removeAll { it.name == "assets/gnzx_guard.bin" }
            val guardBlob = BaselineProfileGenerator.generateGuardPolicyBlob(config)
            processedInputs.add(ZipEntryInput("assets/gnzx_guard.bin", guardBlob))
            log(LogLevel.SUCCESS, "Encoded RASP guard policy -> assets/gnzx_guard.bin (${guardBlob.size}B)")

            // 5. Generate JAR v1 MANIFEST.MF digests
            val manifestBytes = ApkSigner.buildJarManifest(processedInputs)
            processedInputs.add(ZipEntryInput("META-INF/MANIFEST.MF", manifestBytes))

            // 6. Write 4-byte/4096-byte Zipaligned archive
            val baseName = apkInfo.fileName.removeSuffix(".apk").removeSuffix(".APK")
            val outputFileName = "${baseName}_protected.apk"
            val outputDir = File(context.filesDir, "output_apks").apply { mkdirs() }
            val outputFile = File(outputDir, outputFileName)

            log(LogLevel.INFO, "Writing Zipaligned archive -> $outputFileName...")
            val zipStats = ZipAlignWriter.writeZip(processedInputs, outputFile)
            log(
                LogLevel.SUCCESS,
                "Zipalign complete: ${zipStats.alignedEntriesCount} STORED aligned entries, " +
                    "${zipStats.fakeEncryptedEntriesCount} fake-encrypted headers"
            )

            // 7. Sign with APK Signature Scheme v2 (RSA-2048)
            log(LogLevel.INFO, "Signing APK with RSA-2048 (APK Signature Scheme v2)...")
            val identity = ApkSigner.loadOrCreateSigningIdentity(context)
            val certFp = ApkSigner.signApkV2(outputFile, zipStats, identity)
            log(LogLevel.HEX, "APK Sig Block 42 inserted | Cert SHA-256: $certFp")

            val finalSize = outputFile.length()
            log(
                LogLevel.SUCCESS,
                "DONE! Output ready: $outputFileName (${formatBytes(finalSize)})"
            )

            ProcessingResult(
                outputFileName = outputFileName,
                outputFilePath = outputFile.absolutePath,
                originalSizeBytes = apkInfo.sizeBytes,
                protectedSizeBytes = finalSize,
                dexChecksumsFixed = totalDexFixed,
                arscChunksPatched = totalArscChunks,
                zipalignEntries = zipStats.alignedEntriesCount,
                appliedOptionsSummary = config.activeOptionsSummary().joinToString(", "),
                signedScheme = "APK v2 + JAR Manifest ($certFp)"
            )
        }
    }

    private fun resolveFileMetadata(uri: Uri): Pair<String, Long> {
        var name = "selected_app.apk"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.2f MB", mb)
        }
    }
}
