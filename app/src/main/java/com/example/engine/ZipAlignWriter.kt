package com.example.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater

data class ZipEntryInput(
    val name: String,
    val data: ByteArray,
    val forceStored: Boolean = false,
    val alignBytes: Int = 1,
    val fakeEncryptedFlag: Boolean = false
)

data class ZipWriteStats(
    val entryCount: Int,
    val alignedEntriesCount: Int,
    val fakeEncryptedEntriesCount: Int,
    val centralDirectoryOffset: Long,
    val centralDirectorySize: Long,
    val eocdOffset: Long
)

/**
 * Low-level ZIP writer supporting exact byte-boundary Zipalign (4-byte for resources.arsc,
 * 4096-byte for native .so libraries) via Local File Header extra-field padding and optional
 * Fake ZIP Encryption Bit (0x0001) without encrypting payload bytes.
 */
object ZipAlignWriter {

    private const val LFH_SIG = 0x04034B50
    private const val CDH_SIG = 0x02014B50
    private const val EOCD_SIG = 0x06054B50

    private const val METHOD_STORED = 0
    private const val METHOD_DEFLATED = 8
    private const val FLAG_FAKE_ENCRYPTED = 0x0001
    private const val FLAG_UTF8 = 0x0800

    private data class WrittenRecord(
        val nameBytes: ByteArray,
        val flags: Int,
        val method: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
        val extraBytes: ByteArray
    )

    fun writeZip(entries: List<ZipEntryInput>, outputFile: File): ZipWriteStats {
        outputFile.parentFile?.mkdirs()
        val records = mutableListOf<WrittenRecord>()
        var alignedCount = 0
        var fakeEncryptedCount = 0

        FileOutputStream(outputFile).buffered().use { fos ->
            var offset = 0L

            for (entry in entries) {
                val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                val crc = CRC32().apply { update(entry.data) }.value

                val shouldStore = entry.forceStored ||
                    entry.name == "resources.arsc" ||
                    entry.name.endsWith(".so", ignoreCase = true)

                val method: Int
                val payload: ByteArray
                if (shouldStore) {
                    method = METHOD_STORED
                    payload = entry.data
                } else {
                    val compressed = deflateRaw(entry.data)
                    if (compressed.size < entry.data.size) {
                        method = METHOD_DEFLATED
                        payload = compressed
                    } else {
                        method = METHOD_STORED
                        payload = entry.data
                    }
                }

                // Calculate exact padding for STORED entries requiring alignment
                val align = if (method == METHOD_STORED && entry.alignBytes > 1) entry.alignBytes else 1
                val baseDataOffset = offset + 30L + nameBytes.size
                val extraBytes = if (align > 1) {
                    val rem = (baseDataOffset % align).toInt()
                    val padLen = if (rem == 0) 0 else align - rem
                    alignedCount++
                    ByteArray(padLen)
                } else {
                    ByteArray(0)
                }

                var flags = FLAG_UTF8
                if (entry.fakeEncryptedFlag) {
                    flags = flags or FLAG_FAKE_ENCRYPTED
                    fakeEncryptedCount++
                }

                val lfh = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(LFH_SIG)
                    putShort(20) // version needed to extract (2.0)
                    putShort(flags.toShort())
                    putShort(method.toShort())
                    putShort(0) // mod time
                    putShort(0x5421.toShort()) // fixed deterministic DOS date
                    putInt(crc.toInt())
                    putInt(payload.size)
                    putInt(entry.data.size)
                    putShort(nameBytes.size.toShort())
                    putShort(extraBytes.size.toShort())
                }.array()

                fos.write(lfh)
                fos.write(nameBytes)
                if (extraBytes.isNotEmpty()) fos.write(extraBytes)
                fos.write(payload)

                records.add(
                    WrittenRecord(
                        nameBytes = nameBytes,
                        flags = flags,
                        method = method,
                        crc32 = crc,
                        compressedSize = payload.size.toLong(),
                        uncompressedSize = entry.data.size.toLong(),
                        localHeaderOffset = offset,
                        extraBytes = extraBytes
                    )
                )

                offset += 30L + nameBytes.size + extraBytes.size + payload.size
            }

            val cdStart = offset
            for (rec in records) {
                val cdh = ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(CDH_SIG)
                    putShort(20) // version made by
                    putShort(20) // version needed
                    putShort(rec.flags.toShort())
                    putShort(rec.method.toShort())
                    putShort(0) // mod time
                    putShort(0x5421.toShort()) // mod date
                    putInt(rec.crc32.toInt())
                    putInt(rec.compressedSize.toInt())
                    putInt(rec.uncompressedSize.toInt())
                    putShort(rec.nameBytes.size.toShort())
                    putShort(0) // extra length in CD
                    putShort(0) // comment length
                    putShort(0) // disk number
                    putShort(0) // internal attrs
                    putInt(0) // external attrs
                    putInt(rec.localHeaderOffset.toInt())
                }.array()
                fos.write(cdh)
                fos.write(rec.nameBytes)
                offset += 46L + rec.nameBytes.size
            }
            val cdSize = offset - cdStart
            val eocdOff = offset

            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(EOCD_SIG)
                putShort(0)
                putShort(0)
                putShort(records.size.toShort())
                putShort(records.size.toShort())
                putInt(cdSize.toInt())
                putInt(cdStart.toInt())
                putShort(0)
            }.array()
            fos.write(eocd)
            fos.flush()

            return ZipWriteStats(
                entryCount = records.size,
                alignedEntriesCount = alignedCount,
                fakeEncryptedEntriesCount = fakeEncryptedCount,
                centralDirectoryOffset = cdStart,
                centralDirectorySize = cdSize,
                eocdOffset = eocdOff
            )
        }
    }

    private fun deflateRaw(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val buffer = ByteArray(8192)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            if (count == 0 && deflater.needsInput()) break
            out.write(buffer, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }
}
