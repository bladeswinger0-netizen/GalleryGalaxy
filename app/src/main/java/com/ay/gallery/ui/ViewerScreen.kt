package com.ay.gallery.ui

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.Route
import com.ay.gallery.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(vm: GalleryViewModel, route: Route.Viewer) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsState()
    val items = route.items
    val pager = rememberPagerState(initialPage = route.index.coerceIn(0, items.lastIndex)) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var slideshow by remember { mutableStateOf(route.slideshow) }
    var showInfo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val current = items[pager.currentPage]
    val isFav = settings.isFavorite(current)
    val canEdit = !current.isVideo && !route.inTrash && current.id > 0

    LaunchedEffect(slideshow) {
        while (slideshow) {
            delay(3500)
            if (items[pager.currentPage].isVideo) { slideshow = false; break }
            pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
            key = { items[it].id },
        ) { page ->
            val item = items[page]
            if (item.isVideo) VideoPage(item, active = pager.currentPage == page, onTap = { chrome = !chrome })
            else ZoomableImage(item, onTap = { chrome = !chrome }, onZoomChange = { zoomed = it })
        }

        AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ vm.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(DateFormat.getDateInstance(DateFormat.LONG).format(Date(current.dateTaken)),
                        color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("${pager.currentPage + 1} / ${items.size}", color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall)
                }
                if (items.size > 1) IconButton({ slideshow = !slideshow }) {
                    Icon(if (slideshow) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Slideshow", tint = Color.White)
                }
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Color.White) }
                DropdownMenu(menu, { menu = false }) {
                    if (!route.inTrash && current.id > 0) {
                        fun act(block: () -> Unit): () -> Unit = { menu = false; block() }
                        DropdownMenuItem({ Text("Add to album") }, act { vm.albumPickFor = listOf(current) })
                        DropdownMenuItem({ Text("Save clean copy") }, act { vm.cleanCopies(listOf(current)) })
                        if (current.isVideo) DropdownMenuItem({ Text("Trim video") }, act { vm.push(Route.Trim(current)) })
                        else {
                            DropdownMenuItem({ Text("Compress to size") }, act { vm.shrinkFor = current })
                            DropdownMenuItem({ Text("Make PDF") }, act { vm.pdfFor = listOf(current) })
                        }
                    }
                    if (!current.isVideo) DropdownMenuItem(
                        text = { Text("Set as wallpaper") },
                        onClick = {
                            menu = false
                            scope.launch {
                                val ok = setWallpaper(ctx, current)
                                vm.message = if (ok) "Wallpaper updated" else "Couldn't set wallpaper"
                            }
                        },
                    )
                }
            }
        }

        AnimatedVisibility(chrome, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                    .navigationBarsPadding().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (route.inTrash) {
                    IconButton({ vm.restore(listOf(current)) }) { Icon(Icons.Filled.Restore, "Restore", tint = Color.White) }
                    IconButton({ confirmDelete = true }) { Icon(Icons.Filled.DeleteForever, "Delete forever", tint = Color.White) }
                } else {
                    IconButton({ vm.share(listOf(current), ctx) }) { Icon(Icons.Filled.Share, "Share", tint = Color.White) }
                    if (current.id > 0) IconButton({ vm.toggleFavorite(listOf(current)) }) {
                        Icon(if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite",
                            tint = if (isFav) Color(0xFFFF5C7A) else Color.White)
                    }
                    if (canEdit) IconButton({ vm.push(Route.Editor(current)) }) { Icon(Icons.Filled.Edit, "Edit", tint = Color.White) }
                    IconButton({ showInfo = true }) { Icon(Icons.Filled.Info, "Info", tint = Color.White) }
                    if (current.id > 0) IconButton({ confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete", tint = Color.White) }
                }
            }
        }
    }

    if (showInfo) {
        val rows by produceState<List<Pair<String, String>>>(emptyList(), current.id) { value = vm.details(current) }
        ModalBottomSheet(onDismissRequest = { showInfo = false }) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
                Text("Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text(k, Modifier.weight(0.35f), color = MaterialTheme.colorScheme.outline)
                        Text(v, Modifier.weight(0.65f))
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        val permanent = route.inTrash
        ConfirmDialog(
            title = if (permanent) "Delete permanently?" else "Move to Recycle Bin?",
            text = if (permanent) "This can't be undone." else "It will stay in the Recycle Bin for 30 days.",
            confirmLabel = if (permanent) "Delete" else "Move to Recycle Bin",
            onConfirm = { if (route.inTrash) vm.deleteForever(listOf(current)) else vm.trash(listOf(current)) },
            onDismiss = { confirmDelete = false },
        )
    }
}

private suspend fun setWallpaper(ctx: Context, item: MediaItem): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        ctx.contentResolver.openInputStream(item.uri)?.use { WallpaperManager.getInstance(ctx).setStream(it) }
        true
    }.getOrDefault(false)
}

@Composable
private fun ZoomableImage(item: MediaItem, onTap: () -> Unit, onZoomChange: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = box.width * (s - 1f) / 2f
        val maxY = box.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        offset = Offset.Zero
                        onZoomChange(scale > 1f)
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            val newScale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            offset = if (newScale <= 1f) Offset.Zero else clamp(offset + event.calculatePan(), newScale)
                            scale = newScale
                            onZoomChange(scale > 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun VideoPage(item: MediaItem, active: Boolean, onTap: () -> Unit) {
    if (!active) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        return
    }
    LocalVideo(item.uri, Modifier.pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) })
}
