package com.example.engine

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * Pure-Kotlin APK Signer implementing:
 * 1. JAR v1 MANIFEST.MF entry SHA-256 digests
 * 2. Official Android APK Signature Scheme v2 Signing Block (ID 0x7109871a)
 *    using a persistent RSA-2048 self-signed X.509 v3 test certificate.
 */
object ApkSigner {

    private const val APK_SIG_BLOCK_MAGIC_LO = 0x20676953204B5041L // "APK Sig "
    private const val APK_SIG_BLOCK_MAGIC_HI = 0x3234206B636F6C42L // "Block 42"
    private const val APK_SIGNATURE_SCHEME_V2_BLOCK_ID = 0x7109871a
    private const val SIGNATURE_RSA_PKCS1_V15_WITH_SHA256 = 0x0103
    private const val CONTENT_DIGEST_CHUNKED_SHA256 = 0x0103
    private const val CHUNK_SIZE_BYTES = 1024 * 1024

    data class SigningIdentity(
        val privateKey: PrivateKey,
        val publicKeyDer: ByteArray,
        val certificateDer: ByteArray,
        val fingerprintSha256: String
    )

    fun loadOrCreateSigningIdentity(context: Context): SigningIdentity {
        val dir = File(context.filesDir, "keystore").apply { mkdirs() }
        val privFile = File(dir, "gnzx_test_priv.der")
        val pubFile = File(dir, "gnzx_test_pub.der")
        val certFile = File(dir, "gnzx_test_cert.der")

        if (privFile.exists() && pubFile.exists() && certFile.exists()) {
            return runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pubBytes = pubFile.readBytes()
                val certBytes = certFile.readBytes()
                SigningIdentity(
                    privateKey = priv,
                    publicKeyDer = pubBytes,
                    certificateDer = certBytes,
                    fingerprintSha256 = sha256Hex(certBytes)
                )
            }.getOrElse {
                generateAndSaveIdentity(privFile, pubFile, certFile)
            }
        }
        return generateAndSaveIdentity(privFile, pubFile, certFile)
    }

    private fun generateAndSaveIdentity(
        privFile: File,
        pubFile: File,
        certFile: File
    ): SigningIdentity {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp: KeyPair = kpg.generateKeyPair()
        val certDer = buildSelfSignedX509Certificate(kp)
        privFile.writeBytes(kp.private.encoded)
        pubFile.writeBytes(kp.public.encoded)
        certFile.writeBytes(certDer)
        return SigningIdentity(
            privateKey = kp.private,
            publicKeyDer = kp.public.encoded,
            certificateDer = certDer,
            fingerprintSha256 = sha256Hex(certDer)
        )
    }

    fun buildJarManifest(entries: List<ZipEntryInput>): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        val sb = StringBuilder()
        sb.append("Manifest-Version: 1.0\r\n")
        sb.append("Created-By: GNZX VIP PROTECTOR v2.0\r\n\r\n")
        for (entry in entries) {
            if (entry.name.startsWith("META-INF/")) continue
            val digest = Base64.encodeToString(md.digest(entry.data), Base64.NO_WRAP)
            sb.append("Name: ").append(entry.name).append("\r\n")
            sb.append("SHA-256-Digest: ").append(digest).append("\r\n\r\n")
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    /**
     * Inserts an APK Signature Scheme v2 Signing Block immediately before the Central Directory
     * and updates the Central Directory offset in EOCD.
     */
    fun signApkV2(
        apkFile: File,
        stats: ZipWriteStats,
        identity: SigningIdentity
    ): String {
        val cdOffset = stats.centralDirectoryOffset
        val cdSize = stats.centralDirectorySize
        val eocdOffset = stats.eocdOffset

        val allBytes = apkFile.readBytes()
        val contentsSection = allBytes.copyOfRange(0, cdOffset.toInt())
        val cdSection = allBytes.copyOfRange(cdOffset.toInt(), eocdOffset.toInt())
        val eocdSection = allBytes.copyOfRange(eocdOffset.toInt(), allBytes.size)

        // Compute APK v2 Chunked SHA-256 digest over contents, CD, and EOCD
        // (Note: EOCD cdOffset field is patched to contentsSection.size during digest per v2 spec)
        val digestEocd = eocdSection.copyOf()
        ByteBuffer.wrap(digestEocd).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, contentsSection.size)

        val contentDigest = computeApkV2ChunkedSha256(contentsSection, cdSection, digestEocd)

        // Build SignedData:
        //   sequence of digests: (algId = 0x0103, digest)
        //   sequence of certificates: (certDer)
        //   sequence of additional attributes: empty
        val digestsSeq = lengthPrefixed(
            ByteBuffer.allocate(8 + contentDigest.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(SIGNATURE_RSA_PKCS1_V15_WITH_SHA256)
                putInt(contentDigest.size)
                put(contentDigest)
            }.array()
        )
        val certsSeq = lengthPrefixed(identity.certificateDer)
        val attrsSeq = ByteArray(0)

        val signedData = ByteArrayOutputStream().apply {
            writeIntLE(digestsSeq.size)
            write(digestsSeq)
            writeIntLE(certsSeq.size)
            write(certsSeq)
            writeIntLE(attrsSeq.size)
            write(attrsSeq)
        }.toByteArray()

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(identity.privateKey)
            update(signedData)
        }.sign()

        val signaturesSeq = lengthPrefixed(
            ByteBuffer.allocate(8 + sig.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(SIGNATURE_RSA_PKCS1_V15_WITH_SHA256)
                putInt(sig.size)
                put(sig)
            }.array()
        )

        val signerBytes = ByteArrayOutputStream().apply {
            writeIntLE(signedData.size)
            write(signedData)
            writeIntLE(signaturesSeq.size)
            write(signaturesSeq)
            writeIntLE(identity.publicKeyDer.size)
            write(identity.publicKeyDer)
        }.toByteArray()

        val signersSeq = lengthPrefixed(signerBytes)
        val v2SchemeValue = ByteArrayOutputStream().apply {
            writeIntLE(signersSeq.size)
            write(signersSeq)
        }.toByteArray()

        // Pair: uint64 pairLen + uint32 id + value
        val pairLen = 4L + v2SchemeValue.size
        val pairBytes = ByteArrayOutputStream().apply {
            writeLongLE(pairLen)
            writeIntLE(APK_SIGNATURE_SCHEME_V2_BLOCK_ID)
            write(v2SchemeValue)
        }.toByteArray()

        // Total APK Signing Block:
        //   uint64 sizeOfBlock (excludes this 8-byte field)
        //   pairs...
        //   uint64 sizeOfBlock (repeated)
        //   16-byte magic ("APK Sig Block 42")
        val blockBodySize = pairBytes.size.toLong() + 8L + 16L
        val signingBlock = ByteArrayOutputStream().apply {
            writeLongLE(blockBodySize)
            write(pairBytes)
            writeLongLE(blockBodySize)
            writeLongLE(APK_SIG_BLOCK_MAGIC_LO)
            writeLongLE(APK_SIG_BLOCK_MAGIC_HI)
        }.toByteArray()

        val newCdOffset = contentsSection.size + signingBlock.size
        val updatedEocd = eocdSection.copyOf()
        ByteBuffer.wrap(updatedEocd).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, newCdOffset)

        RandomAccessFile(apkFile, "rw").use { raf ->
            raf.setLength(0)
            raf.write(contentsSection)
            raf.write(signingBlock)
            raf.write(cdSection)
            raf.write(updatedEocd)
        }

        return identity.fingerprintSha256
    }

    private fun computeApkV2ChunkedSha256(
        contents: ByteArray,
        cd: ByteArray,
        eocd: ByteArray
    ): ByteArray {
        val chunkDigests = mutableListOf<ByteArray>()
        val md = MessageDigest.getInstance("SHA-256")

        fun processSection(section: ByteArray) {
            var offset = 0
            while (offset < section.size) {
                val len = minOf(CHUNK_SIZE_BYTES, section.size - offset)
                md.reset()
                md.update(0xA5.toByte())
                md.update(intToLE(len))
                md.update(section, offset, len)
                chunkDigests.add(md.digest())
                offset += len
            }
            if (section.isEmpty()) {
                md.reset()
                md.update(0xA5.toByte())
                md.update(intToLE(0))
                chunkDigests.add(md.digest())
            }
        }

        processSection(contents)
        processSection(cd)
        processSection(eocd)

        md.reset()
        md.update(0x5A.toByte())
        md.update(intToLE(chunkDigests.size))
        for (d in chunkDigests) {
            md.update(d)
        }
        return md.digest()
    }

    /**
     * Builds a minimal DER-encoded X.509 v3 self-signed certificate for CN=GNZX VIP PROTECTOR.
     */
    private fun buildSelfSignedX509Certificate(kp: KeyPair): ByteArray {
        val serial = derInteger(BigInteger.valueOf(System.currentTimeMillis()).toByteArray())
        // SHA256withRSA OID: 1.2.840.113549.1.1.11
        val sigAlg = derSequence(
            byteArrayOf(
                0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
                0x05, 0x00
            )
        )
        // CN=GNZX VIP PROTECTOR
        val cnOid = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)
        val cnVal = derUtf8String("GNZX VIP PROTECTOR")
        val rdn = derSet(derSequence(cnOid + cnVal))
        val name = derSequence(rdn)

        // Validity: 2025-01-01 to 2050-01-01 (GeneralizedTime / UTCTime)
        val notBefore = derUtcTime("250101000000Z")
        val notAfter = derUtcTime("500101000000Z")
        val validity = derSequence(notBefore + notAfter)

        val version = byteArrayOf(0xA0.toByte(), 0x03, 0x02, 0x01, 0x02) // v3
        val spki = kp.public.encoded

        val tbsCert = derSequence(version + serial + sigAlg + name + validity + name + spki)
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(kp.private)
            update(tbsCert)
        }.sign()

        val bitStringSig = derBitString(signature)
        return derSequence(tbsCert + sigAlg + bitStringSig)
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val lenBytes = when {
            content.size < 128 -> byteArrayOf(content.size.toByte())
            content.size < 256 -> byteArrayOf(0x81.toByte(), content.size.toByte())
            else -> byteArrayOf(0x82.toByte(), (content.size shr 8).toByte(), content.size.toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + content
    }

    private fun derSequence(content: ByteArray) = derTag(0x30, content)
    private fun derSet(content: ByteArray) = derTag(0x31, content)
    private fun derInteger(content: ByteArray): ByteArray {
        val normalized = if (content.isEmpty() || (content[0].toInt() and 0x80) != 0) {
            byteArrayOf(0x00) + content
        } else content
        return derTag(0x02, normalized)
    }
    private fun derUtf8String(text: String) = derTag(0x0C, text.toByteArray(Charsets.UTF_8))
    private fun derUtcTime(utc: String) = derTag(0x17, utc.toByteArray(Charsets.US_ASCII))
    private fun derBitString(bytes: ByteArray) = derTag(0x03, byteArrayOf(0x00) + bytes)

    private fun lengthPrefixed(item: ByteArray): ByteArray =
        ByteBuffer.allocate(4 + item.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(item.size)
            .put(item)
            .array()

    private fun ByteArrayOutputStream.writeIntLE(value: Int) {
        write(intToLE(value))
    }

    private fun ByteArrayOutputStream.writeLongLE(value: Long) {
        write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array())
    }

    private fun intToLE(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
            .take(16) + "..."
}
