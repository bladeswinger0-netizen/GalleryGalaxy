package com.ay.gallery.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.ay.gallery.core.SizeFit
import com.ay.gallery.core.Scrubber
import java.util.UUID
import com.ay.gallery.ui.loadBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

object MediaOps {
    /** Opens the unredacted original (with GPS) when Android allows it. */
    fun openOriginal(ctx: Context, uri: Uri): InputStream {
        var src = uri
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.authority == MediaStore.AUTHORITY &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) src = MediaStore.setRequireOriginal(uri)
        return ctx.contentResolver.openInputStream(src) ?: throw IOException("Can't open $uri")
    }

    /** Creates a new item in the system gallery. Cleans up after itself if [write] fails. */
    fun insert(ctx: Context, name: String, mime: String, isVideo: Boolean, write: (OutputStream) -> Unit): Uri? {
        val r = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (isVideo) "Movies/GalleryX" else "Pictures/GalleryX")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = runCatching { r.insert(base, values) }.getOrNull() ?: return null
        return try {
            (r.openOutputStream(uri) ?: throw IOException("No output stream")).use(write)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            uri
        } catch (e: Exception) {
            runCatching { r.delete(uri, null, null) }
            null
        }
    }

    private fun jpeg(b: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    /** JPEG has no alpha: paint transparent areas white instead of black. */
    private fun flatten(b: Bitmap): Bitmap {
        if (!b.hasAlpha()) return b
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) }
        return out
    }

    suspend fun shrink(ctx: Context, item: MediaItem, maxKb: Int): String = withContext(Dispatchers.IO) {
        try {
            val src = flatten(loadBitmap(ctx, item.uri, 4096) ?: return@withContext "Couldn't read this image")
            var scaled = src
            var scaledAt = 1f
            val res = SizeFit.fit(maxKb * 1024) { scale, q ->
                if (scale != scaledAt) {
                    scaled = Bitmap.createScaledBitmap(
                        src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true,
                    )
                    scaledAt = scale
                }
                jpeg(scaled, q)
            } ?: return@withContext "Can't get this image under $maxKb KB"
            val name = item.name.substringBeforeLast('.') + "_${maxKb}KB.jpg"
            insert(ctx, name, "image/jpeg", false) { it.write(res.bytes) } ?: return@withContext "Couldn't save the copy"
            "Saved ${res.bytes.size / 1024} KB copy to Pictures/GalleryX"
        } catch (e: OutOfMemoryError) {
            "Not enough memory for this image"
        } catch (e: Exception) {
            "Couldn't compress: ${e.message}"
        }
    }

    suspend fun makePdf(ctx: Context, items: List<MediaItem>, dest: Uri): String = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        try {
            var pages = 0
            for (item in items.filter { !it.isVideo }) {
                val bmp = loadBitmap(ctx, item.uri, 2000) ?: continue
                val landscape = bmp.width > bmp.height
                val w = if (landscape) 842 else 595
                val h = if (landscape) 595 else 842
                val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, ++pages).create())
                val s = minOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
                val dw = (bmp.width * s).toInt()
                val dh = (bmp.height * s).toInt()
                page.canvas.drawBitmap(
                    bmp, null, Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2),
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
                doc.finishPage(page)
            }
            if (pages == 0) return@withContext "No readable photos in the selection"
            (ctx.contentResolver.openOutputStream(dest, "w") ?: throw IOException("No output stream")).use { doc.writeTo(it) }
            "PDF saved ($pages page${if (pages == 1) "" else "s"})"
        } catch (e: OutOfMemoryError) {
            "Not enough memory. Try fewer photos at once."
        } catch (e: Exception) {
            "Couldn't create the PDF: ${e.message}"
        } finally {
            doc.close()
        }
    }

    /**
     * Writes a metadata-free copy of [item] into [dir] under a random name.
     * Returns the file and its MIME type. Throws if the item can't be cleaned: there is no fallback to the original.
     */
    private fun cleanFile(ctx: Context, item: MediaItem, dir: File): Pair<File, String> {
        dir.mkdirs()
        val id = UUID.randomUUID().toString()
        if (item.isVideo) {
            val (ext, mime) = when (item.mime) {
                "video/quicktime" -> "mov" to "video/quicktime"
                "video/3gpp" -> "3gp" to "video/3gpp"
                else -> "mp4" to "video/mp4"
            }
            val f = File(dir, "$id.$ext")
            try {
                openOriginal(ctx, item.uri).use { input -> f.outputStream().use { input.copyTo(it) } }
                Scrubber.mp4(f)
            } catch (e: Throwable) {
                f.delete()
                throw e
            }
            return f to mime
        }
        val (bytes, ext, mime) = when (item.mime) {
            "image/jpeg" -> Triple(Scrubber.jpeg(readAll(ctx, item.uri)), "jpg", "image/jpeg")
            "image/png" -> Triple(Scrubber.png(readAll(ctx, item.uri)), "png", "image/png")
            else -> {
                // HEIC, WebP, GIF, ...: decode to pixels and write a brand-new JPEG.
                val bmp = loadBitmap(ctx, item.uri, 4096) ?: throw IOException("Unreadable image")
                Triple(Scrubber.jpeg(jpeg(flatten(bmp), 94)), "jpg", "image/jpeg")
            }
        }
        return File(dir, "$id.$ext").apply { writeBytes(bytes) } to mime
    }

    private fun readAll(ctx: Context, uri: Uri): ByteArray = openOriginal(ctx, uri).use { it.readBytes() }

    /** All-or-nothing: if any item can't be cleaned, nothing is shared. */
    suspend fun cleanShareIntent(ctx: Context, items: List<MediaItem>): Intent = withContext(Dispatchers.IO) {
        val root = File(ctx.cacheDir, "share")
        root.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.deleteRecursively() }
        val dir = File(root, UUID.randomUUID().toString())
        val uris = ArrayList<Uri>()
        val mimes = HashSet<String>()
        for (item in items) {
            try {
                val (f, mime) = cleanFile(ctx, item, dir)
                uris += FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                mimes += mime
            } catch (e: Throwable) {
                dir.deleteRecursively()
                throw IOException("Not shared: couldn't guarantee ${item.name} is clean")
            }
        }
        if (uris.isEmpty()) throw IOException("Nothing to share")
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        send.type = when {
            mimes.size == 1 -> mimes.first()
            mimes.all { it.startsWith("image/") } -> "image/*"
            mimes.all { it.startsWith("video/") } -> "video/*"
            else -> "*/*"
        }
        send.clipData = android.content.ClipData.newRawUri(null, uris[0]).apply {
            uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
        }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(send, "Share safely")
    }

    suspend fun saveCleanCopies(ctx: Context, items: List<MediaItem>): String = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "clean")
        var ok = 0
        for (item in items) {
            try {
                val (f, mime) = cleanFile(ctx, item, dir)
                val uri = insert(ctx, "AY_clean_" + f.name, mime, item.isVideo) { out -> f.inputStream().use { it.copyTo(out) } }
                f.delete()
                if (uri != null) ok++
            } catch (_: Throwable) {
            }
        }
        val failed = items.size - ok
        "Saved $ok clean cop${if (ok == 1) "y" else "ies"}" + if (failed > 0) ". $failed couldn't be cleaned and were skipped" else ""
    }
}
