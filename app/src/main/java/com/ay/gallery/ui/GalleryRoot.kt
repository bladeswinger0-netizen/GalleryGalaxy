package com.ay.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.Route
import com.ay.gallery.hasMediaAccess
import com.ay.gallery.mediaPermissions

@Composable
fun GalleryRoot(vm: GalleryViewModel, activity: FragmentActivity) {
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onAccessChanged(hasMediaAccess(activity))
    }
    val sheetLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.onPendingResult(r.resultCode == android.app.Activity.RESULT_OK)
    }
    val snackbar = remember { SnackbarHostState() }

    // System trash / delete confirmation dialogs (Android 11+)
    LaunchedEffect(vm.pending) {
        vm.pending?.let { sheetLauncher.launch(IntentSenderRequest.Builder(it.sender).build()) }
    }
    LaunchedEffect(vm.tab) { vm.selected = emptySet() }
    val prefs by vm.settings.collectAsState()
    val loaded by vm.loadedSettings.collectAsState()
    val secure = loaded == null || prefs.blockScreenshots || prefs.appLock || vm.inLockedArea
    LaunchedEffect(secure) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (secure) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
    }
    LaunchedEffect(vm.message) {
        vm.message?.let { snackbar.showSnackbar(it); vm.message = null }
    }
    BackHandler(enabled = vm.stack.isNotEmpty() || vm.selected.isNotEmpty()) { vm.pop() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!vm.hasAccess) {
            PermissionScreen { permLauncher.launch(mediaPermissions()) }
            return@Surface
        }
        Box(Modifier.fillMaxSize()) {
            Tabs(vm)
            when (val top = vm.stack.lastOrNull()) {
                null -> {}
                is Route.Collection -> Surface(Modifier.fillMaxSize()) { CollectionScreen(vm, top, activity) }
                is Route.Viewer -> ViewerScreen(vm, top)
                is Route.Editor -> Surface(Modifier.fillMaxSize()) { EditorScreen(vm, top.item) }
                is Route.Trim -> Surface(Modifier.fillMaxSize()) { TrimScreen(vm, top.item) }
                Route.VaultRoute -> Surface(Modifier.fillMaxSize()) { VaultScreen(vm, activity) }
                Route.Duplicates -> Surface(Modifier.fillMaxSize()) { DuplicatesScreen(vm) }
                Route.Insights -> Surface(Modifier.fillMaxSize()) { InsightsScreen(vm) }
                Route.Radar -> Surface(Modifier.fillMaxSize()) { RadarScreen(vm) }
                Route.SettingsRoute -> Surface(Modifier.fillMaxSize()) { SettingsScreen(vm, activity) }
            }
            GlobalDialogs(vm)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }
}

@Composable
private fun Tabs(vm: GalleryViewModel) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(vm.tab == 0, { vm.tab = 0 }, { Icon(Icons.Outlined.Collections, null) }, label = { Text("Photos") })
                NavigationBarItem(vm.tab == 1, { vm.tab = 1 }, { Icon(Icons.Outlined.PhotoAlbum, null) }, label = { Text("Albums") })
                NavigationBarItem(vm.tab == 2, { vm.tab = 2 }, { Icon(Icons.Outlined.Search, null) }, label = { Text("Search") })
                NavigationBarItem(vm.tab == 3, { vm.tab = 3 }, { Icon(Icons.Outlined.AutoAwesome, null) }, label = { Text("Tools") })
            }
        },
    ) { padding ->
        when (vm.tab) {
            0 -> TimelineScreen(vm, padding)
            1 -> AlbumsScreen(vm, padding)
            2 -> SearchScreen(vm, padding)
            else -> ToolsScreen(vm, padding)
        }
    }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.PhotoLibrary, null, Modifier.padding(bottom = 16.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Welcome to GalleryX", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Allow access to your photos and videos to get started. Everything stays on your device.",
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(onGrant) { Text("Grant access") }
    }
}
