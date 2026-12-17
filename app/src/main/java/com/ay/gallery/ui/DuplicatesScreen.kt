package com.ay.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.core.Similar
import com.ay.gallery.data.MediaItem
import com.ay.gallery.data.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest

private data class DupGroup(val exact: Boolean, val items: List<MediaItem>)

private fun sha256(ctx: Context, item: MediaItem): String? = runCatching {
    val md = MessageDigest.getInstance("SHA-256")
    ctx.contentResolver.openInputStream(item.uri)!!.use { s ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = s.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    md.digest().joinToString("") { "%02x".format(it) }
}.getOrNull()

private fun grayGrid(ctx: Context, item: MediaItem): IntArray? = try {
    loadBitmap(ctx, item.uri, 128)?.let { b ->
        val s = Bitmap.createScaledBitmap(b, 9, 8, true)
        val px = IntArray(72)
        s.getPixels(px, 0, 9, 0, 0, 9, 8)
        IntArray(72) { i ->
            val c = px[i]
            (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
        }
    }
} catch (e: Exception) {
    null
}

private suspend fun findDuplicates(ctx: Context, all: List<MediaItem>, status: (String) -> Unit): List<DupGroup> =
    withContext(Dispatchers.IO) {
        val out = ArrayList<DupGroup>()
        val candidates = all.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }
        val total = candidates.sumOf { it.size }
        var done = 0
        val inExact = HashSet<Long>()
        for (sameSize in candidates) {
            val byHash = sameSize.mapNotNull { m ->
                ensureActive()
                status("Comparing files ${++done}/$total")
                sha256(ctx, m)?.let { it to m }
            }.groupBy({ it.first }, { it.second })
            byHash.values.filter { it.size > 1 }.forEach { g ->
                out += DupGroup(true, g.sortedBy { it.dateTaken })
                inExact += g.map { it.id }
            }
        }
        val photos = all.filter { !it.isVideo && it.id !in inExact }
        val kept = ArrayList<MediaItem>()
        val hashes = ArrayList<Long>()
        photos.forEachIndexed { i, m ->
            ensureActive()
            status("Looking for similar photos ${i + 1}/${photos.size}")
            val g = grayGrid(ctx, m)
            if (g != null && !Similar.isFlat(g)) {
                kept += m
                hashes += Similar.dHash(g)
            }
        }
        Similar.groups(hashes.toLongArray(), 5).forEach { idx ->
            out += DupGroup(false, idx.map { kept[it] }.sortedByDescending { it.width.toLong() * it.height * 1000 + it.size / 1024 })
        }
        out
    }

@Composable
fun DuplicatesScreen(vm: GalleryViewModel) {
    val ctx = LocalContext.current
    val items by vm.items.collectAsState()
    var status by remember { mutableStateOf("Starting…") }
    var groups by remember { mutableStateOf<List<DupGroup>?>(null) }
    var marked by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val found = findDuplicates(ctx, vm.items.value) { status = it }
        groups = found
        // Only byte-identical copies are pre-marked. Similar shots are the user's call.
        marked = found.filter { it.exact }.flatMap { g -> g.items.drop(1).map { it.id } }.toSet()
    }

    val alive = remember(items) { items.map { it.id }.toSet() }
    val shown = groups?.map { g -> g.copy(items = g.items.filter { it.id in alive }) }?.filter { it.items.size > 1 }
    val chosen = shown.orEmpty().flatMap { it.items }.filter { it.id in marked }

    Scaffold(
        topBar = { BackTopBar("Duplicates", onBack = { vm.pop() }) },
        bottomBar = {
            if (chosen.isNotEmpty()) Box(Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                Button({ confirm = true }) { Text("Move ${chosen.size} to Recycle Bin · frees ${formatSize(chosen.sumOf { it.size })}") }
            }
        },
    ) { inner ->
        when {
            shown == null -> Column(Modifier.fillMaxSize().padding(inner), Arrangement.Center, Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(status, Modifier.padding(top = 16.dp))
            }
            shown.isEmpty() -> EmptyState("No duplicates found", Modifier.padding(inner))
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = inner.calculateBottomPadding() + 16.dp),
            ) {
                items(shown) { g ->
                    Text(
                        if (g.exact) "Identical · ${g.items.size} copies" else "Look similar · ${g.items.size} photos",
                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
                    )
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(g.items, key = { it.id }) { m ->
                            fun flip() { marked = if (m.id in marked) marked - m.id else marked + m.id }
                            Column(Modifier.width(120.dp).clickable { flip() }) {
                                Thumb(m, favorite = false, selected = m.id in marked, selecting = true)
                                Text(formatSize(m.size), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirm) ConfirmDialog(
        title = "Move ${chosen.size} to Recycle Bin?",
        text = if (shown.orEmpty().any { g -> g.items.all { it.id in marked } })
            "Warning: in at least one group you marked every copy, so none would remain in your gallery."
        else "At least one copy in every group stays in your gallery.",
        confirmLabel = "Move to Recycle Bin",
        onConfirm = { vm.trash(chosen) },
        onDismiss = { confirm = false },
    )
}
