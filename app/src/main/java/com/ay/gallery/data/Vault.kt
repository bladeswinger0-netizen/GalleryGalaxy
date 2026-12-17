package com.ay.gallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.exifinterface.media.ExifInterface
import com.ay.gallery.core.VaultCrypto
import com.ay.gallery.core.Backup
import java.io.InputStream
import com.ay.gallery.ui.loadBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class VaultEntry(val id: String, val name: String, val mime: String, val isVideo: Boolean, val size: Long)

/**
 * Encrypted private storage. Files, thumbnails and even file names are encrypted with a random
 * master secret, which is itself wrapped by a non-exportable Android Keystore key.
 */
class Vault(private val ctx: Context, dirName: String = "vault") {
    private val dir = File(ctx.filesDir, dirName).apply { mkdirs() }
    private val playDir = File(ctx.cacheDir, "vault_play")
    private var cached: ByteArray? = null

    @Synchronized
    private fun master(): ByteArray {
        cached?.let { return it }
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "ay_gallery_vault"
        val file = File(dir, "key.bin")
        if (file.exists()) {
            // Never regenerate here: a new key would make existing items unreadable.
            val k = ks.getKey(alias, null) as? SecretKey ?: throw IOException("Vault key is missing from the Keystore")
            val raw = file.readBytes()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, raw, 0, 12))
            return c.doFinal(raw, 12, raw.size - 12).also { cached = it }
        }
        if (dir.listFiles().orEmpty().any { it.name.endsWith(".bin") }) throw IOException("Vault key file is missing")
        val k = (ks.getKey(alias, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256).build()
                )
                generateKey()
            }
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }
        check(c.iv.size == 12)
        val tmp = File(dir, "key.tmp")
        FileOutputStream(tmp).use { it.write(c.iv + c.doFinal(secret)); it.fd.sync() }
        if (!tmp.renameTo(file)) throw IOException("Can't save vault key")
        cached = secret
        return secret
    }

    private fun seal(target: File, bytes: ByteArray) {
        FileOutputStream(target).use {
            VaultCrypto.encrypt(master(), ByteArrayInputStream(bytes), it)
            it.fd.sync()
        }
    }

    private fun unseal(source: File): ByteArray {
        val out = ByteArrayOutputStream()
        source.inputStream().buffered().use { VaultCrypto.decrypt(master(), it, out) }
        return out.toByteArray()
    }

    suspend fun list(): List<VaultEntry> = withContext(Dispatchers.IO) {
        dir.listFiles().orEmpty().filter { it.name.endsWith(".meta") }
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f ->
                runCatching {
                    val o = JSONObject(String(unseal(f)))
                    VaultEntry(f.name.removeSuffix(".meta"), o.getString("name"), o.getString("mime"), o.getBoolean("video"), o.getLong("size"))
                }.getOrNull()
            }
    }

    /**
     * Encrypts a copy of [item], then decrypts it again and compares SHA-256 with the source.
     * Only a verified copy is kept. The caller deletes the original afterwards.
     */
    suspend fun add(item: MediaItem): String? = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val bin = File(dir, "$id.bin")
        try {
            val written = FileOutputStream(bin).use { out ->
                val buffered = out.buffered()
                val h = MediaOps.openOriginal(ctx, item.uri).use { VaultCrypto.encrypt(master(), it, buffered) }
                buffered.flush()
                out.fd.sync()
                h
            }
            val sink = object : OutputStream() {
                override fun write(b: Int) {}
                override fun write(b: ByteArray, off: Int, len: Int) {}
            }
            val readBack = bin.inputStream().buffered().use { VaultCrypto.decrypt(master(), it, sink) }
            if (!written.contentEquals(readBack)) throw IOException("Verification failed")
            thumbnail(item)?.let { b ->
                val out = ByteArrayOutputStream()
                b.compress(Bitmap.CompressFormat.JPEG, 80, out)
                seal(File(dir, "$id.thumb"), out.toByteArray())
            }
            val meta = JSONObject().put("name", item.name).put("mime", item.mime)
                .put("video", item.isVideo).put("size", item.size)
            seal(File(dir, "$id.meta"), meta.toString().toByteArray())
            id
        } catch (e: Throwable) {
            remove(id)
            null
        }
    }

    private fun thumbnail(item: MediaItem): Bitmap? = runCatching {
        if (item.isVideo) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, item.uri)
                r.frameAtTime?.let { Bitmap.createScaledBitmap(it, 360, (360f * it.height / it.width).toInt().coerceAtLeast(1), true) }
            } finally {
                r.release()
            }
        } else loadBitmap(ctx, item.uri, 512)
    }.getOrNull()

    fun remove(id: String) {
        // meta first: an entry without meta is invisible, so a partial delete never shows a broken tile
        listOf("meta", "thumb", "bin").forEach { File(dir, "$id.$it").delete() }
    }

    suspend fun thumb(id: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val b = unseal(File(dir, "$id.thumb"))
            BitmapFactory.decodeByteArray(b, 0, b.size)
        }.getOrNull()
    }

    suspend fun photo(id: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bytes = unseal(File(dir, "$id.bin"))
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 3072) sample *= 2
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@withContext null
            val deg = runCatching { ExifInterface(ByteArrayInputStream(bytes)).rotationDegrees }.getOrDefault(0)
            if (deg == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
        } catch (e: Throwable) {
            null
        }
    }

    /** Temporary decrypted file for video playback. Wiped by [wipePlayback]. */
    suspend fun playable(id: String): File? = withContext(Dispatchers.IO) {
        playDir.mkdirs()
        val f = File(playDir, id)
        try {
            f.outputStream().buffered().use { out ->
                File(dir, "$id.bin").inputStream().buffered().use { VaultCrypto.decrypt(master(), it, out) }
            }
            f
        } catch (e: Throwable) {
            f.delete()
            null
        }
    }

    fun wipePlayback() {
        playDir.listFiles()?.forEach { it.delete() }
    }

    /** Adds [e] to an open backup, decrypted on the fly. No plaintext touches the disk. */
    fun exportTo(writer: Backup.Writer, e: VaultEntry) {
        val bin = File(dir, "${e.id}.bin")
        var size = 0L
        val counter = object : OutputStream() {
            override fun write(b: Int) { size++ }
            override fun write(b: ByteArray, off: Int, len: Int) { size += len }
        }
        bin.inputStream().buffered().use { VaultCrypto.decrypt(master(), it, counter) }
        writer.add(Backup.Entry(e.name, e.mime, e.isVideo, size)) { out ->
            bin.inputStream().buffered().use { VaultCrypto.decrypt(master(), it, out) }
        }
    }

    /** Encrypts one file coming out of a backup into this vault and returns its id. */
    suspend fun importFrom(e: Backup.Entry, input: InputStream): String {
        val id = UUID.randomUUID().toString()
        try {
            FileOutputStream(File(dir, "$id.bin")).use { out ->
                val buffered = out.buffered()
                VaultCrypto.encrypt(master(), input, buffered)
                buffered.flush()
                out.fd.sync()
            }
            if (!e.isVideo) photo(id)?.let { full ->
                val w = 360
                val small = Bitmap.createScaledBitmap(full, w, (w.toFloat() * full.height / full.width).toInt().coerceAtLeast(1), true)
                val out = ByteArrayOutputStream()
                small.compress(Bitmap.CompressFormat.JPEG, 80, out)
                seal(File(dir, "$id.thumb"), out.toByteArray())
            }
            val meta = JSONObject().put("name", e.name).put("mime", e.mime).put("video", e.isVideo).put("size", e.size)
            seal(File(dir, "$id.meta"), meta.toString().toByteArray())
            return id
        } catch (t: Throwable) {
            remove(id)
            throw t
        }
    }

    suspend fun restore(e: VaultEntry): Boolean = withContext(Dispatchers.IO) {
        val uri = MediaOps.insert(ctx, e.name, e.mime, e.isVideo) { out ->
            File(dir, "${e.id}.bin").inputStream().buffered().use { VaultCrypto.decrypt(master(), it, out) }
        }
        if (uri != null) remove(e.id)
        uri != null
    }
}
