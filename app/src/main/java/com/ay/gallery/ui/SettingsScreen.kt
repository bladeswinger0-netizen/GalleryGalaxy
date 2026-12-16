package com.ay.gallery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.fragment.app.FragmentActivity
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.SortOrder
import com.ay.gallery.data.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: GalleryViewModel, activity: FragmentActivity) {
    val s by vm.settings.collectAsState()
    val ctx = LocalContext.current
    var canManage by remember { mutableStateOf(canManageMedia(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        // Re-check when the user comes back from the system settings page.
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) canManage = canManageMedia(ctx) }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val hasInternet = remember {
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().contains(Manifest.permission.INTERNET)
    }
    Scaffold(topBar = { BackTopBar("Settings", onBack = { vm.pop() }) }) { inner ->
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Section("Theme")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    FilterChip(s.theme == m, { vm.setTheme(m) }, { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
            Section("Grid columns: ${s.columns}")
            Slider(s.columns.toFloat(), { vm.setColumns(it.toInt()) }, valueRange = 2f..6f, steps = 3)
            Section("Sort by")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SortOrder.entries.forEach { o ->
                    FilterChip(s.sort == o, { vm.setSort(o) }, { Text(o.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                Section("Permissions")
                ListItem(
                    headlineContent = { Text("Delete without pop-ups") },
                    supportingContent = {
                        Text(if (canManage) "On. Deleting here deletes from the whole phone." else "Tap, then allow Media management for GalleryX")
                    },
                    trailingContent = { Switch(canManage, { openManageMedia(ctx) }) },
                    modifier = Modifier.clickable { openManageMedia(ctx) },
                )
            }
            Section("Privacy")
            Toggle("Remove private data when sharing", "Location, camera, dates and hidden data are stripped from every photo and video you share", s.safeShare) { vm.setSafeShare(it) }
            Toggle("Block screenshots", "Also blocks screen recording and hides the app in Recents", s.blockScreenshots) { vm.setBlockScreenshots(it) }
            Toggle("App lock", "Ask for fingerprint or PIN every time the app opens", s.appLock) { on ->
                // Both directions need a successful unlock first.
                authenticate(activity, if (on) "Turn on app lock" else "Turn off app lock",
                    onSuccess = { vm.setAppLock(on) }, onFailure = { vm.message = it })
            }
            Text(
                if (hasInternet) "Warning: this build declares the internet permission."
                else "Verified on this phone just now: GalleryX has no internet permission.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Section("About")
            Text("GalleryX 5.1.2 Royal", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun canManageMedia(ctx: Context) =
    Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(ctx)

private fun openManageMedia(ctx: Context) {
    if (Build.VERSION.SDK_INT < 31) return
    val page = Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:" + ctx.packageName))
    runCatching { ctx.startActivity(page) }.onFailure {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
    }
}

@Composable
private fun Toggle(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(sub) },
        trailingContent = { Switch(checked, onChange) },
    )
}

@Composable
private fun Section(title: String) {
    Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
}
