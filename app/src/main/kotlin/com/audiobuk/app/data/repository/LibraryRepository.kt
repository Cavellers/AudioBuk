package com.audiobuk.app.data.repository

import androidx.room.withTransaction
import com.audiobuk.app.data.local.AudioBukDatabase
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun observeBooks(): Flow<List<BookEntity>>
    fun observeBook(bookId: Long): Flow<BookEntity?>
    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>>
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>>
    fun observePronunciationRules(bookId: Long): Flow<List<PronunciationRuleEntity>>

    suspend fun getBook(bookId: Long): BookEntity?
    suspend fun getChapters(bookId: Long): List<ChapterEntity>
    suspend fun getChapter(chapterId: Long): ChapterEntity?
    suspend fun getEnabledPronunciationRules(bookId: Long): List<PronunciationRuleEntity>
    suspend fun insertBookWithChapters(book: BookEntity, chapters: List<ChapterEntity>): Long
    suspend fun updatePlaybackProgress(bookId: Long, chapterIndex: Int, positionMs: Long)
    suspend fun updatePlaybackSpeed(bookId: Long, speed: Float)
    suspend fun updateChapterCacheState(
        chapterId: Long,
        status: ChapterCacheStatus,
        audioFilePath: String?,
        cachedVoiceId: String?,
        durationMs: Long,
        error: String?,
    )
    suspend fun updateChapterCacheStatus(
        chapterId: Long,
        status: ChapterCacheStatus,
        error: String? = null,
    )
    suspend fun resetPendingCacheStatuses(bookId: Long)
    suspend fun clearBookChapterCache(bookId: Long)
    suspend fun clearAllChapterCache()
    suspend fun upsertPronunciationRule(rule: PronunciationRuleEntity): Long
    suspend fun setPronunciationRuleEnabled(ruleId: Long, enabled: Boolean)
    suspend fun deletePronunciationRule(ruleId: Long)
    suspend fun addBookmark(bookmark: BookmarkEntity): Long
    suspend fun deleteBookmark(bookmarkId: Long)
    suspend fun deleteBook(bookId: Long)
}

class RoomLibraryRepository(
    private val database: AudioBukDatabase,
) : LibraryRepository {
    private val bookDao = database.bookDao()
    private val chapterDao = database.chapterDao()
    private val bookmarkDao = database.bookmarkDao()
    private val pronunciationDao = database.pronunciationDao()

    override fun observeBooks(): Flow<List<BookEntity>> = bookDao.observeAllBooks()

    override fun observeBook(bookId: Long): Flow<BookEntity?> = bookDao.observeBook(bookId)

    override fun observeChapters(bookId: Long): Flow<List<ChapterEntity>> =
        chapterDao.observeChaptersForBook(bookId)

    override fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>> =
        bookmarkDao.observeBookmarksForBook(bookId)

    override fun observePronunciationRules(bookId: Long): Flow<List<PronunciationRuleEntity>> =
        pronunciationDao.observeRulesForBook(bookId)

    override suspend fun getBook(bookId: Long): BookEntity? = bookDao.getBookById(bookId)

    override suspend fun getChapters(bookId: Long): List<ChapterEntity> =
        chapterDao.getChaptersForBook(bookId)

    override suspend fun getChapter(chapterId: Long): ChapterEntity? =
        chapterDao.getChapterById(chapterId)

    override suspend fun getEnabledPronunciationRules(bookId: Long): List<PronunciationRuleEntity> =
        pronunciationDao.getEnabledRulesForBook(bookId)

    override suspend fun insertBookWithChapters(
        book: BookEntity,
        chapters: List<ChapterEntity>,
    ): Long = database.withTransaction {
        val bookId = bookDao.insertBook(book.copy(totalChapters = chapters.size))
        val attached = chapters.mapIndexed { index, chapter ->
            chapter.copy(bookId = bookId, chapterIndex = index)
        }
        chapterDao.insertChapters(attached)
        bookId
    }

    override suspend fun updatePlaybackProgress(
        bookId: Long,
        chapterIndex: Int,
        positionMs: Long,
    ) {
        bookDao.updatePlaybackProgress(
            bookId = bookId,
            chapterIndex = chapterIndex,
            positionMs = positionMs,
            playedAtEpochMs = System.currentTimeMillis(),
        )
    }

    override suspend fun updatePlaybackSpeed(bookId: Long, speed: Float) {
        bookDao.updatePlaybackSpeed(bookId = bookId, speed = speed)
    }

    override suspend fun updateChapterCacheState(
        chapterId: Long,
        status: ChapterCacheStatus,
        audioFilePath: String?,
        cachedVoiceId: String?,
        durationMs: Long,
        error: String?,
    ) {
        chapterDao.updateCacheState(
            chapterId = chapterId,
            status = status,
            audioFilePath = audioFilePath,
            cachedVoiceId = cachedVoiceId,
            durationMs = durationMs,
            error = error,
        )
    }

    override suspend fun updateChapterCacheStatus(
        chapterId: Long,
        status: ChapterCacheStatus,
        error: String?,
    ) {
        chapterDao.updateCacheStatus(
            chapterId = chapterId,
            status = status,
            error = error,
        )
    }

    override suspend fun resetPendingCacheStatuses(bookId: Long) {
        chapterDao.resetPendingStatusesForBook(bookId)
    }

    override suspend fun clearBookChapterCache(bookId: Long) {
        chapterDao.clearBookCacheStates(bookId)
    }

    override suspend fun clearAllChapterCache() {
        chapterDao.clearAllCacheStates()
    }

    override suspend fun upsertPronunciationRule(rule: PronunciationRuleEntity): Long =
        pronunciationDao.upsertRule(rule)

    override suspend fun setPronunciationRuleEnabled(ruleId: Long, enabled: Boolean) {
        pronunciationDao.setRuleEnabled(ruleId, enabled)
    }

    override suspend fun deletePronunciationRule(ruleId: Long) {
        pronunciationDao.deleteRuleById(ruleId)
    }

    override suspend fun addBookmark(bookmark: BookmarkEntity): Long =
        bookmarkDao.insertBookmark(bookmark)

    override suspend fun deleteBookmark(bookmarkId: Long) {
        bookmarkDao.deleteBookmarkById(bookmarkId)
    }

    override suspend fun deleteBook(bookId: Long) {
        bookDao.deleteBookById(bookId)
    }
}
