package com.ay.gallery

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ay.gallery.data.MediaItem
import com.ay.gallery.data.ThemeMode
import com.ay.gallery.ui.GalleryRoot
import com.ay.gallery.ui.AppLockScreen
import com.ay.gallery.ui.theme.AYTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MainActivity : FragmentActivity() {
    private val vm: GalleryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        vm.onAccessChanged(hasMediaAccess(this))
        if (savedInstanceState == null) handleIntent(intent?.data, intent?.type)
        setContent {
            val settings by vm.settings.collectAsState()
            val loaded by vm.loadedSettings.collectAsState()
            AYTheme(settings.theme) {
                val s = loaded
                if (s != null) {
                    GalleryRoot(vm, this)
                    if (s.appLock && !vm.appUnlocked) AppLockScreen(vm, this)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent.data, intent.type)
    }

    override fun onResume() {
        super.onResume()
        vm.onAppForegrounded()
        vm.onAccessChanged(hasMediaAccess(this))
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.onAppBackgrounded()
    }

    /** "Open with GalleryX" from other apps: show that single file in the viewer. */
    private fun handleIntent(uri: Uri?, type: String?) {
        if (uri == null) return
        val mime = type ?: contentResolver.getType(uri) ?: "image/*"
        val item = MediaItem(
            id = -System.currentTimeMillis(), uri = uri,
            name = uri.lastPathSegment ?: "Shared file", mime = mime,
            dateTaken = System.currentTimeMillis(), size = 0, width = 0, height = 0,
            durationMs = 0, bucketId = 0, bucketName = "External",
            isVideo = mime.startsWith("video"),
        )
        vm.openViewer(listOf(item), 0)
    }
}

fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED, Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 29 -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    else -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )
}

fun hasMediaAccess(ctx: Context): Boolean {
    fun ok(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    return if (Build.VERSION.SDK_INT >= 33) {
        ok(Manifest.permission.READ_MEDIA_IMAGES) || ok(Manifest.permission.READ_MEDIA_VIDEO) ||
            (Build.VERSION.SDK_INT >= 34 && ok(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
    } else ok(Manifest.permission.READ_EXTERNAL_STORAGE)
}
