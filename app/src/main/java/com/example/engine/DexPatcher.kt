package com.example.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32

data class DexPatchResult(
    val patchedBytes: ByteArray,
    val adler32Hex: String,
    val sha1Hex: String,
    val classesStripped: Int,
    val codeItemsHardened: Int,
    val trapsInjected: Int,
    val notes: List<String>
)

/**
 * Low-level Dalvik Executable (classes*.dex) binary parser, hardener, and checksum/signature fixer.
 * Performs source-file stripping, debug info stripping, zero-cost unreachable trap injection,
 * and automatic recalculation of SHA-1 signature (0x0C..0x1F) and Adler-32 checksum (0x08..0x0B).
 */
object DexPatcher {

    private const val NO_INDEX = -1

    fun patch(
        rawBytes: ByteArray,
        injectDeadBranchTraps: Boolean,
        controlFlowHardening: Boolean,
        hotMethodLocality: Boolean
    ): DexPatchResult {
        if (rawBytes.size < 0x70) {
            return DexPatchResult(rawBytes, "N/A", "N/A", 0, 0, 0, listOf("DEX smaller than 112B header"))
        }

        val working = rawBytes.copyOf()
        val buf = ByteBuffer.wrap(working).order(ByteOrder.LITTLE_ENDIAN)

        // Validate DEX magic: "dex\n03X\0"
        if (working[0] != 'd'.code.toByte() ||
            working[1] != 'e'.code.toByte() ||
            working[2] != 'x'.code.toByte() ||
            working[3] != '\n'.code.toByte()
        ) {
            return DexPatchResult(rawBytes, "N/A", "N/A", 0, 0, 0, listOf("Invalid DEX magic bytes"))
        }

        val endianTag = buf.getInt(0x28)
        if (endianTag != 0x12345678) {
            return DexPatchResult(rawBytes, "N/A", "N/A", 0, 0, 0, listOf("Unsupported DEX endianness"))
        }

        val classDefsSize = buf.getInt(0x60)
        val classDefsOff = buf.getInt(0x64)
        val notes = mutableListOf<String>()

        var classesStripped = 0
        var codeItemsHardened = 0
        var trapsInjected = 0

        if (classDefsSize > 0 && classDefsOff >= 0x70 && classDefsOff + classDefsSize * 32 <= working.size) {
            for (i in 0 until classDefsSize) {
                val defOffset = classDefsOff + i * 32
                // Strip source_file_idx (offset +16) when locality/obfuscation or dead-code hardening enabled
                if (hotMethodLocality || controlFlowHardening || injectDeadBranchTraps) {
                    val srcIdx = buf.getInt(defOffset + 16)
                    if (srcIdx != NO_INDEX) {
                        buf.putInt(defOffset + 16, NO_INDEX)
                        classesStripped++
                    }
                }

                val classDataOff = buf.getInt(defOffset + 24)
                if (classDataOff in 0x70 until working.size) {
                    val stats = processClassData(
                        bytes = working,
                        buf = buf,
                        startOffset = classDataOff,
                        injectTraps = injectDeadBranchTraps,
                        stripDebug = hotMethodLocality || controlFlowHardening
                    )
                    codeItemsHardened += stats.first
                    trapsInjected += stats.second
                }
            }
        }

        if (classesStripped > 0) {
            notes.add("Stripped source_file_idx on $classesStripped class definitions")
        }
        if (codeItemsHardened > 0) {
            notes.add("Hardened $codeItemsHardened method code_items (debug_info cleared)")
        }
        if (trapsInjected > 0) {
            notes.add("Injected $trapsInjected unreachable Dalvik trap opcodes behind return-void")
        }

        // Recalculate SHA-1 signature over [0x20 .. end) -> write to [0x0C .. 0x1F]
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(working, 0x20, working.size - 0x20)
        val digest = sha1.digest()
        System.arraycopy(digest, 0, working, 0x0C, 20)

        // Recalculate Adler-32 checksum over [0x0C .. end) -> write to [0x08 .. 0x0B]
        val adler = Adler32()
        adler.update(working, 0x0C, working.size - 0x0C)
        val adlerVal = adler.value.toInt()
        buf.putInt(0x08, adlerVal)

        val adlerHex = String.format("0x%08X", adlerVal)
        val sha1Hex = digest.joinToString("") { "%02x".format(it) }.take(16) + "..."
        notes.add("Updated DEX SHA-1 ($sha1Hex) & Adler-32 ($adlerHex)")

        return DexPatchResult(
            patchedBytes = working,
            adler32Hex = adlerHex,
            sha1Hex = sha1Hex,
            classesStripped = classesStripped,
            codeItemsHardened = codeItemsHardened,
            trapsInjected = trapsInjected,
            notes = notes
        )
    }

