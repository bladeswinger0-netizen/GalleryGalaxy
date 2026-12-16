package com.ay.gallery.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.core.Sensitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RadarScreen(vm: GalleryViewModel) {
    val items by vm.items.collectAsState()
    val settings by vm.settings.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val found by produceState<Map<String, Set<String>>?>(null, vm.ocrVersion) {
        value = withContext(Dispatchers.Default) {
            vm.ocrTexts().mapValues { Sensitive.scan(it.value) }.filterValues { it.isNotEmpty() }
        }
    }
    val hits = found
    val list = remember(items, hits, filter) {
        items.filter { m ->
            val labels = hits?.get(m.key)
            !m.isVideo && labels != null && (filter == null || filter in labels)
        }
    }

    Scaffold(topBar = {
        if (vm.selected.isNotEmpty()) SelectionTopBar(vm, list, onDelete = { confirm = true })
        else BackTopBar("Privacy Radar", onBack = { vm.pop() })
    }) { inner ->
        Column(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding())) {
            val p = vm.ocrProgress
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(null, "Aadhaar", "PAN", "Bank card").forEach { f ->
                    FilterChip(filter == f, { filter = f; vm.selected = emptySet() }, { Text(f ?: "All") })
                }
            }
            Button({ vm.toggleOcr() }, Modifier.padding(horizontal = 12.dp)) {
                Text(if (p == null) "Scan new photos" else "Scanning ${p.first}/${p.second}. Tap to pause")
            }
            when {
                hits == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> EmptyState("Nothing found in the photos scanned so far")
                else -> MediaGrid(
                    items = list,
                    columns = settings.columns,
                    isFavorite = settings::isFavorite,
                    selected = vm.selected,
                    grouped = false,
                    contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
                    onClick = { i, m -> if (vm.selected.isNotEmpty()) vm.toggleSelect(m.id) else vm.openViewer(list, i) },
                    onSelect = { vm.selected = it },
                )
            }
        }
    }

    if (confirm) {
        val chosen = list.filter { it.id in vm.selected }
        ConfirmDialog(
            title = "Move to Recycle Bin?",
            text = "${chosen.size} item(s) will stay in the Recycle Bin for 30 days.",
            confirmLabel = "Move to Recycle Bin",
            onConfirm = { vm.trash(chosen) },
            onDismiss = { confirm = false },
        )
    }
}
