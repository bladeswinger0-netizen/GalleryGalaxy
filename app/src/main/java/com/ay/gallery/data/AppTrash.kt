package com.ay.gallery.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** 30-day trash for Android 8-10, which have no system trash. */
class AppTrash(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "trash").apply { mkdirs() }

    suspend fun stage(item: MediaItem): String? = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        try {
            val f = File(dir, "$id.bin")
            val copied = FileOutputStream(f).use { out ->
                val n = MediaOps.openOriginal(ctx, item.uri).use { it.copyTo(out) }
                out.fd.sync()
                n
            }
            check(item.size <= 0 || copied >= item.size) { "Short copy" }
            val meta = JSONObject().put("name", item.name).put("mime", item.mime).put("video", item.isVideo)
                .put("taken", item.dateTaken).put("w", item.width).put("h", item.height)
                .put("duration", item.durationMs).put("at", System.currentTimeMillis())
            File(dir, "$id.json").writeText(meta.toString())
            id
        } catch (e: Exception) {
            discard(id)
            null
        }
    }

    fun discard(id: String) {
        File(dir, "$id.json").delete()
        File(dir, "$id.bin").delete()
    }

    suspend fun list(): List<MediaItem> = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
        dir.listFiles().orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { j ->
            val id = j.name.removeSuffix(".json")
            runCatching {
                val o = JSONObject(j.readText())
                if (o.getLong("at") < limit) {
                    discard(id)
                    return@runCatching null
                }
                val f = File(dir, "$id.bin")
                MediaItem(
                    id = UUID.fromString(id).mostSignificantBits, uri = Uri.fromFile(f),
                    name = o.getString("name"), mime = o.getString("mime"), dateTaken = o.getLong("taken"),
                    size = f.length(), width = o.getInt("w"), height = o.getInt("h"),
                    durationMs = o.getLong("duration"), bucketId = 0, bucketName = "Trash",
                    isVideo = o.getBoolean("video"),
                )
            }.getOrNull()
        }
    }

    private fun idOf(item: MediaItem) = File(item.uri.path!!).name.removeSuffix(".bin")

    suspend fun restore(item: MediaItem): Boolean = withContext(Dispatchers.IO) {
        val f = File(item.uri.path!!)
        val uri = MediaOps.insert(ctx, item.name, item.mime, item.isVideo) { out -> f.inputStream().use { it.copyTo(out) } }
        if (uri != null) discard(idOf(item))
        uri != null
    }

    fun delete(item: MediaItem) = discard(idOf(item))
}
