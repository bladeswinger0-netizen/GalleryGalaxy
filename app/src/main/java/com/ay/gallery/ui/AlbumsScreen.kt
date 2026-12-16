package com.ay.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ay.gallery.CollectionKind
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.Route
import com.ay.gallery.data.Album

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(vm: GalleryViewModel, padding: PaddingValues) {
    val items by vm.items.collectAsState()
    val settings by vm.settings.collectAsState()
    val trashed by vm.trashed.collectAsState()
    val hidden by vm.hiddenItems.collectAsState()

    val albums = remember(items) {
        items.groupBy { it.bucketId }.map { (id, list) ->
            Album(id, list.first().bucketName, list.maxBy { it.dateTaken }, list.size)
        }.sortedByDescending { it.count }
    }
    val favCount = items.count { settings.isFavorite(it) }
    val videoCount = items.count { it.isVideo }
    val shotCount = items.count { isScreenshot(it.bucketName, it.name) }

    Scaffold(
        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = { TopAppBar(title = { Text("Albums", fontWeight = FontWeight.Bold) }) },
    ) { inner ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = inner.calculateTopPadding() + 4.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartChip(Icons.Filled.Favorite, "Favorites · $favCount") {
                        vm.push(Route.Collection(CollectionKind.FAVORITES, "Favorites"))
                    }
                    SmartChip(Icons.Filled.Movie, "Videos · $videoCount") {
                        vm.push(Route.Collection(CollectionKind.VIDEOS, "Videos"))
                    }
                    SmartChip(Icons.Filled.Screenshot, "Screenshots · $shotCount") {
                        vm.push(Route.Collection(CollectionKind.SCREENSHOTS, "Screenshots"))
                    }
                    SmartChip(Icons.Filled.Delete, "Recycle Bin · ${trashed.size}") {
                        vm.push(Route.Collection(CollectionKind.TRASH, "Recycle Bin"))
                    }
                }
            }
            if (settings.albums.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.albums.keys.sorted().forEach { name ->
                        val keys = settings.albums[name].orEmpty()
                        AssistChip(
                            onClick = { vm.push(Route.Collection(CollectionKind.CUSTOM, name)) },
                            label = { Text("$name · ${items.count { it.key in keys }}") },
                        )
                    }
                }
            }
            items(albums, key = { it.bucketId }) { a ->
                Column(Modifier.clickable {
                    vm.push(Route.Collection(CollectionKind.ALBUM, a.name, a.bucketId))
                }) {
                    AsyncImage(
                        a.cover.uri, a.name,
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.Crop,
                    )
                    Text(a.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                    Text("${a.count}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

fun isScreenshot(bucket: String, name: String) =
    bucket.contains("screenshot", ignoreCase = true) || name.startsWith("Screenshot", ignoreCase = true)

@Composable
private fun SmartChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.padding(0.dp)) })
}
