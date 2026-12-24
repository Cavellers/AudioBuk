package com.audiobuk.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    fun observeChaptersForBook(bookId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :chapterId")
    suspend fun getChapterById(chapterId: Long): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query(
        "UPDATE chapters SET cacheStatus = :status, audioFilePath = :audioFilePath, cachedVoiceId = :cachedVoiceId, durationMs = :durationMs, cacheError = :error WHERE id = :chapterId"
    )
    suspend fun updateCacheState(
        chapterId: Long,
        status: ChapterCacheStatus,
        audioFilePath: String?,
        cachedVoiceId: String?,
        durationMs: Long,
        error: String?,
    )

    @Query(
        "UPDATE chapters SET cacheStatus = :status, cacheError = :error WHERE id = :chapterId"
    )
    suspend fun updateCacheStatus(
        chapterId: Long,
        status: ChapterCacheStatus,
        error: String? = null,
    )

    @Query(
        "UPDATE chapters SET cacheStatus = 'NOT_CACHED', cacheError = NULL WHERE bookId = :bookId AND cacheStatus IN ('QUEUED', 'GENERATING')"
    )
    suspend fun resetPendingStatusesForBook(bookId: Long)

    @Query(
        "UPDATE chapters SET cacheStatus = 'NOT_CACHED', audioFilePath = NULL, cachedVoiceId = NULL, durationMs = 0, cacheError = NULL WHERE bookId = :bookId"
    )
    suspend fun clearBookCacheStates(bookId: Long)

    @Query(
        "UPDATE chapters SET cacheStatus = 'NOT_CACHED', audioFilePath = NULL, cachedVoiceId = NULL, durationMs = 0, cacheError = NULL"
    )
    suspend fun clearAllCacheStates()
}
