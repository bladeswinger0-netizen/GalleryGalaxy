package com.ay.gallery.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class MediaRepository(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun load(trashed: Boolean = false): List<MediaItem> = withContext(Dispatchers.IO) {
        if (trashed && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val images = runCatching {
            query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false, trashed = trashed)
        }.getOrDefault(emptyList())
        val videos = runCatching {
            query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true, trashed = trashed)
        }.getOrDefault(emptyList())
        images + videos
    }

    private fun query(base: Uri, isVideo: Boolean, trashed: Boolean): List<MediaItem> {
        val projection = buildList {
            add("_id"); add("_display_name"); add("mime_type"); add("date_added")
            add("date_modified"); add("_size"); add("width"); add("height")
            add("bucket_id"); add("bucket_display_name"); add("datetaken")
            if (isVideo) add("duration")
        }.toTypedArray()

        val cursor = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val args = Bundle().apply {
                putInt(
                    MediaStore.QUERY_ARG_MATCH_TRASHED,
                    if (trashed) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE,
                )
            }
            resolver.query(base, projection, args, null)
        } else {
            resolver.query(base, projection, null, null, "date_added DESC")
        }) ?: return emptyList()

        val out = ArrayList<MediaItem>(cursor.count)
        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow("_id")
            val iName = c.getColumnIndexOrThrow("_display_name")
            val iMime = c.getColumnIndexOrThrow("mime_type")
            val iAdded = c.getColumnIndexOrThrow("date_added")
            val iSize = c.getColumnIndexOrThrow("_size")
            val iW = c.getColumnIndexOrThrow("width")
            val iH = c.getColumnIndexOrThrow("height")
            val iBid = c.getColumnIndexOrThrow("bucket_id")
            val iBname = c.getColumnIndexOrThrow("bucket_display_name")
            val iTaken = c.getColumnIndexOrThrow("datetaken")
            val iDur = if (isVideo) c.getColumnIndexOrThrow("duration") else -1
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val taken = c.getLong(iTaken).takeIf { it > 0 } ?: (c.getLong(iAdded) * 1000L)
                out += MediaItem(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    name = c.getString(iName) ?: "Unnamed",
                    mime = c.getString(iMime) ?: if (isVideo) "video/*" else "image/*",
                    dateTaken = taken,
                    size = c.getLong(iSize),
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                    durationMs = if (iDur >= 0) c.getLong(iDur) else 0L,
                    bucketId = c.getLong(iBid),
                    bucketName = c.getString(iBname) ?: "Other",
                    isVideo = isVideo,
                )
            }
        }
        return out
    }

    /** Android 11+: system confirmation dialog, moves to / restores from system trash. */
    fun trashRequest(uris: List<Uri>, trash: Boolean): IntentSender? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            MediaStore.createTrashRequest(resolver, uris, trash).intentSender else null

    /** Android 11+: system confirmation dialog, permanent delete. */
    fun deleteRequest(uris: List<Uri>): IntentSender? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            MediaStore.createDeleteRequest(resolver, uris).intentSender else null

    /** Android 8-10 fallback: direct delete (no system trash exists there). */
    suspend fun deleteLegacy(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var n = 0
        for (u in uris) n += runCatching { resolver.delete(u, null, null) }.getOrDefault(0)
        n
    }

    /** Real EXIF / file details. Missing fields are simply omitted. */
    suspend fun details(item: MediaItem): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val rows = mutableListOf<Pair<String, String>>()
        rows += "Name" to item.name
        rows += "Album" to item.bucketName
        rows += "Date" to DateFormat.getDateTimeInstance().format(Date(item.dateTaken))
        rows += "Type" to item.mime
        if (item.width > 0) rows += "Resolution" to "${item.width} × ${item.height}  (${"%.1f".format(item.width * item.height / 1_000_000f)} MP)"
        rows += "Size" to formatSize(item.size)
        if (item.isVideo && item.durationMs > 0) rows += "Duration" to formatDuration(item.durationMs)
        if (!item.isVideo) runCatching {
            var src = item.uri
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) src = MediaStore.setRequireOriginal(src)
            resolver.openInputStream(src)?.use { stream ->
                val e = ExifInterface(stream)
                val make = e.getAttribute(ExifInterface.TAG_MAKE)
                val model = e.getAttribute(ExifInterface.TAG_MODEL)
                if (!make.isNullOrBlank() || !model.isNullOrBlank())
                    rows += "Camera" to listOfNotNull(make, model).joinToString(" ")
                e.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { rows += "Aperture" to "f/$it" }
                e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let {
                    rows += "Shutter" to if (it < 1) "1/${(1 / it).toInt()} s" else "$it s"
                }
                e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { rows += "ISO" to it }
                e.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { f ->
                    val parts = f.split("/")
                    val mm = if (parts.size == 2) parts[0].toDoubleOrNull()?.div(parts[1].toDoubleOrNull() ?: 1.0) else f.toDoubleOrNull()
                    if (mm != null) rows += "Focal length" to "${"%.1f".format(mm)} mm"
                }
                e.latLong?.let { rows += "Location" to "%.5f, %.5f".format(it[0], it[1]) }
            }
        }
        rows
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
