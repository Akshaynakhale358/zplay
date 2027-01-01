package com.metrolist.shared.db.daos

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.RoomRawQuery
import androidx.room3.Transaction
import androidx.room3.Upsert
import com.metrolist.shared.db.entities.AlbumEntity
import com.metrolist.shared.db.entities.CachedAudioEntity
import com.metrolist.shared.db.entities.FormatEntity
import com.metrolist.shared.db.entities.LyricsEntity
import com.metrolist.shared.db.entities.MixingTransitionEntity
import com.metrolist.shared.db.entities.PlaylistEntity
import com.metrolist.shared.db.entities.PlaylistSongMap
import com.metrolist.shared.db.entities.SONG_ANALYSIS_KEY_SUFFIX
import com.metrolist.shared.db.entities.SetVideoIdEntity
import com.metrolist.shared.db.entities.SongAlbumMap
import com.metrolist.shared.db.entities.SongAnalysisEntity
import com.metrolist.shared.db.entities.SongEntity
import com.metrolist.shared.db.entities.SongTempo
import com.metrolist.shared.db.entities.TRANSITION_ANALYSIS_SUFFIX
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class CachedAudioPath(
    val songId: String,
    val filePath: String,
)

@Dao
interface CacheDao {
    @Transaction
    @Query("SELECT * FROM format WHERE id = :id")
    fun format(id: String?): Flow<FormatEntity?>

    @Transaction
    @Query("SELECT * FROM lyrics WHERE id = :id")
    fun lyrics(id: String?): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE id = :id")
    suspend fun cachedLyrics(id: String): LyricsEntity?

    @Query("SELECT id FROM lyrics WHERE id IN (:ids)")
    suspend fun cachedLyricsIds(ids: List<String>): List<String>

    @Transaction
    suspend fun cacheLyricsIfUnchanged(
        lyrics: LyricsEntity,
        expected: LyricsEntity?,
        allowLegacyOverwrite: Boolean = false,
    ): LyricsEntity? {
        val current = cachedLyrics(lyrics.id)
        if (current?.isLegacyProtected == true && !allowLegacyOverwrite &&
            (lyrics.lyrics != current.lyrics || lyrics.provider != current.provider)
        ) {
            return current
        }
        // An offset-only row may appear while the first lyrics fetch is in flight.
        val previous = expected ?: LyricsEntity(id = lyrics.id, lyrics = "")
        if (current != expected &&
            (
                current?.lyrics != previous.lyrics || current.provider != previous.provider ||
                    current.isUserSelected != previous.isUserSelected ||
                    current.missLookupKey != previous.missLookupKey || current.missExpiresAt != previous.missExpiresAt
            )
        ) {
            return current
        }
        val updated =
            lyrics.copy(
                offsetMs = current?.offsetMs ?: lyrics.offsetMs,
                isLegacyProtected = current?.isLegacyProtected == true && !allowLegacyOverwrite,
                userLyrics = current?.userLyrics,
                userLyricsDraft = current?.userLyricsDraft,
                stashedUserLyrics = current?.stashedUserLyrics,
                stashedUserLyricsDraft = current?.stashedUserLyricsDraft,
            )
        upsert(updated)
        return updated
    }

    @Query("SELECT offsetMs FROM lyrics WHERE id = :id")
    suspend fun lyricsOffset(id: String): Int?

    @Query(
        """DELETE FROM lyrics WHERE offsetMs = 0 AND isUserSelected = 0 AND isLegacyProtected = 0
        AND userLyrics IS NULL AND userLyricsDraft IS NULL AND stashedUserLyrics IS NULL AND stashedUserLyricsDraft IS NULL""",
    )
    suspend fun deleteFetchedLyricsRows(): Int

    // Rows with a per-song offset keep it as an offset-only row, which the next fetch fills again.
    @Query(
        """UPDATE lyrics SET lyrics = '', provider = 'Unknown', translatedLyrics = '', translationLanguage = '',
        translationMode = '', translationSourceHash = '', translationConfigKey = '', translationNotNeeded = 0,
        missLookupKey = NULL, missExpiresAt = NULL
        WHERE offsetMs != 0 AND isUserSelected = 0 AND isLegacyProtected = 0
        AND userLyrics IS NULL AND userLyricsDraft IS NULL AND stashedUserLyrics IS NULL AND stashedUserLyricsDraft IS NULL""",
    )
    suspend fun resetFetchedLyricsWithOffset(): Int

    /** Drops lyrics fetched from providers so they are fetched again, keeping user lyrics, picks and offsets. */
    @Transaction
    suspend fun clearFetchedLyrics(): Int = deleteFetchedLyricsRows() + resetFetchedLyricsWithOffset()

    @Query("SELECT lyricsOffset FROM song WHERE id = :id")
    suspend fun legacyLyricsOffset(id: String): Int?

    @Query("UPDATE lyrics SET offsetMs = :offsetMs WHERE id = :id")
    suspend fun updateLyricsOffset(
        id: String,
        offsetMs: Int,
    ): Int

    @Transaction
    suspend fun saveLyrics(lyrics: LyricsEntity) {
        val offsetMs = lyricsOffset(lyrics.id) ?: legacyLyricsOffset(lyrics.id) ?: lyrics.offsetMs
        val current = cachedLyrics(lyrics.id)
        upsert(
            lyrics.copy(
                offsetMs = offsetMs,
                userLyrics = current?.userLyrics,
                userLyricsDraft = current?.userLyricsDraft,
                stashedUserLyrics = current?.stashedUserLyrics,
                stashedUserLyricsDraft = current?.stashedUserLyricsDraft,
            ),
        )
    }

