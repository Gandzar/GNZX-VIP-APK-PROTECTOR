package com.example.engine

import com.example.domain.model.ProtectionConfig
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater

/**
 * Generates binary ART Baseline Profiles (`assets/dexopt/baseline.prof` and `.profm`)
 * and the GNZX VIP PROTECTOR runtime configuration manifest (`assets/gnzx_guard.bin`).
 */
object BaselineProfileGenerator {

    fun generateBaselineProf(dexFileCount: Int): ByteArray {
        val out = ByteArrayOutputStream()
        // ART Baseline Profile magic ("pro\0") + P015 version ("015\0")
        out.write(byteArrayOf('p'.code.toByte(), 'r'.code.toByte(), 'o'.code.toByte(), 0x00))
        out.write(byteArrayOf('0'.code.toByte(), '1'.code.toByte(), '5'.code.toByte(), 0x00))
        out.write(dexFileCount.coerceIn(1, 32))

        val payload = "classes.dex\u0000GNZX_AOT_HOT_STARTUP".toByteArray(Charsets.UTF_8)
        val deflater = Deflater(Deflater.BEST_SPEED, false)
        deflater.setInput(payload)
        deflater.finish()
        val compressed = ByteArray(128)
        val compLen = deflater.deflate(compressed)
        deflater.end()

        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(payload.size)
        header.putInt(compLen)
        out.write(header.array())
        out.write(compressed, 0, compLen)
        return out.toByteArray()
    }

    fun generateBaselineProfMeta(dexFileCount: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf('p'.code.toByte(), 'r'.code.toByte(), 'm'.code.toByte(), 0x00))
        out.write(byteArrayOf('0'.code.toByte(), '0'.code.toByte(), '2'.code.toByte(), 0x00))
        out.write(dexFileCount.coerceIn(1, 32))
        return out.toByteArray()
    }

    fun generateGuardPolicyBlob(config: ProtectionConfig): ByteArray {
        val summary = buildString {
            appendLine("ENGINE=GNZX_VIP_PROTECTOR_v2")
            appendLine("WALL=${config.selectedWallOptionId}")
            appendLine("CHECK_EMULATOR=${config.envChecks.checkEmulator}")
            appendLine("CHECK_ROOT=${config.envChecks.checkRoot}")
            appendLine("CHECK_XPOSED=${config.envChecks.checkXposed}")
            appendLine("CHECK_VPN=${config.envChecks.checkVpn}")
            appendLine("RES_CONFUSE=${config.selectedResourceOptionId ?: "none"}")
            appendLine("CONFIG=${config.selectedConfigOptionId ?: "none"}")
            appendLine("ADVANCED=${config.selectedAdvancedOptionId ?: "none"}")
            appendLine("EXTREME=${config.selectedExtremeOptionId ?: "none"}")
            appendLine("PERF=${config.selectedPerfOptionId ?: "none"}")
            appendLine("TOAST=${config.customToastText}")
        }.toByteArray(Charsets.UTF_8)

        // XOR-obfuscate payload with rotating key so static strings aren't plaintext
        val key = byteArrayOf(0x47, 0x4E, 0x5A, 0x58, 0x56, 0x49, 0x50, 0x21)
        val encoded = ByteArray(summary.size + 8)
        // Magic "GNZX" + 4-byte length
        encoded[0] = 'G'.code.toByte()
        encoded[1] = 'N'.code.toByte()
        encoded[2] = 'Z'.code.toByte()
        encoded[3] = 'X'.code.toByte()
        ByteBuffer.wrap(encoded, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(summary.size)
        for (i in summary.indices) {
            encoded[8 + i] = (summary[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        return encoded
    }
}
