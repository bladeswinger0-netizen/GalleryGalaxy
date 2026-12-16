package com.ay.gallery.data

import android.net.Uri

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mime: String,
    val dateTaken: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bucketId: Long,
    val bucketName: String,
    val isVideo: Boolean,
) {
    /** Stable identity: survives MediaStore re-indexing, which changes [id]. */
    val key: String get() = "$name|$size"
}

data class Album(val bucketId: Long, val name: String, val cover: MediaItem, val count: Int)

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }
enum class SortOrder { NEWEST, OLDEST, NAME, SIZE }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val columns: Int = 3,
    val sort: SortOrder = SortOrder.NEWEST,
    val favorites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val albums: Map<String, Set<String>> = emptyMap(),
    val appLock: Boolean = false,
    val blockScreenshots: Boolean = true,
    val safeShare: Boolean = true,
    /** MediaStore ids saved by v1.0, converted to stable keys on first load. */
    val legacyFavorites: Set<Long> = emptySet(),
    val legacyHidden: Set<Long> = emptySet(),
) {
    fun isFavorite(m: MediaItem) = m.key in favorites || m.id in legacyFavorites
    fun isHidden(m: MediaItem) = m.key in hidden || m.id in legacyHidden
}
