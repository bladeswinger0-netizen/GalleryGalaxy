package com.ay.gallery.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected, portable backup format. Pure JVM code, streams in 1 MB chunks.
 *
 *   "AYB1" | iterations:int | salt:16 | repeated [ final:1 | len:int | AES-256-GCM(chunk) ]
 *
 * Key = PBKDF2-HMAC-SHA256(password, salt). The decrypted stream is a list of files.
 */
object Backup {
    private const val MAGIC = 0x41594231
    private const val CHUNK = 1 shl 20
    const val ITERATIONS = 310_000

    class Entry(val name: String, val mime: String, val isVideo: Boolean, val size: Long)

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun cipher(mode: Int, key: SecretKeySpec, counter: Long, last: Boolean): Cipher {
        val nonce = ByteArray(12)
        for (i in 0 until 8) nonce[11 - i] = (counter ushr (8 * i)).toByte()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, nonce))
            updateAAD(byteArrayOf(if (last) 1 else 0))
        }
    }

    private class SealedOut(val out: DataOutputStream, val key: SecretKeySpec) : OutputStream() {
        private val buf = ByteArray(CHUNK)
        private var n = 0
        private var counter = 0L
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            var o = off
            var left = len
            while (left > 0) {
                if (n == CHUNK) emit(false)
                val k = minOf(left, CHUNK - n)
                b.copyInto(buf, n, o, o + k)
                n += k; o += k; left -= k
            }
        }
        fun emit(last: Boolean) {
            val ct = cipher(Cipher.ENCRYPT_MODE, key, counter++, last).doFinal(buf, 0, n)
            out.writeByte(if (last) 1 else 0)
            out.writeInt(ct.size)
            out.write(ct)
            n = 0
        }
    }

    private class SealedIn(val inp: DataInputStream, val key: SecretKeySpec) : InputStream() {
        private var buf = ByteArray(0)
        private var pos = 0
        private var counter = 0L
        private var done = false
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos == buf.size) {
                if (done) return -1
                val last = inp.readByte().toInt() == 1
                val size = inp.readInt()
                if (size < 16 || size > CHUNK + 16) throw IOException("Backup file is damaged")
                val ct = ByteArray(size).also { inp.readFully(it) }
                buf = try {
                    cipher(Cipher.DECRYPT_MODE, key, counter++, last).doFinal(ct)
                } catch (e: java.security.GeneralSecurityException) {
                    throw IOException("Wrong password, or the backup file is damaged")
                }
                pos = 0
                done = last
                if (last && inp.read() != -1) throw IOException("Backup file is damaged")
            }
            val k = minOf(len, buf.size - pos)
            buf.copyInto(b, off, pos, pos + k)
            pos += k
            return k
        }
    }

    class Writer(output: OutputStream, password: CharArray, iterations: Int = ITERATIONS) {
        private val raw = DataOutputStream(output)
        private val sealed: SealedOut
        private val data: DataOutputStream

        init {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            raw.writeInt(MAGIC); raw.writeInt(iterations); raw.write(salt)
            sealed = SealedOut(raw, key(password, salt, iterations))
            data = DataOutputStream(sealed)
        }

        /** [write] must produce exactly [Entry.size] bytes. */
        fun add(e: Entry, write: (OutputStream) -> Unit) {
            data.writeBoolean(true)
            data.writeUTF(e.name); data.writeUTF(e.mime); data.writeBoolean(e.isVideo); data.writeLong(e.size)
            var written = 0L
            write(object : OutputStream() {
                override fun write(b: Int) { data.write(b); written++ }
                override fun write(b: ByteArray, off: Int, len: Int) { data.write(b, off, len); written += len }
            })
            if (written != e.size) throw IOException("File changed while backing up: ${e.name}")
        }

        fun finish() {
            data.writeBoolean(false)
            sealed.emit(true)
            raw.flush()
        }
    }

    private class Limited(val src: InputStream, var left: Long) : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left == 0L) return -1
            val n = src.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw IOException("Backup file is incomplete")
            left -= n
            return n
        }
    }

    /**
     * Reads every file in the backup, calling [onEntry] with its contents. Returns the file count.
     * Throws on a wrong password or on any modified, missing or extra data.
     */
    fun read(input: InputStream, password: CharArray, onEntry: (Entry, InputStream) -> Unit): Int {
        val raw = DataInputStream(input)
        if (raw.readInt() != MAGIC) throw IOException("This is not a GalleryX backup")
        val iterations = raw.readInt()
        if (iterations !in 1..5_000_000) throw IOException("Backup file is damaged")
        val salt = ByteArray(16).also { raw.readFully(it) }
        val data = DataInputStream(SealedIn(raw, key(password, salt, iterations)))
        var count = 0
        try {
            while (data.readBoolean()) {
                val e = Entry(data.readUTF(), data.readUTF(), data.readBoolean(), data.readLong())
                if (e.size < 0) throw IOException("Backup file is damaged")
                val body = Limited(data, e.size)
                onEntry(e, body)
                val skip = ByteArray(1 shl 16)
                while (body.read(skip, 0, skip.size) >= 0) Unit
                count++
            }
            if (data.read() != -1) throw IOException("Backup file is damaged")
        } catch (e: java.io.EOFException) {
            throw IOException("Backup file is incomplete")
        }
        return count
    }
}
