package com.ay.gallery

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ay.gallery.data.AppTrash
import com.ay.gallery.data.MediaItem
import com.ay.gallery.data.MediaOps
import com.ay.gallery.data.MediaRepository
import com.ay.gallery.data.OcrIndex
import com.ay.gallery.data.Settings
import com.ay.gallery.data.SettingsStore
import com.ay.gallery.data.SortOrder
import com.ay.gallery.data.ThemeMode
import com.ay.gallery.data.Vault
import com.ay.gallery.data.PinStore
import com.ay.gallery.core.Backup
import kotlinx.coroutines.CancellationException
import com.ay.gallery.ui.shareItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

enum class CollectionKind { ALBUM, CUSTOM, FAVORITES, VIDEOS, SCREENSHOTS, PRIVATE, TRASH }

sealed interface Route {
    data class Collection(val kind: CollectionKind, val title: String, val bucketId: Long = 0L) : Route
    data class Viewer(val items: List<MediaItem>, val index: Int, val inTrash: Boolean = false, val slideshow: Boolean = false) : Route
    data class Editor(val item: MediaItem) : Route
    data class Trim(val item: MediaItem) : Route
    data object SettingsRoute : Route
    data object VaultRoute : Route
    data object Duplicates : Route
    data object Insights : Route
    data object Radar : Route
}

