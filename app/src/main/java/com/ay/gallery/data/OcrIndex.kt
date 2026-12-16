package com.ay.gallery.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ay.gallery.ui.loadBitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale

/** On-device text recognition (English + Hindi) with a local SQLite index. */
class OcrIndex(private val ctx: Context) : SQLiteOpenHelper(ctx, "ocr.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE ocr (k TEXT PRIMARY KEY, t TEXT NOT NULL)")
    }

    override fun onConfigure(db: SQLiteDatabase) {
        // Deleted text is overwritten on disk, not just unlinked.
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private fun keys(): Set<String> {
        val out = HashSet<String>()
        readableDatabase.rawQuery("SELECT k FROM ocr", null).use { while (it.moveToNext()) out += it.getString(0) }
        return out
    }

    suspend fun search(tokens: List<String>): Set<String> = withContext(Dispatchers.IO) {
        if (tokens.isEmpty()) return@withContext emptySet()
        val where = tokens.joinToString(" AND ") { "instr(t, ?) > 0" }
        val out = HashSet<String>()
        readableDatabase.rawQuery("SELECT k FROM ocr WHERE $where", tokens.toTypedArray()).use {
            while (it.moveToNext()) out += it.getString(0)
        }
        out
    }

    suspend fun all(): Map<String, String> = withContext(Dispatchers.IO) {
        val out = HashMap<String, String>()
        readableDatabase.rawQuery("SELECT k, t FROM ocr", null).use { while (it.moveToNext()) out[it.getString(0)] = it.getString(1) }
        out
    }

    suspend fun remove(items: Collection<MediaItem>) = withContext(Dispatchers.IO) {
        items.forEach { writableDatabase.delete("ocr", "k = ?", arrayOf(it.key)) }
    }

    /** Scans photos not indexed yet. Resumable: finished photos are skipped next time. */
    suspend fun index(items: List<MediaItem>, onProgress: (done: Int, total: Int) -> Unit) = withContext(Dispatchers.IO) {
        val known = keys()
        val todo = items.filter { !it.isVideo && it.key !in known }
        val client = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        try {
            todo.forEachIndexed { i, item ->
                ensureActive()
                onProgress(i, todo.size)
                try {
                    val bmp = loadBitmap(ctx, item.uri, 2048) ?: return@forEachIndexed
                    val text = Tasks.await(client.process(InputImage.fromBitmap(bmp, 0))).text
                    bmp.recycle()
                    val row = ContentValues().apply {
                        put("k", item.key)
                        put("t", text.lowercase(Locale.ROOT))
                    }
                    writableDatabase.insertWithOnConflict("ocr", null, row, SQLiteDatabase.CONFLICT_REPLACE)
                } catch (_: OutOfMemoryError) {
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            onProgress(todo.size, todo.size)
        } finally {
            client.close()
        }
    }
}
