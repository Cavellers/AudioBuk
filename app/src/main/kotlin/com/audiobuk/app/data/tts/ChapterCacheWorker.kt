package com.audiobuk.app.data.tts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.audiobuk.app.AudioBukApplication
import com.audiobuk.app.R
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import kotlinx.coroutines.CancellationException

class ChapterCacheWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        val bookId = inputData.getLong(KEY_BOOK_ID, -1L)
        if (bookId <= 0L) return Result.failure()

        val specificChapterId = inputData.getLong(KEY_CHAPTER_ID, -1L)
        val requestedVoiceId = inputData.getString(KEY_VOICE_ID)
        val container = (applicationContext as AudioBukApplication).container
        val repository = container.libraryRepository
        val synthesizer = container.chapterSynthesizer
        val activeVoice = requestedVoiceId?.let { container.voiceModelManager.resolveInstalledVoice(it) }
            ?: container.voiceModelManager.getActiveInstalledVoice()
            ?: return Result.failure()

        val book = repository.getBook(bookId) ?: return Result.failure()
        val pronunciationRules = repository.getEnabledPronunciationRules(bookId)
        val chaptersToSynthesize = resolveTargetChapters(
            bookId = bookId,
            voiceId = activeVoice.profile.id,
            currentChapterIndex = book.currentChapterIndex,
            specificChapterId = specificChapterId,
            allChapters = repository.getChapters(bookId),
            chunkStore = container.chapterChunkStore,
        )
        if (chaptersToSynthesize.isEmpty()) return Result.success()

        ensureNotificationChannel()

        var anyFailure = false
        for ((index, chapter) in chaptersToSynthesize.withIndex()) {
            val chapterLabel = "${book.title} — ${chapter.title}"
            val progressHeader = if (chaptersToSynthesize.size > 1) {
                "Caching chapter ${index + 1} of ${chaptersToSynthesize.size}"
            } else {
                "Caching chapter audio"
            }

            runCatching {
                setForeground(
                    createForegroundInfo(
                        title = progressHeader,
                        content = chapterLabel,
                        progress = 0,
                        max = 100,
                    )
                )
            }

            repository.updateChapterCacheStatus(
                chapterId = chapter.id,
                status = ChapterCacheStatus.GENERATING,
                error = null,
            )

            try {
                val spokenTitle = PronunciationProcessor.apply(chapter.title, pronunciationRules)
                val spokenBody = PronunciationProcessor.apply(chapter.textContent, pronunciationRules)
                val result = synthesizer.synthesizeChapter(
                    bookId = bookId,
                    chapterId = chapter.id,
                    chapterTitle = spokenTitle,
                    textContent = spokenBody,
                    voiceId = activeVoice.profile.id,
                ) { completed, total ->
                    val pct = if (total > 0) ((completed * 100) / total).coerceIn(0, 100) else 0
                    runCatching {
                        setForeground(
                            createForegroundInfo(
                                title = progressHeader,
                                content = "$chapterLabel ($pct%)",
                                progress = pct,
                                max = 100,
                            )
                        )
                    }
                }

                repository.updateChapterCacheState(
                    chapterId = chapter.id,
                    status = ChapterCacheStatus.CACHED,
                    audioFilePath = result.audioDirectoryPath,
                    cachedVoiceId = result.voiceModelId,
                    durationMs = result.durationMs,
                    error = null,
                )
            } catch (cancelled: CancellationException) {
                repository.updateChapterCacheStatus(
                    chapterId = chapter.id,
                    status = ChapterCacheStatus.NOT_CACHED,
                    error = null,
                )
                throw cancelled
            } catch (error: Exception) {
                anyFailure = true
                repository.updateChapterCacheStatus(
                    chapterId = chapter.id,
                    status = ChapterCacheStatus.FAILED,
                    error = error.message ?: "Synthesis failed",
                )
            }
        }

        return if (anyFailure) Result.failure() else Result.success()
    }

    private fun resolveTargetChapters(
        bookId: Long,
        voiceId: String,
        currentChapterIndex: Int,
        specificChapterId: Long,
        allChapters: List<ChapterEntity>,
        chunkStore: ChapterChunkStore,
    ): List<ChapterEntity> {
        if (specificChapterId > 0L) {
            return allChapters.filter { it.id == specificChapterId && it.bookId == bookId }
        }

        val uncached = allChapters.filter { chapter ->
            val expectedChunks = TextChunker.chunkChapter(chapter.title, chapter.textContent).size
            !chunkStore.isChapterFullyCached(bookId, voiceId, chapter.id, expectedChunks)
        }

        val fromCurrent = uncached.filter { it.chapterIndex >= currentChapterIndex }
        val beforeCurrent = uncached.filter { it.chapterIndex < currentChapterIndex }
        return fromCurrent + beforeCurrent
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Chapter Audio Caching",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows progress while generating offline audiobook chapters"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun createForegroundInfo(
        title: String,
        content: String,
        progress: Int,
        max: Int,
    ): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, progress == 0)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_BOOK_ID = "book_id"
        const val KEY_CHAPTER_ID = "chapter_id"
        const val KEY_VOICE_ID = "voice_id"
        private const val CHANNEL_ID = "audiobuk_chapter_synthesis"
        private const val NOTIFICATION_ID = 2001
    }
}
