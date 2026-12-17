package com.ay.gallery.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "ay_gallery_settings")

class SettingsStore(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val columns = intPreferencesKey("columns")
        val sort = stringPreferencesKey("sort")
        val legacyFavorites = stringSetPreferencesKey("favorites")
        val legacyHidden = stringSetPreferencesKey("hidden")
        val favorites = stringSetPreferencesKey("favorite_keys")
        val hidden = stringSetPreferencesKey("hidden_keys")
        val albums = stringPreferencesKey("albums")
        val appLock = booleanPreferencesKey("app_lock")
        val blockScreenshots = booleanPreferencesKey("block_screenshots")
        val safeShare = booleanPreferencesKey("safe_share")
    }

    val flow: Flow<Settings> = context.dataStore.data.map { p: Preferences ->
        Settings(
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            columns = (p[K.columns] ?: 3).coerceIn(2, 6),
            sort = p[K.sort]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() } ?: SortOrder.NEWEST,
            favorites = p[K.favorites].orEmpty(),
            hidden = p[K.hidden].orEmpty(),
            albums = parseAlbums(p[K.albums]),
            appLock = p[K.appLock] ?: false,
            blockScreenshots = p[K.blockScreenshots] ?: true,
            safeShare = p[K.safeShare] ?: true,
            legacyFavorites = p[K.legacyFavorites].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
            legacyHidden = p[K.legacyHidden].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
        )
    }

    private fun parseAlbums(raw: String?): Map<String, Set<String>> {
        if (raw == null) return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { name ->
                val a = o.getJSONArray(name)
                (0 until a.length()).map { a.getString(it) }.toSet()
            }
        }.getOrDefault(emptyMap())
    }

    private fun MutablePreferences.writeAlbums(m: Map<String, Set<String>>) {
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) }
        this[K.albums] = o.toString()
    }

    suspend fun setAppLock(v: Boolean) = context.dataStore.edit { it[K.appLock] = v }
    suspend fun setBlockScreenshots(v: Boolean) = context.dataStore.edit { it[K.blockScreenshots] = v }
    suspend fun setSafeShare(v: Boolean) = context.dataStore.edit { it[K.safeShare] = v }
    suspend fun setTheme(v: ThemeMode) = context.dataStore.edit { it[K.theme] = v.name }
    suspend fun setColumns(v: Int) = context.dataStore.edit { it[K.columns] = v.coerceIn(2, 6) }
    suspend fun setSort(v: SortOrder) = context.dataStore.edit { it[K.sort] = v.name }

    suspend fun setFavorite(items: List<MediaItem>, add: Boolean) = context.dataStore.edit { p ->
        val keys = items.map { it.key }.toSet()
        val cur = p[K.favorites].orEmpty()
        p[K.favorites] = if (add) cur + keys else cur - keys
        if (!add) p[K.legacyFavorites] = p[K.legacyFavorites].orEmpty() - items.map { it.id.toString() }.toSet()
    }

    suspend fun setHidden(items: List<MediaItem>, hide: Boolean) = context.dataStore.edit { p ->
        val keys = items.map { it.key }.toSet()
        val cur = p[K.hidden].orEmpty()
        p[K.hidden] = if (hide) cur + keys else cur - keys
        if (!hide) p[K.legacyHidden] = p[K.legacyHidden].orEmpty() - items.map { it.id.toString() }.toSet()
    }

    suspend fun migrateLegacy(all: List<MediaItem>) = context.dataStore.edit { p ->
        val byId = all.associateBy { it.id.toString() }
        fun move(old: Preferences.Key<Set<String>>, new: Preferences.Key<Set<String>>) {
            val ids = p[old].orEmpty()
            val found = ids.filter { it in byId }.toSet()
            if (found.isEmpty()) return
            p[new] = p[new].orEmpty() + found.map { byId.getValue(it).key }
            p[old] = ids - found
        }
        move(K.legacyFavorites, K.favorites)
        move(K.legacyHidden, K.hidden)
    }

    suspend fun addToAlbum(name: String, items: List<MediaItem>) = context.dataStore.edit { p ->
        val m = parseAlbums(p[K.albums]).toMutableMap()
        m[name] = m[name].orEmpty() + items.map { it.key }
        p.writeAlbums(m)
    }

    suspend fun removeFromAlbum(name: String, items: List<MediaItem>) = context.dataStore.edit { p ->
        val m = parseAlbums(p[K.albums]).toMutableMap()
        m[name] = m[name].orEmpty() - items.map { it.key }.toSet()
        p.writeAlbums(m)
    }

    suspend fun deleteAlbum(name: String) = context.dataStore.edit { p ->
        p.writeAlbums(parseAlbums(p[K.albums]) - name)
    }
}
