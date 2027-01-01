package com.metrolist.desktop.storage

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.OfflineSongAvailability

internal data class SongOfflineSnapshot(
    val cachedIds: Set<String> = emptySet(),
)

internal fun desktopSongOfflineSnapshot(
    cachedIds: Set<String>,
    cachePath: (String) -> String? = SongCacheManager::getCachedFilePath,
): SongOfflineSnapshot =
    SongOfflineSnapshot(
        cachedIds = cachedIds.filterTo(mutableSetOf()) { cachePath(it) != null },
    )

@Suppress("UNUSED_PARAMETER")
internal fun desktopSongOfflineAvailability(
    database: MusicDatabase,
    cachedIds: () -> Set<String> = { SongCacheManager.cachedSongIds.value },
    cachePath: (String) -> String? = SongCacheManager::getCachedFilePath,
): OfflineSongAvailability =
    object : OfflineSongAvailability {
        override val changes = SongCacheManager.cachedSongIds

        override suspend fun songIds(): Set<String> =
            desktopSongOfflineSnapshot(cachedIds(), cachePath).cachedIds
    }
