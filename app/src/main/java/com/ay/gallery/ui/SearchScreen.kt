package com.ay.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Kind(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    FAVS("Favorites"),
    SCREENSHOTS("Screenshots"),
    LARGE("Large files"),
    RECENT("Last 30 days"),
    PANORAMAS("Panoramas"),
}

private val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
private const val LARGE_FILE_BYTES = 25L * 1024L * 1024L
private const val RECENT_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L

/** Searches file name, album, and month/year ("march 2025"). Every word must match. */
private fun matches(item: MediaItem, tokens: List<String>, textHits: Set<String>): Boolean {
    if (tokens.isEmpty() || item.key in textHits) return true
    val hay = (item.name + " " + item.bucketName + " " + monthFmt.format(Date(item.dateTaken))).lowercase(Locale.ROOT)
    return tokens.all { hay.contains(it) }
}

private fun matchesKind(item: MediaItem, kind: Kind, favorite: Boolean, now: Long): Boolean =
    when (kind) {
        Kind.ALL -> true
        Kind.PHOTOS -> !item.isVideo
        Kind.VIDEOS -> item.isVideo
        Kind.FAVS -> favorite
        Kind.SCREENSHOTS -> !item.isVideo && isScreenshot(item.bucketName, item.name)
        Kind.LARGE -> item.size >= LARGE_FILE_BYTES
        Kind.RECENT -> item.dateTaken >= now - RECENT_WINDOW_MS && item.dateTaken <= now + 5L * 60L * 1000L
        Kind.PANORAMAS -> !item.isVideo && item.width > 0 && item.height > 0 &&
            (item.width.toFloat() / item.height.toFloat() >= 2f ||
                item.height.toFloat() / item.width.toFloat() >= 2f)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: GalleryViewModel, padding: PaddingValues) {
    val items by vm.items.collectAsState()
    val settings by vm.settings.collectAsState()
    var kind by remember { mutableStateOf(Kind.ALL) }
    val tokens = vm.query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
    var textHits by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(vm.query, vm.ocrVersion) {
        delay(250)
        textHits = vm.ocrSearch(tokens)
    }
    val now = System.currentTimeMillis()
    val results = remember(items, vm.query, kind, settings, textHits, now / 60_000L) {
        items.filter { item ->
            matches(item, tokens, textHits) &&
                matchesKind(item, kind, settings.isFavorite(item), now)
        }
    }
    val selecting = vm.selected.isNotEmpty()

    Scaffold(
        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                val searchShape = RoundedCornerShape(18.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(searchShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, searchShape)
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(24.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    BasicTextField(
                        value = vm.query,
                        onValueChange = { vm.query = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (vm.query.isEmpty()) {
                                    Text(
                                        text = "Search photos, albums or text",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                    if (vm.query.isNotEmpty()) {
                        IconButton(onClick = { vm.query = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Kind.entries.forEach { filter ->
                        FilterChip(
                            selected = kind == filter,
                            onClick = { kind = filter },
                            label = { Text(filter.label) },
                        )
                    }
                }
            }
        },
    ) { inner ->
        if (results.isEmpty()) EmptyState(
            if (vm.query.isBlank() && kind == Kind.ALL) "No photos or videos found" else "No matches",
            Modifier.padding(inner),
        )
        else MediaGrid(
            items = results,
            columns = settings.columns,
            isFavorite = settings::isFavorite,
            onColumns = { vm.setColumns(it) },
            selected = vm.selected,
            grouped = false,
            contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = 8.dp),
            onClick = { i, it -> if (selecting) vm.toggleSelect(it.id) else vm.openViewer(results, i) },
            onSelect = { vm.selected = it },
        )
    }
}
