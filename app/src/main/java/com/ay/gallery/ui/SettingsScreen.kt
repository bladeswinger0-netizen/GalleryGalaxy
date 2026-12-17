package com.ay.gallery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Surface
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
            Section("About")

            val gold = Color(0xFFD8B56A)
            val mutedGold = Color(0xFFB99A5C)
            val privacyGreen = Color(0xFF8ED6A5)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF0B0B0D),
                border = BorderStroke(1.dp, gold.copy(alpha = 0.42f)),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        "A²  /  DIGITAL EXPERIENCES",
                        color = mutedGold,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    Spacer(Modifier.height(5.dp))

                    Text(
                        "A² presents",
                        color = gold,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                    )

                    Text(
                        "GalleryX",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                    )

                    Text(
                        "Every memory. A world of your own.",
                        color = Color(0xFFE0D4B8),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )

                    Text(
                        "VERSION 5.1.2  •  ROYAL EDITION",
                        color = Color(0xFF929292),
                        style = MaterialTheme.typography.labelSmall,
                    )

                    Spacer(Modifier.height(8.dp))

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(17.dp),
                        color = Color(0xFF142019),
                        border = BorderStroke(
                            1.dp,
                            privacyGreen.copy(alpha = 0.30f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                "◈  THE PRIVACY PROMISE",
                                color = privacyGreen,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )

                            Text(
                                if (hasInternet)
                                    "Internet permission detected."
                                else
                                    "Zero internet permission.",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )

                            Text(
                                if (hasInternet)
                                    "This build declares internet access. The offline verification could not be passed."
                                else
                                    "Verified on this phone just now: GalleryX has no internet permission.",
                                color = Color(0xFFC4CEC7),
                                style = MaterialTheme.typography.bodySmall,
                            )

                            Text(
                                if (hasInternet)
                                    "PRIVACY STATUS  •  REVIEW REQUIRED"
                                else
                                    "✓  YOUR PHOTOS STAY ON YOUR DEVICE",
                                color = if (hasInternet) Color(0xFFFFB4AB) else privacyGreen,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Spacer(Modifier.height(3.dp))

                    Text(
                        "PRIVATE BY DESIGN. OFFLINE BY NATURE.",
                        color = mutedGold,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    Text(
                        "A² PRESENTS  ©",
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFF777777),
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.End,
                    )
                }
            }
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