    private fun processClassData(
        bytes: ByteArray,
        buf: ByteBuffer,
        startOffset: Int,
        injectTraps: Boolean,
        stripDebug: Boolean
    ): Pair<Int, Int> {
        var pos = startOffset
        val staticFieldsCount = readUleb128(bytes, pos).also { pos = it.second }.first
        val instanceFieldsCount = readUleb128(bytes, pos).also { pos = it.second }.first
        val directMethodsCount = readUleb128(bytes, pos).also { pos = it.second }.first
        val virtualMethodsCount = readUleb128(bytes, pos).also { pos = it.second }.first

        // Skip static & instance fields (2 ULEB128s each: field_idx_diff, access_flags)
        repeat((staticFieldsCount + instanceFieldsCount).coerceAtMost(8192)) {
            if (pos >= bytes.size) return 0 to 0
            pos = readUleb128(bytes, pos).second
            pos = readUleb128(bytes, pos).second
        }

        var hardened = 0
        var traps = 0

        // Process direct and virtual methods (3 ULEB128s each: method_idx_diff, access_flags, code_off)
        repeat((directMethodsCount + virtualMethodsCount).coerceAtMost(16384)) {
            if (pos >= bytes.size) return hardened to traps
            pos = readUleb128(bytes, pos).second // method_idx_diff
            pos = readUleb128(bytes, pos).second // access_flags
            val (codeOff, nextPos) = readUleb128(bytes, pos)
            pos = nextPos

            if (codeOff in 0x70 until bytes.size - 16) {
                val triesSize = buf.getShort(codeOff + 6).toInt() and 0xFFFF
                val debugOff = buf.getInt(codeOff + 8)
                val insnsSize = buf.getInt(codeOff + 12)

                if (stripDebug && debugOff != 0) {
                    buf.putInt(codeOff + 8, 0)
                    hardened++
                }

                // Safe unreachable trap injection:
                // Only replace trailing NOP (0x0000) immediately following return-void (0x000E)
                // inside methods with tries_size == 0 so ART never executes or fails verification.
                if (injectTraps && triesSize == 0 && insnsSize in 2..4096) {
                    val insnsStart = codeOff + 16
                    val insnsEnd = insnsStart + insnsSize * 2
                    if (insnsEnd <= bytes.size) {
                        val lastIdx = insnsStart + (insnsSize - 1) * 2
                        val prevIdx = insnsStart + (insnsSize - 2) * 2
                        val prevUnit = buf.getShort(prevIdx).toInt() and 0xFFFF
                        val lastUnit = buf.getShort(lastIdx).toInt() and 0xFFFF
                        if (prevUnit == 0x000E && lastUnit == 0x0000) {
                            // Inject Dalvik unused opcode 0x003E (breaks naive JADX/dex2jar linear parsers)
                            buf.putShort(lastIdx, 0x003E.toShort())
                            traps++
                        }
                    }
                }
            }
        }
        return hardened to traps
    }

    private fun readUleb128(bytes: ByteArray, offset: Int): Pair<Int, Int> {
        var result = 0
        var shift = 0
        var pos = offset
        while (pos < bytes.size && shift < 35) {
            val b = bytes[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to pos
    }
}
