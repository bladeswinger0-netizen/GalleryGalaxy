package com.ay.gallery.ui

import androidx.compose.foundation.layout.statusBars

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Delete
import com.ay.gallery.CollectionKind
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.Route
import com.ay.gallery.data.formatSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(vm: GalleryViewModel, padding: PaddingValues) {
    Scaffold(
        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = { TopAppBar(title = { Text("Tools", fontWeight = FontWeight.Bold) }) },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState())) {
            Tool(Icons.Filled.Delete, "Recycle Bin", "Restore or permanently delete") {
                vm.push(Route.Collection(CollectionKind.TRASH, "Recycle Bin"))
            }
            val p = vm.ocrProgress
            Tool(
                Icons.Filled.DocumentScanner, "Scan text in photos",
                if (p == null) "English and Hindi. Then find any photo by the words in it, from Search"
                else "Scanning ${p.first}/${p.second}. Tap to pause",
            ) { vm.toggleOcr() }
            if (p != null && p.second > 0) LinearProgressIndicator(
                progress = { p.first.toFloat() / p.second },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Tool(Icons.Filled.Radar, "Privacy Radar", "Finds photos showing Aadhaar, PAN or bank card numbers") { vm.push(Route.Radar) }
            Tool(Icons.Filled.ContentCopy, "Find duplicates", "Identical files and look-alike photos") { vm.push(Route.Duplicates) }
            Tool(Icons.Filled.PieChart, "Storage insights", "What is eating your space") { vm.push(Route.Insights) }
            Tool(Icons.Filled.Settings, "Settings", "Theme, grid, sorting") { vm.push(Route.SettingsRoute) }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(sub) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun InsightsScreen(vm: GalleryViewModel) {
    val items by vm.items.collectAsState()
    val total = items.sumOf { it.size }.coerceAtLeast(1)
    val photos = items.filter { !it.isVideo }
    val videos = items.filter { it.isVideo }
    val albums = items.groupBy { it.bucketName }.map { (n, l) -> n to l.sumOf { it.size } }
        .sortedByDescending { it.second }.take(8)
    val biggest = items.sortedByDescending { it.size }.take(10)

    Scaffold(topBar = { BackTopBar("Storage insights", onBack = { vm.pop() }) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(formatSize(items.sumOf { it.size }), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text("${items.size} items", color = MaterialTheme.colorScheme.outline)
            Bar("Photos · ${photos.size}", photos.sumOf { it.size }, total)
            Bar("Videos · ${videos.size}", videos.sumOf { it.size }, total)
            Heading("Largest albums")
            albums.forEach { (name, size) -> Bar(name, size, total) }
            Heading("Largest files")
            biggest.forEachIndexed { i, m ->
                ListItem(
                    headlineContent = { Text(m.name, maxLines = 1) },
                    supportingContent = { Text(m.bucketName) },
                    trailingContent = { Text(formatSize(m.size)) },
                    modifier = Modifier.clickable { vm.openViewer(biggest, i) },
                )
            }
        }
    }
}

@Composable
private fun Heading(t: String) {
    Text(t, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp))
}

@Composable
private fun Bar(label: String, size: Long, total: Long) {
    Text("$label  ·  ${formatSize(size)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
    LinearProgressIndicator(progress = { size.toFloat() / total }, modifier = Modifier.fillMaxWidth())
}
