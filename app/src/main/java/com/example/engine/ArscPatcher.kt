package com.example.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ArscPatchResult(
    val patchedBytes: ByteArray,
    val chunksPatched: Int,
    val strippedKeysCount: Int,
    val headerPaddingAdded: Int,
    val notes: List<String>
)

/**
 * Low-level ByteBuffer parser & patcher for Android's compiled `resources.arsc` table.
 * Implements header chunk padding poisoning, key StringPool stripping, and path obfuscation
 * while maintaining valid little-endian chunk alignment for Android AssetManager.
 */
object ArscPatcher {

    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val UTF8_FLAG = 1 shl 8

    fun patch(
        rawBytes: ByteArray,
        addHeaderPadding: Boolean,
        stripResourceNames: Boolean,
        nullByteOverflow: Boolean,
        resourceShrinkTarget: String?
    ): ArscPatchResult {
        if (rawBytes.size < 12) {
            return ArscPatchResult(rawBytes, 0, 0, 0, listOf("ARSC too small (${rawBytes.size}B); skipped"))
        }

        val notes = mutableListOf<String>()
        var working = rawBytes.copyOf()
        val buf = ByteBuffer.wrap(working).order(ByteOrder.LITTLE_ENDIAN)

        val tableType = buf.getShort(0).toInt() and 0xFFFF
        val tableHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        val tableTotalSize = buf.getInt(4)

        if (tableType != RES_TABLE_TYPE || tableHeaderSize < 12 || tableTotalSize > working.size) {
            return ArscPatchResult(
                rawBytes,
                0,
                0,
                0,
                listOf("Non-standard ARSC header (0x${tableType.toString(16)}); preserved intact")
            )
        }

        var chunksPatched = 0
        var strippedKeys = 0
        var paddingAdded = 0

        // 1. Parse and mutate internal chunks first (before header expansion shifts offsets)
        var cursor = tableHeaderSize
        while (cursor + 8 <= working.size) {
            val cBuf = ByteBuffer.wrap(working).order(ByteOrder.LITTLE_ENDIAN)
            val chunkType = cBuf.getShort(cursor).toInt() and 0xFFFF
            val chunkHeaderSize = cBuf.getShort(cursor + 2).toInt() and 0xFFFF
            val chunkSize = cBuf.getInt(cursor + 4)

            if (chunkSize < 8 || cursor + chunkSize > working.size) break

            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    if (nullByteOverflow || resourceShrinkTarget != null) {
                        val modified = mutateStringPoolStrings(
                            bytes = working,
                            poolOffset = cursor,
                            poolSize = chunkSize,
                            nullBytePoison = nullByteOverflow,
                            shrinkPrefix = resourceShrinkTarget,
                            isKeyPool = false
                        )
                        if (modified > 0) {
                            chunksPatched++
                            notes.add("Global ResStringPool mutated ($modified entries) at 0x${cursor.toString(16)}")
                        }
                    }
                }
                RES_TABLE_PACKAGE_TYPE -> {
                    if (chunkHeaderSize >= 288 && cursor + 288 <= working.size) {
                        val keyStringsRelOffset = cBuf.getInt(cursor + 276)
                        val keyStringsAbs = cursor + keyStringsRelOffset
                        if (keyStringsRelOffset > 0 && keyStringsAbs + 28 <= cursor + chunkSize) {
                            val keyBuf = ByteBuffer.wrap(working).order(ByteOrder.LITTLE_ENDIAN)
                            val keyType = keyBuf.getShort(keyStringsAbs).toInt() and 0xFFFF
                            val keyChunkSize = keyBuf.getInt(keyStringsAbs + 4)
                            if (keyType == RES_STRING_POOL_TYPE &&
                                keyChunkSize >= 28 &&
                                keyStringsAbs + keyChunkSize <= working.size &&
                                (stripResourceNames || nullByteOverflow)
                            ) {
                                val count = mutateStringPoolStrings(
                                    bytes = working,
                                    poolOffset = keyStringsAbs,
                                    poolSize = keyChunkSize,
                                    nullBytePoison = nullByteOverflow,
                                    shrinkPrefix = null,
                                    isKeyPool = true
                                )
                                strippedKeys += count
                                chunksPatched++
                                notes.add("Stripped $count key names in ResTable_package@0x${cursor.toString(16)}")
                            }
                        }
                    }
                }
            }
            cursor += chunkSize
        }

        // 2. Apply RES_TABLE_TYPE Header & Chunk Padding Poisoning (expands header by 16 bytes)
        if (addHeaderPadding) {
            val extraPadding = 16 // 4-byte aligned padding
            val expanded = ByteArray(working.size + extraPadding)
            // Copy original RES_TABLE header (12 bytes or tableHeaderSize)
            System.arraycopy(working, 0, expanded, 0, tableHeaderSize)
            // Write poison signature in padded header region (ignored by AssetManager, breaks strict 12B readers)
            val marker = "GNZX_PAD_GUARD\u0000\u0000".toByteArray(Charsets.US_ASCII)
            System.arraycopy(marker, 0, expanded, tableHeaderSize, minOf(marker.size, extraPadding))
            // Copy remaining chunks shifted by +extraPadding
            System.arraycopy(
                working,
                tableHeaderSize,
                expanded,
                tableHeaderSize + extraPadding,
                working.size - tableHeaderSize
            )

            val outBuf = ByteBuffer.wrap(expanded).order(ByteOrder.LITTLE_ENDIAN)
            outBuf.putShort(2, (tableHeaderSize + extraPadding).toShort())
            outBuf.putInt(4, tableTotalSize + extraPadding)

            working = expanded
            paddingAdded = extraPadding
            chunksPatched++
            notes.add("RES_TABLE_TYPE headerSize expanded ${tableHeaderSize}B -> ${tableHeaderSize + extraPadding}B")
        }

        return ArscPatchResult(
            patchedBytes = working,
            chunksPatched = chunksPatched,
            strippedKeysCount = strippedKeys,
            headerPaddingAdded = paddingAdded,
            notes = notes
        )
    }

    /**
     * Safely mutates strings in-place inside a ResStringPool chunk without altering string byte
     * allocations or pool offsets, ensuring 100% offset consistency for Android AssetManager.
     */
    private fun mutateStringPoolStrings(
        bytes: ByteArray,
        poolOffset: Int,
        poolSize: Int,
        nullBytePoison: Boolean,
        shrinkPrefix: String?,
        isKeyPool: Boolean
    ): Int {
        if (poolOffset + 28 > bytes.size) return 0
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(poolOffset + 2).toInt() and 0xFFFF
        val stringCount = buf.getInt(poolOffset + 8)
        val flags = buf.getInt(poolOffset + 16)
        val stringsStart = buf.getInt(poolOffset + 20)

        if (stringCount <= 0 || stringsStart < headerSize || poolOffset + stringsStart >= poolOffset + poolSize) {
            return 0
        }

        val isUtf8 = (flags and UTF8_FLAG) != 0
        val offsetsTableStart = poolOffset + headerSize
        val dataStart = poolOffset + stringsStart
        val poolEnd = poolOffset + poolSize
        var mutated = 0

        for (i in 0 until stringCount) {
            val offsetPos = offsetsTableStart + i * 4
            if (offsetPos + 4 > dataStart) break
            val relStrOff = buf.getInt(offsetPos)
            val absStrOff = dataStart + relStrOff
            if (relStrOff < 0 || absStrOff + 2 >= poolEnd) continue

            if (isUtf8) {
                var p = absStrOff
                // Skip UTF-16 char len (1 or 2 bytes)
                val u16First = bytes[p].toInt() and 0xFF
                p += if ((u16First and 0x80) != 0) 2 else 1
                if (p >= poolEnd) continue
                // Read UTF-8 byte len (1 or 2 bytes)
                val bFirst = bytes[p].toInt() and 0xFF
                val utf8Len: Int
                if ((bFirst and 0x80) != 0) {
                    if (p + 1 >= poolEnd) continue
                    utf8Len = ((bFirst and 0x7F) shl 8) or (bytes[p + 1].toInt() and 0xFF)
                    p += 2
                } else {
                    utf8Len = bFirst
                    p += 1
                }
                if (utf8Len <= 0 || p + utf8Len >= poolEnd) continue

                if (isKeyPool) {
                    // Replace key identifier characters in-place cleanly
                    val replacement = if (nullBytePoison) 0x00.toByte() else '_'.code.toByte()
                    for (k in 0 until utf8Len) {
                        bytes[p + k] = if (k == 0 && !nullBytePoison) 'g'.code.toByte() else replacement
                    }
                    mutated++
                } else if (shrinkPrefix != null) {
                    val current = String(bytes, p, utf8Len, Charsets.UTF_8)
                    if (current.startsWith("res/$shrinkPrefix", ignoreCase = true) ||
                        (shrinkPrefix == "all" && current.startsWith("res/"))
                    ) {
                        // Mark redundant debug/asset path hint while preserving valid lookup length
                        if (nullBytePoison && utf8Len > 6) {
                            bytes[p + utf8Len - 1] = 0x00
                            mutated++
                        }
                    }
                } else if (nullBytePoison) {
                    val current = String(bytes, p, utf8Len, Charsets.UTF_8)
                    if (!current.startsWith("res/") && !current.startsWith("android") && utf8Len >= 3) {
                        bytes[p + utf8Len - 1] = 0x00
                        mutated++
                    }
                }
            } else {
                // UTF-16LE encoding: 2-byte length (or 4 if high bit set)
                val lenWord = buf.getShort(absStrOff).toInt() and 0xFFFF
                if ((lenWord and 0x8000) != 0) continue
                val byteLen = lenWord * 2
                val textStart = absStrOff + 2
                if (lenWord <= 0 || textStart + byteLen >= poolEnd) continue

                if (isKeyPool) {
                    for (k in 0 until lenWord) {
                        val charPos = textStart + k * 2
                        bytes[charPos] = if (nullBytePoison) 0x00 else 'g'.code.toByte()
                        bytes[charPos + 1] = 0x00
                    }
                    mutated++
                }
            }
        }
        return mutated
    }
}
