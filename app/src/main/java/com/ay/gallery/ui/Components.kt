package com.ay.gallery.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import com.ay.gallery.core.DragSelect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ay.gallery.data.MediaItem
import com.ay.gallery.data.formatDuration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface GridEntry {
    data class Header(val key: String, val label: String) : GridEntry
    data class Cell(val item: MediaItem, val index: Int) : GridEntry
}

fun dayLabel(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun same(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        same(c, today) -> "Today"
        same(c, yesterday) -> "Yesterday"
        c.get(Calendar.YEAR) == today.get(Calendar.YEAR) ->
            SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(millis))
    }
}

fun buildEntries(items: List<MediaItem>, grouped: Boolean): List<GridEntry> {
    if (!grouped) return items.mapIndexed { i, m -> GridEntry.Cell(m, i) }
    val out = ArrayList<GridEntry>(items.size + 32)
    var last = ""
    items.forEachIndexed { i, m ->
        val label = dayLabel(m.dateTaken)
        if (label != last) {
            out += GridEntry.Header("h$i", label)
            last = label
        }
        out += GridEntry.Cell(m, i)
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGrid(
    items: List<MediaItem>,
    columns: Int,
    isFavorite: (MediaItem) -> Boolean,
    selected: Set<Long>,
    grouped: Boolean,
    contentPadding: PaddingValues,
    onClick: (index: Int, item: MediaItem) -> Unit,
    onSelect: (Set<Long>) -> Unit,
    state: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null,
    onColumns: (Int) -> Unit = {},
) {
    // Tablets and unfolded foldables get proportionally more columns.
    val widthFactor = (LocalConfiguration.current.screenWidthDp / 400).coerceAtLeast(1)
    val currentColumns by rememberUpdatedState(columns)
    val entries = remember(items, grouped) { buildEntries(items, grouped) }
    val selecting = selected.isNotEmpty()

    val latestItems by rememberUpdatedState(items)
    val latestEntries by rememberUpdatedState(entries)
    val latestSelected by rememberUpdatedState(selected)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val headerSlots by rememberUpdatedState(if (header != null) 1 else 0)
    val haptics = LocalHapticFeedback.current
    var anchor by remember { mutableIntStateOf(-1) }
    var base by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var gridHeight by remember { mutableIntStateOf(0) }

    fun itemAt(p: Offset): Int? {
        val info = state.layoutInfo
        val x = p.x.toInt()
        val y = p.y.toInt() + info.viewportStartOffset
        val hit = info.visibleItemsInfo.firstOrNull {
            x >= it.offset.x && x < it.offset.x + it.size.width && y >= it.offset.y && y < it.offset.y + it.size.height
        } ?: return null
        return (latestEntries.getOrNull(hit.index - headerSlots) as? GridEntry.Cell)?.index
    }
    fun extend() {
        val at = itemAt(finger) ?: return
        val next = DragSelect.apply(latestItems.map { it.id }, base, anchor, at)
        if (next != latestSelected) latestOnSelect(next)
    }

    // Holding the finger near the top or bottom edge scrolls and keeps selecting.
    LaunchedEffect(anchor >= 0) {
        while (anchor >= 0) {
            val edge = gridHeight * 0.14f
            val speed = when {
                edge <= 0f -> 0f
                finger.y < edge -> -28f * ((edge - finger.y) / edge).coerceIn(0f, 1f)
                finger.y > gridHeight - edge -> 28f * ((finger.y - (gridHeight - edge)) / edge).coerceIn(0f, 1f)
                else -> 0f
            }
            if (speed != 0f) {
                state.scrollBy(speed)
                extend()
            }
            withFrameNanos { }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns * widthFactor),
        state = state,
        modifier = Modifier.fillMaxSize().onSizeChanged { gridHeight = it.height }.pointerInput(Unit) {
            // Long-press, then drag, to select a range. Watches the Initial pass so it wins over scrolling.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val aborted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val c = e.changes.firstOrNull { it.id == down.id }
                        if (e.changes.size > 1 || c == null || !c.pressed ||
                            (c.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) break
                    }
                    true
                }
                if (aborted != null) return@awaitEachGesture
                val start = itemAt(down.position) ?: return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                base = latestSelected
                finger = down.position
                anchor = start
                extend()
                try {
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        e.changes.firstOrNull { it.id == down.id }?.let {
                            finger = it.position
                            extend()
                        }
                        e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.id == down.id && it.pressed })
                } finally {
                    anchor = -1
                }
            }
        }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var zoom = 1f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2) {
                        zoom *= event.calculateZoom()
                        if (zoom > 1.3f && currentColumns > 2) { onColumns(currentColumns - 1); zoom = 1f }
                        else if (zoom < 0.77f && currentColumns < 6) { onColumns(currentColumns + 1); zoom = 1f }
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        },
        contentPadding = contentPadding,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
    ) {
        if (header != null) {
            item(key = "header-slot", span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        items(
            entries,
            key = { e -> when (e) { is GridEntry.Header -> e.key; is GridEntry.Cell -> e.item.id } },
            span = { e -> if (e is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
        ) { e ->
            when (e) {
                is GridEntry.Header -> Text(
                    e.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 6.dp),
                )
                is GridEntry.Cell -> Thumb(
                    item = e.item,
                    favorite = isFavorite(e.item),
                    selected = e.item.id in selected,
                    selecting = selecting,
                    modifier = Modifier.clickable { onClick(e.index, e.item) },
                )
            }
        }
    }
}

@Composable
fun Thumb(
    item: MediaItem,
    favorite: Boolean,
    selected: Boolean,
    selecting: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(if (selected) 14.dp else 2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .padding(if (selected) 10.dp else 0.dp)
                .clip(RoundedCornerShape(if (selected) 8.dp else 0.dp)),
        )
        if (item.isVideo) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Text(formatDuration(item.durationMs), color = Color.White, fontSize = 10.sp)
                }
            }
        }
        if (favorite && !selecting) {
            Icon(
                Icons.Filled.Favorite, null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(5.dp).size(14.dp),
            )
        }
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                null,
                tint = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .then(if (selected) Modifier.background(Color.White, CircleShape) else Modifier),
            )
        }
    }
}

fun shareItems(ctx: Context, items: List<MediaItem>) {
    if (items.isEmpty()) return
    val uris = ArrayList(items.map { it.uri })
    val allVideo = items.all { it.isVideo }
    val allImage = items.none { it.isVideo }
    val type = when { allVideo -> "video/*"; allImage -> "image/*"; else -> "*/*" }
    val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_STREAM, uris[0])
    } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    intent.type = type
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(intent, "Share"))
}
