package com.ay.gallery.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Kind(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos"), FAVS("Favorites") }

private val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)

/** Searches file name, album, and month/year ("march 2025"). Every word must match. */
private fun matches(item: MediaItem, tokens: List<String>, textHits: Set<String>): Boolean {
    if (tokens.isEmpty() || item.key in textHits) return true
    val hay = (item.name + " " + item.bucketName + " " + monthFmt.format(Date(item.dateTaken))).lowercase()
    return tokens.all { hay.contains(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: GalleryViewModel, padding: PaddingValues) {
    val items by vm.items.collectAsState()
    val settings by vm.settings.collectAsState()
    var kind by remember { mutableStateOf(Kind.ALL) }
    val tokens = vm.query.trim().lowercase().split(" ").filter { it.isNotBlank() }
    var textHits by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(vm.query, vm.ocrVersion) {
        delay(250)
        textHits = vm.ocrSearch(tokens)
    }
    val results = remember(items, vm.query, kind, settings, textHits) {
        items.filter {
            matches(it, tokens, textHits) && when (kind) {
                Kind.ALL -> true
                Kind.PHOTOS -> !it.isVideo
                Kind.VIDEOS -> it.isVideo
                Kind.FAVS -> settings.isFavorite(it)
            }
        }
    }
    val selecting = vm.selected.isNotEmpty()

    Scaffold(
        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                OutlinedTextField(
                    value = vm.query,
                    onValueChange = { vm.query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search name, album, month, text in photo…") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = {
                        if (vm.query.isNotEmpty()) IconButton({ vm.query = "" }) { Icon(Icons.Filled.Clear, "Clear") }
                    },
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Kind.entries.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
                    }
                }
            }
        },
    ) { inner ->
        if (results.isEmpty()) EmptyState("No matches", Modifier.padding(inner))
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
