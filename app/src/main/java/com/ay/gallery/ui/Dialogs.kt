package com.ay.gallery.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.MediaItem

@Composable
fun GlobalDialogs(vm: GalleryViewModel) {
    vm.busy?.let {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            icon = { CircularProgressIndicator() },
            text = { Text(it) },
        )
    }

    vm.albumPickFor?.let { list ->
        val settings by vm.settings.collectAsState()
        var name by remember { mutableStateOf("") }
        fun add(to: String) {
            vm.addToAlbum(to, list)
            vm.albumPickFor = null
        }
        AlertDialog(
            onDismissRequest = { vm.albumPickFor = null },
            title = { Text("Add to album") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    settings.albums.keys.sorted().forEach { a ->
                        Text(a, Modifier.fillMaxWidth().clickable { add(a) }.padding(vertical = 14.dp))
                    }
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("New album name") })
                }
            },
            confirmButton = { TextButton({ add(name.trim()) }, enabled = name.isNotBlank()) { Text("Create") } },
            dismissButton = { TextButton({ vm.albumPickFor = null }) { Text("Cancel") } },
        )
    }

    vm.shrinkFor?.let { item ->
        var kb by remember { mutableStateOf("50") }
        AlertDialog(
            onDismissRequest = { vm.shrinkFor = null },
            title = { Text("Compress to size") },
            text = {
                Column {
                    Text("Makes a JPEG copy under the size you set. Handy for exam and job forms.")
                    listOf(20, 50, 100, 200, 500).forEach { p ->
                        Text("Under $p KB", Modifier.fillMaxWidth().clickable { kb = p.toString() }.padding(vertical = 10.dp))
                    }
                    OutlinedTextField(
                        kb, { kb = it.filter(Char::isDigit).take(5) }, singleLine = true, label = { Text("Max size in KB") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    { vm.shrink(item, kb.toInt()); vm.shrinkFor = null },
                    enabled = (kb.toIntOrNull() ?: 0) >= 5,
                ) { Text("Compress") }
            },
            dismissButton = { TextButton({ vm.shrinkFor = null }) { Text("Cancel") } },
        )
    }

    var pdfItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && pdfItems.isNotEmpty()) vm.makePdf(pdfItems, uri)
        pdfItems = emptyList()
    }
    LaunchedEffect(vm.pdfFor) {
        vm.pdfFor?.let {
            pdfItems = it
            vm.pdfFor = null
            vm.selected = emptySet()
            pdfLauncher.launch("AY_${System.currentTimeMillis()}.pdf")
        }
    }
}
