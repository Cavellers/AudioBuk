package com.audiobuk.app.data.tts

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.audiobuk.app.data.model.ChapterCacheStatus
import com.audiobuk.app.data.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ChapterCacheScheduler(
    context: Context,
    private val libraryRepository: LibraryRepository,
    private val voiceModelManager: VoiceModelManager,
    private val chunkStore: ChapterChunkStore,
) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val cacheRootDir = File(appContext.filesDir, "audio_cache")

    suspend fun enqueueChapter(bookId: Long, chapterId: Long, voiceId: String? = null) {
        val resolvedVoiceId = voiceId ?: voiceModelManager.getActiveInstalledVoice()?.profile?.id ?: return
        libraryRepository.updateChapterCacheStatus(
            chapterId = chapterId,
            status = ChapterCacheStatus.QUEUED,
            error = null,
        )

        val request = OneTimeWorkRequestBuilder<ChapterCacheWorker>()
            .setInputData(
                workDataOf(
                    ChapterCacheWorker.KEY_BOOK_ID to bookId,
                    ChapterCacheWorker.KEY_CHAPTER_ID to chapterId,
                    ChapterCacheWorker.KEY_VOICE_ID to resolvedVoiceId,
                )
            )
            .addTag(TAG_ALL_TTS)
            .addTag(bookTag(bookId))
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_QUEUE_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    suspend fun enqueueBook(bookId: Long, voiceId: String? = null) {
        val resolvedVoiceId = voiceId ?: voiceModelManager.getActiveInstalledVoice()?.profile?.id ?: return
        val chapters = libraryRepository.getChapters(bookId)
        val pending = chapters.filter { chapter ->
            val expectedChunks = TextChunker.chunkChapter(chapter.title, chapter.textContent).size
            !chunkStore.isChapterFullyCached(bookId, resolvedVoiceId, chapter.id, expectedChunks)
        }
        if (pending.isEmpty()) return

        pending.forEach { chapter ->
            if (chapter.cacheStatus != ChapterCacheStatus.GENERATING) {
                libraryRepository.updateChapterCacheStatus(
                    chapterId = chapter.id,
                    status = ChapterCacheStatus.QUEUED,
                    error = null,
                )
            }
        }

        val request = OneTimeWorkRequestBuilder<ChapterCacheWorker>()
            .setInputData(
                workDataOf(
                    ChapterCacheWorker.KEY_BOOK_ID to bookId,
                    ChapterCacheWorker.KEY_VOICE_ID to resolvedVoiceId,
                )
            )
            .addTag(TAG_ALL_TTS)
            .addTag(bookTag(bookId))
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_QUEUE_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    suspend fun cancelBookCaching(bookId: Long) {
        workManager.cancelAllWorkByTag(bookTag(bookId))
        libraryRepository.resetPendingCacheStatuses(bookId)
    }

    suspend fun clearAllAudioCache() = withContext(Dispatchers.IO) {
        workManager.cancelAllWorkByTag(TAG_ALL_TTS)
        cacheRootDir.deleteRecursively()
        libraryRepository.clearAllChapterCache()
    }

    suspend fun computeCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        if (!cacheRootDir.exists()) return@withContext 0L
        cacheRootDir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    private fun bookTag(bookId: Long): String = "audiobuk_tts_book_$bookId"

    companion object {
        private const val UNIQUE_QUEUE_NAME = "audiobuk_chapter_cache_queue"
        private const val TAG_ALL_TTS = "audiobuk_tts_work"
    }
}
