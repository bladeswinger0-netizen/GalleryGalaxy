package com.ay.gallery.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.ay.gallery.CollectionKind
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.Route
import com.ay.gallery.data.SortOrder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(vm: GalleryViewModel, route: Route.Collection, activity: FragmentActivity) {
    val all by vm.items.collectAsState()
    val hidden by vm.hiddenItems.collectAsState()
    val trashed by vm.trashed.collectAsState()
    val settings by vm.settings.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    val isPrivate = route.kind == CollectionKind.PRIVATE
    val isTrash = route.kind == CollectionKind.TRASH
    var confirmAlbum by remember { mutableStateOf(false) }

    fun unlock() = authenticate(
        activity, "Unlock Private album",
        onSuccess = { vm.privateUnlocked = true; authError = null },
        onFailure = { authError = it },
    )
    LaunchedEffect(isPrivate, vm.privateUnlocked) { if (isPrivate && !vm.privateUnlocked) unlock() }

    val list = remember(route, all, hidden, trashed, settings) {
        when (route.kind) {
            CollectionKind.ALBUM -> all.filter { it.bucketId == route.bucketId }
            CollectionKind.FAVORITES -> all.filter { settings.isFavorite(it) }
            CollectionKind.CUSTOM -> settings.albums[route.title].orEmpty().let { keys -> all.filter { it.key in keys } }
            CollectionKind.VIDEOS -> all.filter { it.isVideo }
            CollectionKind.SCREENSHOTS -> all.filter { isScreenshot(it.bucketName, it.name) }
            CollectionKind.PRIVATE -> hidden
            CollectionKind.TRASH -> trashed
        }
    }
    val selecting = vm.selected.isNotEmpty()
    val chosen = list.filter { it.id in vm.selected }

    Scaffold(
        topBar = {
            if (selecting && isTrash) TopAppBar(
                title = { Text("${vm.selected.size} selected") },
                actions = {
                    IconButton({ vm.restore(chosen) }) { Icon(Icons.Filled.Restore, "Restore") }
                    IconButton({ confirm = true }) { Icon(Icons.Filled.DeleteForever, "Delete forever") }
                },
            ) else if (selecting) SelectionTopBar(vm, list, inPrivate = isPrivate, album = if (route.kind == CollectionKind.CUSTOM) route.title else null, onDelete = { confirm = true })
            else BackTopBar(route.title, onBack = { vm.pop() }, actions = {
                if (route.kind == CollectionKind.CUSTOM) IconButton({ confirmAlbum = true }) {
                    Icon(Icons.Filled.Delete, "Delete album")
                }
                if (isTrash && list.isNotEmpty()) IconButton({ confirmEmpty = true }) {
                    Icon(Icons.Filled.DeleteForever, "Empty Recycle Bin")
                }
            })
        },
    ) { inner ->
        when {
            isPrivate && !vm.privateUnlocked -> Column(
                Modifier.fillMaxSize().padding(inner), Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.Lock, null, Modifier.padding(bottom = 12.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Private album is locked")
                authError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
                Button({ unlock() }, Modifier.padding(top = 12.dp)) { Text("Unlock") }
            }
            list.isEmpty() -> EmptyState(
                when {
                    isTrash -> "Recycle Bin is empty"
                    isPrivate -> "Nothing here"
                    else -> "Nothing here yet"
                },
                Modifier.padding(inner),
            )
            else -> MediaGrid(
                items = list,
                columns = settings.columns,
                isFavorite = settings::isFavorite,
                onColumns = { vm.setColumns(it) },
                selected = vm.selected,
                grouped = !isTrash && (settings.sort == SortOrder.NEWEST || settings.sort == SortOrder.OLDEST),
                contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = 8.dp),
                onClick = { i, it ->
                    if (selecting) vm.toggleSelect(it.id) else vm.openViewer(list, i, inTrash = isTrash)
                },
                onSelect = { vm.selected = it },
            )
        }
    }

    if (confirm) {
        val perm = isTrash
        ConfirmDialog(
            title = if (perm) "Delete permanently?" else "Move to Recycle Bin?",
            text = if (perm) "${chosen.size} item(s) will be deleted. This can't be undone."
            else "${chosen.size} item(s) will stay in the Recycle Bin for 30 days.",
            confirmLabel = if (perm) "Delete" else "Move to Recycle Bin",
            onConfirm = { if (isTrash) vm.deleteForever(chosen) else vm.trash(chosen) },
            onDismiss = { confirm = false },
        )
    }
    if (confirmAlbum) ConfirmDialog(
        title = "Delete album?",
        text = "Only the album is removed. Your photos and videos stay where they are.",
        confirmLabel = "Delete album",
        onConfirm = { vm.deleteAlbum(route.title) },
        onDismiss = { confirmAlbum = false },
    )
    if (confirmEmpty) ConfirmDialog(
        title = "Empty Recycle Bin?",
        text = "${list.size} item(s) will be deleted permanently.",
        confirmLabel = "Empty",
        onConfirm = { vm.deleteForever(list) },
        onDismiss = { confirmEmpty = false },
    )
}
