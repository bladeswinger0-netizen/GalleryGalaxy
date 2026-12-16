package com.ay.gallery.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chunked AES-256-GCM stream format. Pure JVM code, no Android imports.
 *
 *   magic "AYV1" | 16-byte random salt | repeated [ final:1 byte | len:int | ciphertext+tag ]
 *
 * Each file gets its own key = HMAC-SHA256(master, salt). The nonce is the chunk counter and the
 * "final" flag is authenticated, so edited, reordered or truncated files are rejected.
 * Memory use is one chunk, whatever the file size.
 */
object VaultCrypto {
    private const val MAGIC = 0x41595631
    const val CHUNK = 1 shl 20
    private val random = SecureRandom()

    private fun fileKey(master: ByteArray, salt: ByteArray): SecretKeySpec {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(master, "HmacSHA256")) }
        return SecretKeySpec(mac.doFinal(salt), "AES")
    }

    private fun cipher(mode: Int, key: SecretKeySpec, counter: Long, last: Boolean): Cipher {
        val nonce = ByteArray(12)
        for (i in 0 until 8) nonce[11 - i] = (counter ushr (8 * i)).toByte()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, nonce))
            updateAAD(byteArrayOf(if (last) 1 else 0))
        }
    }

    private fun fill(input: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    /** Encrypts [input] into [output]; returns the SHA-256 of the plaintext. */
    fun encrypt(master: ByteArray, input: InputStream, output: OutputStream): ByteArray {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val key = fileKey(master, salt)
        val out = DataOutputStream(output)
        out.writeInt(MAGIC)
        out.write(salt)
        val sha = MessageDigest.getInstance("SHA-256")
        var cur = ByteArray(CHUNK)
        var next = ByteArray(CHUNK)
        var curLen = fill(input, cur)
        var counter = 0L
        while (true) {
            val nextLen = if (curLen == CHUNK) fill(input, next) else 0
            val last = nextLen == 0
            sha.update(cur, 0, curLen)
            val ct = cipher(Cipher.ENCRYPT_MODE, key, counter++, last).doFinal(cur, 0, curLen)
            out.writeByte(if (last) 1 else 0)
            out.writeInt(ct.size)
            out.write(ct)
            if (last) break
            val t = cur; cur = next; next = t
            curLen = nextLen
        }
        out.flush()
        return sha.digest()
    }

    /** Decrypts [input] into [output]; returns the SHA-256 of the plaintext. Throws if tampered. */
    fun decrypt(master: ByteArray, input: InputStream, output: OutputStream): ByteArray {
        val inp = DataInputStream(input)
        if (inp.readInt() != MAGIC) throw IOException("Not a vault file")
        val salt = ByteArray(16).also { inp.readFully(it) }
        val key = fileKey(master, salt)
        val sha = MessageDigest.getInstance("SHA-256")
        var counter = 0L
        while (true) {
            val last = inp.readByte().toInt() == 1
            val len = inp.readInt()
            if (len < 16 || len > CHUNK + 16) throw IOException("Corrupt chunk")
            val ct = ByteArray(len).also { inp.readFully(it) }
            val pt = cipher(Cipher.DECRYPT_MODE, key, counter++, last).doFinal(ct)
            sha.update(pt)
            output.write(pt)
            if (last) break
        }
        if (inp.read() != -1) throw IOException("Trailing data")
        output.flush()
        return sha.digest()
    }
}
