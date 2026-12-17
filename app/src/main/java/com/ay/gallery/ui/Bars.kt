package com.ay.gallery.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.MediaItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(
    vm: GalleryViewModel,
    all: List<MediaItem>,
    inPrivate: Boolean = false,
    album: String? = null,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val chosen = all.filter { it.id in vm.selected }
    TopAppBar(
        navigationIcon = {
            IconButton({ vm.selected = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") }
        },
        title = { Text("${vm.selected.size} selected") },
        actions = {
            IconButton({ vm.selected = all.map { it.id }.toSet() }) { Icon(Icons.Filled.SelectAll, "Select all") }
            IconButton({ vm.share(chosen, ctx) }) { Icon(Icons.Filled.Share, "Share") }
            IconButton({ vm.toggleFavorite(chosen) }) { Icon(Icons.Filled.Favorite, "Favorite") }
            IconButton(onDelete) { Icon(Icons.Filled.Delete, "Delete") }
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                fun act(block: () -> Unit): () -> Unit = { menu = false; block() }
                DropdownMenuItem({ Text("Add to album") }, act { vm.albumPickFor = chosen })
                if (album != null) DropdownMenuItem({ Text("Remove from this album") }, act { vm.removeFromAlbum(album, chosen) })
                if (inPrivate) DropdownMenuItem({ Text("Remove from Private") }, act { vm.unhide(chosen) })
                DropdownMenuItem({ Text("Save clean copy") }, act { vm.cleanCopies(chosen) })
                if (chosen.any { !it.isVideo }) {
                    DropdownMenuItem({ Text("Make PDF") }, act { vm.pdfFor = chosen.filter { !it.isVideo } })
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        title = { Text(title) },
        actions = actions,
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton({ onConfirm(); onDismiss() }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
