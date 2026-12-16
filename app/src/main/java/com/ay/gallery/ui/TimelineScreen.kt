package com.ay.gallery.ui

import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import kotlinx.coroutines.withTimeoutOrNull
import androidx.core.content.ContextCompat
import com.ay.gallery.hasMediaAccess
import com.ay.gallery.mediaPermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ay.gallery.CollectionKind
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.Route
import com.ay.gallery.data.MediaItem
import com.ay.gallery.data.SortOrder
import java.util.Calendar

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
            Text(text, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Items taken on today's month/day in earlier years, grouped by year. */
private fun onThisDay(items: List<MediaItem>): List<Pair<Int, List<MediaItem>>> {
    val now = Calendar.getInstance()
    val m = now.get(Calendar.MONTH); val d = now.get(Calendar.DAY_OF_MONTH); val y = now.get(Calendar.YEAR)
    return items.filter {
        val c = Calendar.getInstance().apply { timeInMillis = it.dateTaken }
        c.get(Calendar.MONTH) == m && c.get(Calendar.DAY_OF_MONTH) == d && c.get(Calendar.YEAR) < y
    }.groupBy { y - Calendar.getInstance().apply { timeInMillis = it.dateTaken }.get(Calendar.YEAR) }
        .toSortedMap().toList()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(vm: GalleryViewModel, padding: PaddingValues) {
    val items by vm.items.collectAsState()
    val settings by vm.settings.collectAsState()
    val loading by vm.loading.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val selecting = vm.selected.isNotEmpty()
    val memories = remember(items) { onThisDay(items) }
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val partial = Build.VERSION.SDK_INT >= 34 &&
        !granted(Manifest.permission.READ_MEDIA_IMAGES) && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    val more = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onAccessChanged(hasMediaAccess(ctx))
    }

    Scaffold(
        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            if (selecting) SelectionTopBar(vm, items, onDelete = { confirm = true })
            else TopAppBar(
                title = {
                    Text(
                        "GalleryX", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, letterSpacing = 0.8.sp,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onPress = {
                                val released = withTimeoutOrNull(2000) { tryAwaitRelease(); true }
                                if (released == null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    vm.push(Route.VaultRoute)
                                }
                            })
                        },
                    )
                },
                actions = {
                    IconButton({
                        vm.setColumns(if (settings.columns >= 5) 2 else settings.columns + 1)
                    }) { Icon(Icons.Filled.GridView, "Change grid size") }
                    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Recycle Bin") }, onClick = {
                            menu = false; vm.push(Route.Collection(CollectionKind.TRASH, "Recycle Bin"))
                        })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = {
                            menu = false; vm.push(Route.SettingsRoute)
                        })
                    }
                },
            )
        },
    ) { inner ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            items.isEmpty() -> EmptyState("No photos or videos found", Modifier.padding(inner))
            else -> MediaGrid(
                items = items,
                columns = settings.columns,
                isFavorite = settings::isFavorite,
                onColumns = { vm.setColumns(it) },
                selected = vm.selected,
                grouped = settings.sort == SortOrder.NEWEST || settings.sort == SortOrder.OLDEST,
                contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = 8.dp),
                onClick = { i, it -> if (selecting) vm.toggleSelect(it.id) else vm.openViewer(items, i) },
                onSelect = { vm.selected = it },
                header = if (memories.isNotEmpty() || partial) ({
                    Column {
                        if (partial) OutlinedButton(
                            { more.launch(mediaPermissions()) },
                            Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        ) { Text("Showing selected photos only. Tap to add more") }
                        if (memories.isNotEmpty()) MemoriesRow(memories) { list -> vm.openViewer(list, 0) }
                    }
                }) else null,
            )
        }
    }

    if (confirm) {
        val chosen = items.filter { it.id in vm.selected }
        val perm = false
        ConfirmDialog(
            title = if (perm) "Delete permanently?" else "Move to Recycle Bin?",
            text = if (perm) "${chosen.size} item(s) will be deleted. This can't be undone."
            else "${chosen.size} item(s) will stay in the Recycle Bin for 30 days.",
            confirmLabel = if (perm) "Delete" else "Move to Recycle Bin",
            onConfirm = { vm.trash(chosen) },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun MemoriesRow(groups: List<Pair<Int, List<MediaItem>>>, onOpen: (List<MediaItem>) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        Text(
            "On this day", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(groups, key = { it.first }) { (yearsAgo, list) ->
                Box(
                    Modifier
                        .width(140.dp).height(190.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpen(list) }
                ) {
                    AsyncImage(list.first().uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(70.dp).background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
                        )
                    )
                    Text(
                        if (yearsAgo == 1) "1 year ago" else "$yearsAgo years ago",
                        color = Color.White, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                    )
                }
            }
        }
    }
}