class PendingAction(val sender: IntentSender, val onResult: (Boolean) -> Unit)

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = MediaRepository(app)
    private val store = SettingsStore(app)
    private val appTrash = AppTrash(app)
    private val realVault = Vault(app)
    private val decoyVault by lazy { Vault(app, "vault_decoy") }
    var decoyMode by mutableStateOf(false)
    val vault: Vault get() = if (decoyMode) decoyVault else realVault
    val pins = PinStore(app)
    private var externalUntil = 0L

    /** Call right before opening a system picker, so leaving for it doesn't lock the hidden folder. */
    fun expectExternal() { externalUntil = System.currentTimeMillis() + 180_000 }
    fun onAppForegrounded() {
        val until = externalUntil
        externalUntil = 0L
        if (until != 0L && System.currentTimeMillis() > until) onAppBackgrounded()
    }
    private val ocr = OcrIndex(app)

    val settings: StateFlow<Settings> =
        store.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val raw = MutableStateFlow<List<MediaItem>>(emptyList())
    val trashed = MutableStateFlow<List<MediaItem>>(emptyList())
    val loading = MutableStateFlow(true)

    // store.flow is used directly so nothing is emitted before the real hidden set has loaded.
    val items: StateFlow<List<MediaItem>> = combine(raw, store.flow) { r, s ->
        sorted(r.filter { !s.isHidden(it) }, s.sort)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val hiddenItems: StateFlow<List<MediaItem>> = combine(raw, store.flow) { r, s ->
        sorted(r.filter { s.isHidden(it) }, s.sort)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val stack = mutableStateListOf<Route>()
    var tab by mutableStateOf(0)
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var query by mutableStateOf("")
    var privateUnlocked by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var pending by mutableStateOf<PendingAction?>(null)
    var hasAccess by mutableStateOf(false)
    var busy by mutableStateOf<String?>(null)
    var appUnlocked by mutableStateOf(false)
    var vaultVersion by mutableStateOf(0)
    /** null until the saved settings have been read, so nothing is drawn before we know if the app is locked. */
    val loadedSettings: StateFlow<Settings?> =
        store.flow.stateIn<Settings?>(viewModelScope, SharingStarted.Eagerly, null)

    var albumPickFor by mutableStateOf<List<MediaItem>?>(null)
    var shrinkFor by mutableStateOf<MediaItem?>(null)
    var pdfFor by mutableStateOf<List<MediaItem>?>(null)

    var ocrProgress by mutableStateOf<Pair<Int, Int>?>(null)
    var ocrVersion by mutableStateOf(0)
    private var ocrJob: Job? = null
    private var refreshJob: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { refresh(debounceMs = 400) }
    }

    init {
        val r = app.contentResolver
        r.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        r.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        vault.wipePlayback()
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
        vault.wipePlayback()
    }

    private fun sorted(list: List<MediaItem>, order: SortOrder) = when (order) {
        SortOrder.NEWEST -> list.sortedByDescending { it.dateTaken }
        SortOrder.OLDEST -> list.sortedBy { it.dateTaken }
        SortOrder.NAME -> list.sortedBy { it.name.lowercase() }
        SortOrder.SIZE -> list.sortedByDescending { it.size }
    }

    fun refresh(debounceMs: Long = 0) {
        if (!hasAccess) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(debounceMs)
            val all = repo.load()
            val s = settings.value
            if (s.legacyFavorites.isNotEmpty() || s.legacyHidden.isNotEmpty()) store.migrateLegacy(all)
            raw.value = all
            trashed.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) repo.load(trashed = true) else appTrash.list()
            loading.value = false
        }
    }

    fun onAccessChanged(granted: Boolean) {
        hasAccess = granted
        if (granted) refresh()
    }

    // ---- navigation -------------------------------------------------------
    val inLockedArea: Boolean get() = privateUnlocked || stack.any { isLockedRoute(it) }

    private fun isLockedRoute(r: Route) =
        r == Route.VaultRoute || (r is Route.Collection && r.kind == CollectionKind.PRIVATE)

    fun push(r: Route) { stack.add(r) }
    fun pop(): Boolean {
        if (selected.isNotEmpty()) { selected = emptySet(); return true }
        if (stack.isEmpty()) return false
        val removed = stack.removeAt(stack.lastIndex)
        if (isLockedRoute(removed) && stack.none { isLockedRoute(it) }) lock()
        return true
    }

    private fun lock() {
        privateUnlocked = false
        vault.wipePlayback()
        decoyMode = false
    }

    /** Leaving the app closes the Vault / Private album and anything opened from them. */
    fun onAppBackgrounded() {
        if (System.currentTimeMillis() < externalUntil) return
        appUnlocked = false
        if (!privateUnlocked) return
        val i = stack.indexOfFirst { isLockedRoute(it) }
        if (i >= 0) stack.removeRange(i, stack.size)
        selected = emptySet()
        lock()
    }

    fun openViewer(list: List<MediaItem>, index: Int, inTrash: Boolean = false, slideshow: Boolean = false) =
        push(Route.Viewer(list, index, inTrash, slideshow))

    private fun closeViewer() {
        if (stack.lastOrNull() is Route.Viewer) stack.removeAt(stack.lastIndex)
    }

    fun toggleSelect(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    // ---- favorites, hide, albums ------------------------------------------
    fun toggleFavorite(list: List<MediaItem>) = viewModelScope.launch {
        val allFav = list.all { settings.value.isFavorite(it) }
        store.setFavorite(list, add = !allFav)
        selected = emptySet()
    }

    fun hide(list: List<MediaItem>) = viewModelScope.launch {
        store.setHidden(list, hide = true)
        ocr.remove(list)
        ocrVersion++
        selected = emptySet()
        message = "Hid ${list.size} in Private"
    }

    fun unhide(list: List<MediaItem>) = viewModelScope.launch {
        store.setHidden(list, hide = false)
        selected = emptySet()
        message = "Removed ${list.size} from Private"
    }

    fun addToAlbum(name: String, list: List<MediaItem>) = viewModelScope.launch {
        store.addToAlbum(name, list)
        selected = emptySet()
        message = "Added ${list.size} to $name"
    }

    fun removeFromAlbum(name: String, list: List<MediaItem>) = viewModelScope.launch {
        store.removeFromAlbum(name, list)
        selected = emptySet()
    }

    fun deleteAlbum(name: String) = viewModelScope.launch {
        pop()
        store.deleteAlbum(name)
    }

    // ---- delete / trash / vault -------------------------------------------
    private suspend fun ask(sender: IntentSender): Boolean = suspendCancellableCoroutine { cont ->
        pending = PendingAction(sender) { ok -> if (cont.isActive) cont.resume(ok) }
    }

    /** Deletes originals on every Android version, asking the user where Android requires it. */
    private suspend fun deleteOriginals(list: List<MediaItem>): List<MediaItem> {
        if (list.isEmpty()) return emptyList()
        val resolver = getApplication<Application>().contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return inChunks(list) { repo.deleteRequest(it) }
        }
        val done = ArrayList<MediaItem>()
        for (item in list) {
            var retry = true
            var asked = false
            while (retry) {
                retry = false
                var sender: IntentSender? = null
                val n = withContext(Dispatchers.IO) {
                    try {
                        resolver.delete(item.uri, null, null)
                    } catch (e: SecurityException) {
                        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException)
                            sender = e.userAction.actionIntent.intentSender
                        0
                    }
                }
                val s = sender
                if (n > 0) done += item
                else if (s != null && !asked) {
                    asked = true
                    retry = ask(s)
                }
            }
        }
        return done
    }

    /** Android limits how much fits in one request, so large selections go in batches. */
    private suspend fun inChunks(list: List<MediaItem>, request: (List<Uri>) -> IntentSender?): List<MediaItem> {
        val done = ArrayList<MediaItem>()
        for (chunk in list.chunked(500)) {
            val sender = request(chunk.map { it.uri }) ?: break
            if (!ask(sender)) break
            done += chunk
        }
        return done
    }

    private var working = false

    private fun exclusive(block: suspend () -> Unit) {
        if (working) { message = "Please wait for the current action to finish"; return }
        working = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = if (e is java.io.IOException && e.message != null) e.message else "Something went wrong: ${e.message}"
            } finally {
                working = false
                busy = null
                selected = emptySet()
                refresh()
            }
        }
    }

    fun trash(list: List<MediaItem>) = exclusive {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val gone = inChunks(list) { repo.trashRequest(it, true) }
            if (gone.isNotEmpty()) {
                ocr.remove(gone)
                message = "Moved ${gone.size} to Recycle Bin"
                closeViewer()
            }
        } else {
            val staged = LinkedHashMap<MediaItem, String>()
            for ((i, item) in list.withIndex()) {
                busy = "Moving to Recycle Bin ${i + 1}/${list.size}"
                appTrash.stage(item)?.let { staged[item] = it }
            }
            busy = null
            val gone = deleteOriginals(staged.keys.toList()).toSet()
            staged.forEach { (item, id) -> if (item !in gone) appTrash.discard(id) }
            ocr.remove(gone)
            message = if (gone.isEmpty()) "Nothing was moved" else "Moved ${gone.size} to Recycle Bin"
            if (gone.isNotEmpty()) closeViewer()
        }
    }

    fun restore(list: List<MediaItem>) = exclusive {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val back = inChunks(list) { repo.trashRequest(it, false) }
            if (back.isNotEmpty()) {
                message = "Restored ${back.size}"
                closeViewer()
            }
        } else {
            val n = list.count { appTrash.restore(it) }
            message = "Restored $n"
            closeViewer()
        }
    }

    fun deleteForever(list: List<MediaItem>) = exclusive {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val gone = deleteOriginals(list)
            ocr.remove(gone)
            if (gone.isNotEmpty()) {
                message = "Deleted ${gone.size} permanently"
                closeViewer()
            }
        } else {
            list.forEach { appTrash.delete(it) }
            message = "Deleted ${list.size} permanently"
            closeViewer()
        }
    }

    fun moveToVault(list: List<MediaItem>) = exclusive {
        val target = vault
        val staged = LinkedHashMap<MediaItem, String>()
        for ((i, item) in list.withIndex()) {
            busy = "Encrypting ${i + 1}/${list.size}"
            target.add(item)?.let { staged[item] = it }
        }
        busy = null
        if (staged.isEmpty()) {
            message = "Couldn't encrypt. Nothing was changed."
            return@exclusive
        }
        val gone = deleteOriginals(staged.keys.toList()).toSet()
        staged.forEach { (item, id) -> if (item !in gone) target.remove(id) }
        vaultVersion++
        ocr.remove(gone)
        ocrVersion++
        message = if (gone.isEmpty()) "Cancelled. Nothing was changed." else "Hid ${gone.size}"
        if (gone.isNotEmpty()) closeViewer()
    }

    fun backupVault(dest: Uri, password: String) = exclusive {
        val source = vault
        val resolver = getApplication<Application>().contentResolver
        withContext(Dispatchers.IO) {
            val list = source.list()
            (resolver.openOutputStream(dest, "wt") ?: throw java.io.IOException("Can't write to that location")).buffered().use { out ->
                val writer = Backup.Writer(out, password.toCharArray())
                list.forEachIndexed { i, e ->
                    busy = "Backing up ${i + 1}/${list.size}"
                    source.exportTo(writer, e)
                }
                writer.finish()
            }
            busy = "Checking the backup"
            val n = (resolver.openInputStream(dest) ?: throw java.io.IOException("Can't read the backup back")).buffered().use {
                Backup.read(it, password.toCharArray()) { _, _ -> }
            }
            if (n != list.size) throw java.io.IOException("Backup is incomplete. Please try again.")
            message = "Backup saved and verified: $n file${if (n == 1) "" else "s"}"
        }
    }

    fun restoreVault(src: Uri, password: String) = exclusive {
        val target = vault
        val resolver = getApplication<Application>().contentResolver
        fun open() = (resolver.openInputStream(src) ?: throw java.io.IOException("Can't open that file")).buffered()
        withContext(Dispatchers.IO) {
            // Pass 1 authenticates the whole file, so a bad backup imports nothing at all.
            busy = "Checking the backup"
            open().use { Backup.read(it, password.toCharArray()) { _, _ -> } }
            val added = ArrayList<String>()
            try {
                val n = open().use {
                    Backup.read(it, password.toCharArray()) { e, body ->
                        busy = "Restoring ${added.size + 1}"
                        added += kotlinx.coroutines.runBlocking { target.importFrom(e, body) }
                    }
                }
                message = "Restored $n file${if (n == 1) "" else "s"} into the folder"
            } catch (t: Throwable) {
                added.forEach { target.remove(it) }
                throw t
            }
        }
        vaultVersion++
    }

    fun onPendingResult(ok: Boolean) {
        val p = pending
        pending = null
        p?.onResult?.invoke(ok)
    }

    // ---- tools ------------------------------------------------------------
    fun toggleOcr() {
        if (ocrJob?.isActive == true) { ocrJob?.cancel(); return }
        ocrJob = viewModelScope.launch {
            ocrProgress = 0 to 0
            try {
                ocr.index(items.value) { done, total -> ocrProgress = done to total }
                message = "Text scan finished"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "Text scan failed: ${e.message}"
            } finally {
                ocrProgress = null
                ocrVersion++
            }
        }
    }

    suspend fun ocrTexts(): Map<String, String> = ocr.all()

    suspend fun ocrSearch(tokens: List<String>): Set<String> = ocr.search(tokens)

    fun shrink(item: MediaItem, kb: Int) = exclusive {
        busy = "Compressing to under $kb KB"
        message = MediaOps.shrink(getApplication(), item, kb)
    }

    fun makePdf(list: List<MediaItem>, dest: Uri) = exclusive {
        busy = "Creating PDF"
        message = MediaOps.makePdf(getApplication(), list, dest)
    }

    fun share(list: List<MediaItem>, ctx: android.content.Context) {
        if (list.isEmpty()) return
        if (!settings.value.safeShare) { shareItems(ctx, list); return }
        exclusive {
            busy = "Removing private data"
            ctx.startActivity(MediaOps.cleanShareIntent(getApplication(), list))
        }
    }

    fun cleanCopies(list: List<MediaItem>) = exclusive {
        busy = "Removing private data"
        message = MediaOps.saveCleanCopies(getApplication(), list)
    }

    fun setAppLock(v: Boolean) = viewModelScope.launch {
        if (v) appUnlocked = true
        store.setAppLock(v)
    }
    fun setBlockScreenshots(v: Boolean) = viewModelScope.launch { store.setBlockScreenshots(v) }
    fun setSafeShare(v: Boolean) = viewModelScope.launch { store.setSafeShare(v) }

    suspend fun details(item: MediaItem) = repo.details(item)

    suspend fun saveEdited(bitmap: Bitmap, keepAlpha: Boolean): Uri? {
        val png = keepAlpha
        val name = "AY_" + System.currentTimeMillis() + if (png) ".png" else ".jpg"
        val uri = withContext(Dispatchers.IO) {
            MediaOps.insert(getApplication(), name, if (png) "image/png" else "image/jpeg", false) {
                check(bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it))
            }
        }
        refresh()
        return uri
    }

    fun setTheme(t: ThemeMode) = viewModelScope.launch { store.setTheme(t) }
    fun setColumns(c: Int) = viewModelScope.launch { store.setColumns(c) }
    fun setSort(s: SortOrder) = viewModelScope.launch { store.setSort(s) }
}
