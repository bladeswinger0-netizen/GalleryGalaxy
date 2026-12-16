package com.ay.gallery.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.core.PinCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The same screen for the real and the decoy PIN: nothing on it says which one was typed. */
@Composable
fun PinGate(vm: GalleryViewModel) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var wait by remember { mutableLongStateOf(vm.pins.waitMs) }
    LaunchedEffect(Unit) {
        while (true) {
            wait = vm.pins.waitMs
            delay(500)
        }
    }
    Scaffold(topBar = { BackTopBar("", onBack = { vm.pop() }) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Lock, null, Modifier.padding(bottom = 16.dp), tint = MaterialTheme.colorScheme.primary)
            OutlinedTextField(
                pin, { pin = it.filter(Char::isDigit).take(12) }, singleLine = true, label = { Text("PIN") },
                enabled = wait == 0L && !checking,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
            when {
                wait > 0 -> Text("Too many attempts. Try again in ${(wait + 999) / 1000} s", Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error)
                error != null -> Text(error!!, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error)
            }
            Button(
                enabled = PinCode.valid(pin) && wait == 0L && !checking,
                modifier = Modifier.padding(top = 20.dp),
                onClick = {
                    checking = true
                    scope.launch {
                        when (vm.pins.check(pin)) {
                            PinCode.Match.REAL -> { vm.decoyMode = false; vm.privateUnlocked = true }
                            PinCode.Match.DECOY -> { vm.decoyMode = true; vm.privateUnlocked = true }
                            PinCode.Match.WRONG -> { error = "Wrong PIN"; pin = "" }
                        }
                        checking = false
                    }
                },
            ) { Text("Open") }
        }
    }
}

private enum class Ask { NONE, SET_PIN, SET_DECOY, REMOVE_PIN, BACKUP, RESTORE }

@Composable
fun HiddenFolderMenu(vm: GalleryViewModel) {
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(Ask.NONE) }
    var password by remember { mutableStateOf("") }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && password.isNotEmpty()) vm.backupVault(uri, password)
        else if (uri != null) vm.message = "Backup was interrupted. Please try again."
        password = ""
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && password.isNotEmpty()) vm.restoreVault(uri, password)
        else if (uri != null) vm.message = "Restore was interrupted. Please try again."
        password = ""
    }

    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
    DropdownMenu(menu, { menu = false }) {
        fun item(a: Ask): () -> Unit = { menu = false; ask = a }
        DropdownMenuItem({ Text("Back up this folder") }, item(Ask.BACKUP))
        DropdownMenuItem({ Text("Restore from a backup") }, item(Ask.RESTORE))
        DropdownMenuItem({ Text(if (vm.pins.isSet) "Change PIN" else "Set a PIN") }, item(Ask.SET_PIN))
        if (vm.pins.isSet) {
            DropdownMenuItem({ Text("Set decoy PIN") }, item(Ask.SET_DECOY))
            DropdownMenuItem({ Text("Remove PINs") }, item(Ask.REMOVE_PIN))
        }
    }

    val close = { ask = Ask.NONE }
    when (ask) {
        Ask.NONE -> {}
        Ask.SET_PIN -> SecretDialog(
            "Set a PIN", "4 to 12 digits, used instead of your phone lock for this folder. There is no way to recover it if you forget it. Changing it also clears the decoy PIN.",
            numeric = true, twice = true, valid = PinCode::valid, onDismiss = close,
        ) { pin ->
            close()
            scope.launch { if (!vm.decoyMode) vm.pins.setReal(pin); vm.message = "PIN set" }
        }
        Ask.SET_DECOY -> SecretDialog(
            "Set decoy PIN", "If someone forces you to open this folder, type this PIN instead. It opens a separate folder that only contains what you add while inside it.",
            numeric = true, twice = true, valid = PinCode::valid, onDismiss = close,
        ) { pin ->
            close()
            scope.launch {
                vm.message = if (vm.decoyMode || vm.pins.setDecoy(pin)) "Decoy PIN set" else "The decoy PIN must be different from your real PIN"
            }
        }
        Ask.REMOVE_PIN -> ConfirmDialog(
            "Remove PINs?", "This folder will open with your phone's fingerprint or screen lock again.", "Remove",
            onConfirm = { if (!vm.decoyMode) vm.pins.clear(); vm.message = "PINs removed" }, onDismiss = close,
        )
        Ask.BACKUP -> SecretDialog(
            "Back up this folder", "Choose a password of at least 8 characters, then pick where to save the file. Without this password nobody can open the backup, including you.",
            numeric = false, twice = true, valid = { it.length >= 8 }, onDismiss = close,
        ) {
            close()
            password = it
            vm.expectExternal()
            create.launch("backup-${System.currentTimeMillis()}.ayb")
        }
        Ask.RESTORE -> SecretDialog(
            "Restore from a backup", "Enter the backup's password, then pick the .ayb file.",
            numeric = false, twice = false, valid = { it.isNotEmpty() }, onDismiss = close,
        ) {
            close()
            password = it
            vm.expectExternal()
            open.launch(arrayOf("*/*"))
        }
    }
}

@Composable
private fun SecretDialog(
    title: String,
    body: String,
    numeric: Boolean,
    twice: Boolean,
    valid: (String) -> Boolean,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val kb = KeyboardOptions(keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Password)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(body)
                OutlinedTextField(a, { a = it }, singleLine = true, label = { Text(if (numeric) "PIN" else "Password") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                if (twice) OutlinedTextField(b, { b = it }, singleLine = true, label = { Text("Type it again") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
            }
        },
        confirmButton = { TextButton({ onDone(a) }, enabled = valid(a) && (!twice || a == b)) { Text("Continue") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
