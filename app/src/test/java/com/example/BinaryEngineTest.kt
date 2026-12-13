package com.example

import com.example.engine.ArscPatcher
import com.example.engine.DexPatcher
import com.example.engine.ZipAlignWriter
import com.example.engine.ZipEntryInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32

class BinaryEngineTest {

    @Test
    fun `dexPatcher recalculates valid SHA-1 and Adler-32 checksum`() {
        val dex = ByteArray(256)
        // "dex\n035\0"
        val magic = "dex\n035\u0000".toByteArray(Charsets.US_ASCII)
        System.arraycopy(magic, 0, dex, 0, magic.size)
        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x20, dex.size) // file_size
        buf.putInt(0x24, 0x70) // header_size
        buf.putInt(0x28, 0x12345678) // endian_tag

        val result = DexPatcher.patch(
            rawBytes = dex,
            injectDeadBranchTraps = true,
            controlFlowHardening = true,
            hotMethodLocality = true
        )

        val out = result.patchedBytes
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)

        // Verify SHA-1 at 0x0C..0x1F
        val expectedSha1 = MessageDigest.getInstance("SHA-1").apply {
            update(out, 0x20, out.size - 0x20)
        }.digest()
        val actualSha1 = out.copyOfRange(0x0C, 0x20)
        assertTrue(expectedSha1.contentEquals(actualSha1))

        // Verify Adler-32 at 0x08..0x0B
        val expectedAdler = Adler32().apply { update(out, 0x0C, out.size - 0x0C) }.value.toInt()
        assertEquals(expectedAdler, outBuf.getInt(0x08))
    }

    @Test
    fun `arscPatcher expands RES_TABLE_TYPE headerSize cleanly`() {
        val arsc = ByteArray(64)
        val buf = ByteBuffer.wrap(arsc).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0, 0x0002.toShort()) // RES_TABLE_TYPE
        buf.putShort(2, 12.toShort()) // headerSize
        buf.putInt(4, arsc.size) // total size
        buf.putInt(8, 1) // packageCount

        val res = ArscPatcher.patch(
            rawBytes = arsc,
            addHeaderPadding = true,
            stripResourceNames = false,
            nullByteOverflow = false,
            resourceShrinkTarget = null
        )

        val outBuf = ByteBuffer.wrap(res.patchedBytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(28, outBuf.getShort(2).toInt() and 0xFFFF)
        assertEquals(arsc.size + 16, outBuf.getInt(4))
        assertEquals(16, res.headerPaddingAdded)
    }

    @Test
    fun `zipAlignWriter aligns resources arsc to 4 bytes and sets fake encryption bit`() {
        val tempFile = File.createTempFile("test_aligned", ".apk")
        tempFile.deleteOnExit()

        val entries = listOf(
            ZipEntryInput(
                name = "AndroidManifest.xml",
                data = "<manifest/>".toByteArray(),
                fakeEncryptedFlag = true
            ),
            ZipEntryInput(
                name = "resources.arsc",
                data = ByteArray(128) { 0x42 },
                forceStored = true,
                alignBytes = 4,
                fakeEncryptedFlag = true
            )
        )

        val stats = ZipAlignWriter.writeZip(entries, tempFile)
        assertEquals(2, stats.entryCount)
        assertEquals(2, stats.fakeEncryptedEntriesCount)
        assertEquals(1, stats.alignedEntriesCount)

        // Parse local file headers to verify 4-byte data offset alignment for resources.arsc
        val bytes = tempFile.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        // First LFH
        val flags0 = buf.getShort(6).toInt() and 0xFFFF
        assertTrue((flags0 and 0x0001) != 0)
        val nameLen0 = buf.getShort(26).toInt() and 0xFFFF
        val extraLen0 = buf.getShort(28).toInt() and 0xFFFF
        val compSize0 = buf.getInt(18)
        val secondLfhOff = 30 + nameLen0 + extraLen0 + compSize0

        val nameLen1 = buf.getShort(secondLfhOff + 26).toInt() and 0xFFFF
        val extraLen1 = buf.getShort(secondLfhOff + 28).toInt() and 0xFFFF
        val arscDataOff = secondLfhOff + 30 + nameLen1 + extraLen1
        assertEquals(0, arscDataOff % 4)
    }
}
