package com.ay.gallery.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.collectAsState
import com.ay.gallery.CollectionKind
import com.ay.gallery.Route
import com.ay.gallery.data.MediaItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.VaultEntry
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun VaultScreen(vm: GalleryViewModel, activity: FragmentActivity) {
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<VaultEntry?>(null) }
    var picking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun unlock() = authenticate(
        activity, "Verify it's you",
        onSuccess = { vm.privateUnlocked = true; error = null },
        onFailure = { error = it },
    )
    val usePin = remember(vm.privateUnlocked) { vm.pins.isSet }
    LaunchedEffect(Unit) { if (!vm.privateUnlocked && !vm.pins.isSet) unlock() }

    if (!vm.privateUnlocked && usePin) {
        PinGate(vm)
        return
    }
    if (!vm.privateUnlocked) {
        Scaffold(topBar = { BackTopBar("", onBack = { vm.pop() }) }) { inner ->
            Column(Modifier.fillMaxSize().padding(inner), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Lock, null, Modifier.padding(bottom = 12.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Locked")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp)) }
                Button({ unlock() }, Modifier.padding(top = 12.dp)) { Text("Unlock") }
            }
        }
        return
    }

    val entries by produceState<List<VaultEntry>?>(null, version, vm.vaultVersion) { value = vm.vault.list() }
    if (picking) {
        VaultPicker(vm, onClose = { picking = false }, onAdd = {
            picking = false
            vm.moveToVault(it)
        })
        return
    }
    val current = open
    if (current != null) {
        VaultItem(vm, current, onClose = { open = null }, onRestore = {
            scope.launch {
                val ok = vm.vault.restore(current)
                vm.message = if (ok) "Restored to your gallery" else "Couldn't restore. It is still safe in the Vault."
                if (ok) { open = null; version++; vm.refresh() }
            }
        }, onDelete = {
            vm.vault.remove(current.id)
            open = null
            version++
        })
        return
    }

    val oldPrivate by vm.hiddenItems.collectAsState()
    Scaffold(
        topBar = {
            BackTopBar("Hidden folder", onBack = { vm.pop() }, actions = {
                if (oldPrivate.isNotEmpty() && !vm.decoyMode) TextButton({ vm.push(Route.Collection(CollectionKind.PRIVATE, "Old Private")) }) {
                    Text("Old Private (${oldPrivate.size})")
                }
                HiddenFolderMenu(vm)
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picking = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add files") },
            )
        },
    ) { inner ->
        val list = entries
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> EmptyState("Empty. Tap Add files. Anything here is encrypted and visible only in this folder.", Modifier.padding(inner))
            else -> LazyVerticalGrid(
                GridCells.Adaptive(112.dp),
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = inner.calculateTopPadding()),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(list, key = { it.id }) { e ->
                    val thumb by produceState<Bitmap?>(null, e.id) { value = vm.vault.thumb(e.id) }
                    Box(
                        Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant).clickable { open = e },
                        contentAlignment = Alignment.Center,
                    ) {
                        thumb?.let { Image(it.asImageBitmap(), e.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (e.isVideo) Icon(Icons.Filled.PlayArrow, "Video", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultPicker(vm: GalleryViewModel, onClose: () -> Unit, onAdd: (List<MediaItem>) -> Unit) {
    val items by vm.items.collectAsState()
    var chosen by remember { mutableStateOf<Set<Long>>(emptySet()) }
    BackHandler { onClose() }
    Scaffold(topBar = {
        BackTopBar(if (chosen.isEmpty()) "Choose files" else "${chosen.size} selected", onBack = onClose, actions = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onAdd(items.filter { it.id in chosen }) }) { Text("Hide") }
        })
    }) { inner ->
        MediaGrid(
            items = items,
            columns = 3,
            isFavorite = { false },
            selected = chosen,
            grouped = true,
            contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = inner.calculateBottomPadding()),
            onClick = { _, m -> chosen = if (m.id in chosen) chosen - m.id else chosen + m.id },
            onSelect = { chosen = it },
        )
    }
}

@Composable
private fun VaultItem(vm: GalleryViewModel, e: VaultEntry, onClose: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        if (e.isVideo) {
            val file by produceState<File?>(null, e.id) { value = vm.vault.playable(e.id) }
            DisposableEffect(e.id) { onDispose { vm.vault.wipePlayback() } }
            val f = file
            if (f == null) CircularProgressIndicator() else LocalVideo(android.net.Uri.fromFile(f))
        } else {
            val bmp by produceState<Bitmap?>(null, e.id) { value = vm.vault.photo(e.id) }
            val b = bmp
            if (b == null) CircularProgressIndicator()
            else Image(b.asImageBitmap(), e.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(e.name, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
            IconButton(onRestore) { Icon(Icons.Filled.LockOpen, "Restore to gallery", tint = Color.White) }
            IconButton({ confirm = true }) { Icon(Icons.Filled.DeleteForever, "Delete forever", tint = Color.White) }
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(4.dp))
    }
    if (confirm) ConfirmDialog(
        title = "Delete permanently?",
        text = "This is the only copy. It can't be recovered.",
        confirmLabel = "Delete",
        onConfirm = onDelete,
        onDismiss = { confirm = false },
    )
}