    /** Sets the active User fork aside so an explicit provider choice can show, keeping it restorable. */
    @Transaction
    suspend fun stashUserLyrics(id: String) {
        val current = cachedLyrics(id) ?: return
        val lyrics = current.userLyrics ?: return
        upsert(
            current.copy(
                userLyrics = null,
                userLyricsDraft = null,
                stashedUserLyrics = lyrics,
                stashedUserLyricsDraft = current.userLyricsDraft,
            ),
        )
    }

    @Transaction
    suspend fun restoreStashedUserLyrics(id: String) {
        val current = cachedLyrics(id) ?: return
        val lyrics = current.stashedUserLyrics ?: return
        upsert(
            current.copy(
                userLyrics = lyrics,
                userLyricsDraft = current.stashedUserLyricsDraft,
                stashedUserLyrics = null,
                stashedUserLyricsDraft = null,
            ),
        )
    }

    @Transaction
    suspend fun setLyricsOffset(
        id: String,
        offsetMs: Int,
    ) {
        if (updateLyricsOffset(id, offsetMs) == 0) {
            upsert(LyricsEntity(id = id, lyrics = "", offsetMs = offsetMs))
        }
    }

    @Transaction
    suspend fun saveUserLyrics(
        id: String,
        lyrics: String?,
        draft: String?,
    ) {
        val current = cachedLyrics(id) ?: LyricsEntity(id = id, lyrics = "", offsetMs = legacyLyricsOffset(id) ?: 0)
        upsert(current.copy(userLyrics = lyrics, userLyricsDraft = draft))
    }

    @Transaction
    @Query("SELECT * FROM cached_audio WHERE songId = :songId")
    suspend fun cachedAudio(songId: String): CachedAudioEntity?

    @Query("SELECT songId, filePath FROM cached_audio WHERE kind = :kind AND songId IN (:songIds)")
    suspend fun cachedAudioCandidates(
        songIds: List<String>,
        kind: String,
    ): List<CachedAudioPath>

    @Query("UPDATE cached_audio SET lastAccessedAt = :timestamp WHERE songId = :songId AND lastAccessedAt < :before")
    suspend fun touchCachedAudio(
        songId: String,
        timestamp: Long,
        before: Long,
    )

    @Query("SELECT songId FROM cached_audio WHERE kind = :kind ORDER BY songId")
    fun cachedAudioIdsByKind(kind: String): Flow<List<String>>

    @Query("SELECT songId FROM cached_audio")
    fun cachedAudioIds(): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM cached_audio ORDER BY cachedAt DESC")
    fun cachedAudio(): Flow<List<CachedAudioEntity>>

    @Transaction
    @Query("SELECT * FROM cached_audio WHERE kind = :kind ORDER BY lastAccessedAt ASC")
    suspend fun cachedAudioByLastAccessed(kind: String): List<CachedAudioEntity>

    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM cached_audio WHERE kind = :kind")
    suspend fun cachedAudioSize(kind: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(setVideoIdEntity: SetVideoIdEntity)

    @Delete
    suspend fun delete(lyrics: LyricsEntity)

    @Upsert
    suspend fun upsert(lyrics: LyricsEntity)

    @Upsert
    suspend fun upsert(format: FormatEntity)

    @Upsert
    suspend fun upsert(cachedAudio: CachedAudioEntity)

    @Upsert
    suspend fun upsert(analysis: SongAnalysisEntity)

    @Query("SELECT songId, bpm, keyName FROM song_analysis WHERE songId IN (:songIds) AND detectorId LIKE '%$SONG_ANALYSIS_KEY_SUFFIX'")
    fun songTempos(songIds: List<String>): Flow<List<SongTempo>>

    @Query("SELECT * FROM song_analysis WHERE songId = :songId AND detectorId LIKE '%$SONG_ANALYSIS_KEY_SUFFIX'")
    suspend fun songAnalysis(songId: String): SongAnalysisEntity?

    @Query("SELECT * FROM song_analysis WHERE songId = :songId AND detectorId LIKE '%$SONG_ANALYSIS_KEY_SUFFIX'")
    fun songAnalysisFlow(songId: String): Flow<SongAnalysisEntity?>

    // Analyses from before the editor's waveform or the current key detector are redone once.
    @Query(
        "SELECT EXISTS(SELECT 1 FROM song_analysis WHERE songId = :songId AND waveform IS NOT NULL " +
            "AND detectorId LIKE '%$SONG_ANALYSIS_KEY_SUFFIX' AND detectorId NOT LIKE '%$TRANSITION_ANALYSIS_SUFFIX')",
    )
    suspend fun hasSongAnalysis(songId: String): Boolean

    @Query("SELECT * FROM mixing_transition WHERE playlistId = :playlistId AND fromSongId = :fromSongId AND toSongId = :toSongId")
    suspend fun mixingTransition(
        playlistId: String,
        fromSongId: String,
        toSongId: String,
    ): MixingTransitionEntity?

    @Query("SELECT * FROM mixing_transition WHERE playlistId = :playlistId")
    fun mixingTransitions(playlistId: String): Flow<List<MixingTransitionEntity>>

    @Upsert
    suspend fun upsert(transition: MixingTransitionEntity)

    @Delete
    suspend fun delete(transition: MixingTransitionEntity)

    @Query("DELETE FROM mixing_transition WHERE playlistId = :playlistId")
    suspend fun deleteMixingTransitions(playlistId: String)

    @Query("UPDATE cached_audio SET lastAccessedAt = :timestamp WHERE songId = :songId")
    suspend fun updateCachedAudioLastAccessed(
        songId: String,
        timestamp: Long,
    )

    @Query("DELETE FROM cached_audio WHERE songId = :songId")
    suspend fun deleteCachedAudio(songId: String)

    @Query("DELETE FROM format WHERE id = :id")
    suspend fun deleteFormat(id: String)
}
