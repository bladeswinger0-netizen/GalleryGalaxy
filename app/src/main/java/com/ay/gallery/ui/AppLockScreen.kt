package com.ay.gallery.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.R

/** A full-screen window of its own, so it also covers any dialog or sheet that was open. */
@Composable
fun AppLockScreen(vm: GalleryViewModel, activity: FragmentActivity) {
    var error by remember { mutableStateOf<String?>(null) }
    fun unlock() = authenticate(
        activity, "Unlock GalleryX",
        onSuccess = { vm.appUnlocked = true },
        onFailure = { error = it },
    )
    LaunchedEffect(Unit) { unlock() }
    Dialog(
        onDismissRequest = { activity.moveTaskToBack(true) },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(180.dp))
                Text("GalleryX", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text("Locked", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outline)
                error?.let { Text(it, Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                Button({ error = null; unlock() }, Modifier.padding(top = 28.dp)) { Text("Unlock") }
            }
        }
    }
}
