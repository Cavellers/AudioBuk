package com.audiobuk.app.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.VoiceModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AudiobookPlaybackController(
    context: Context,
    private val libraryRepository: LibraryRepository,
    private val chapterCacheScheduler: ChapterCacheScheduler,
    private val voiceModelManager: VoiceModelManager,
    private val shouldStopAfterChapter: () -> Boolean = { false },
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaController: MediaController? = null
    private var positionTickerJob: Job? = null
    private var lastPersistedAtMs = 0L

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startPositionTicker()
            } else {
                stopPositionTicker()
                persistCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val controller = mediaController ?: return
            val duration = controller.duration.takeIf { it > 0L } ?: _playbackState.value.durationMs
            _playbackState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = duration,
                    positionMs = controller.currentPosition.coerceAtLeast(0L),
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                handleChapterFinished()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = error.message ?: "Audio playback error",
                )
            }
        }
    }

    suspend fun openBookChapter(
        bookId: Long,
        chapterIndex: Int? = null,
        startPositionMs: Long? = null,
        autoPlay: Boolean = true,
    ): Boolean {
        val book = libraryRepository.getBook(bookId) ?: return false
        val chapters = libraryRepository.getChapters(bookId)
        if (chapters.isEmpty()) return false

        val targetIndex = (chapterIndex ?: book.currentChapterIndex).coerceIn(0, chapters.lastIndex)
        val targetChapter = chapters[targetIndex]

        val isSameBookAndChapter = _playbackState.value.bookId == bookId &&
            _playbackState.value.chapterId == targetChapter.id &&
            _playbackState.value.isAudioReady

        if (isSameBookAndChapter && startPositionMs == null) {
            if (autoPlay && mediaController?.isPlaying == false) {
                mediaController?.play()
            }
            return true
        }

        val audioFile = targetChapter.audioFilePath?.let(::File)?.takeIf {
            targetChapter.cacheStatus == ChapterCacheStatus.CACHED && it.exists() && it.length() > 0L
        }

        if (audioFile == null) {
            if (chapterIndex != null && chapterIndex != book.currentChapterIndex) {
                libraryRepository.updatePlaybackProgress(bookId, targetIndex, 0L)
            }
            return false
        }

        val resumePos = when {
            startPositionMs != null -> startPositionMs.coerceAtLeast(0L)
            targetIndex == book.currentChapterIndex -> book.currentPositionMs.coerceAtLeast(0L)
            else -> 0L
        }
        val normalizedSpeed = PlaybackSpeedConfig.normalize(book.playbackSpeed)

        val controller = awaitController()
        val mediaItem = buildMediaItem(book, targetChapter, audioFile)

        controller.setMediaItem(mediaItem, resumePos)
        controller.playbackParameters = PlaybackParameters(normalizedSpeed, 1.0f)
        controller.prepare()
        if (autoPlay) {
            controller.play()
        }

        _playbackState.value = PlaybackState(
            bookId = book.id,
            bookTitle = book.title,
            bookAuthor = book.author,
            coverPath = book.coverPath,
            chapterId = targetChapter.id,
            chapterIndex = targetIndex,
            totalChapters = chapters.size,
            chapterTitle = targetChapter.title,
            isPlaying = autoPlay,
            isBuffering = true,
            isAudioReady = true,
            positionMs = resumePos,
            durationMs = targetChapter.durationMs,
            playbackSpeed = normalizedSpeed,
            errorMessage = null,
        )

        libraryRepository.updatePlaybackProgress(book.id, targetIndex, resumePos)
        precacheNextChapterIfPossible(book.id, chapters, targetIndex)
        return true
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (!_playbackState.value.isAudioReady) return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            controller.play()
        }
    }

    fun pause() {
        mediaController?.pause()
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        if (!_playbackState.value.isAudioReady) return
        val maxDuration = controller.duration.takeIf { it > 0L } ?: _playbackState.value.durationMs
        val clamped = if (maxDuration > 0L) positionMs.coerceIn(0L, maxDuration) else positionMs.coerceAtLeast(0L)
        controller.seekTo(clamped)
        _playbackState.update { it.copy(positionMs = clamped) }
        persistCurrentPosition()
    }

    fun rewind15Seconds() {
        val currentPos = mediaController?.currentPosition ?: _playbackState.value.positionMs
        seekTo(currentPos - AudiobookPlaybackService.SEEK_BACK_MS)
    }

    fun forward30Seconds() {
        val currentPos = mediaController?.currentPosition ?: _playbackState.value.positionMs
        seekTo(currentPos + AudiobookPlaybackService.SEEK_FORWARD_MS)
    }

    fun skipToPreviousChapter() {
        val state = _playbackState.value
        val bookId = state.bookId ?: return
        if (state.positionMs > PREVIOUS_CHAPTER_RESTART_THRESHOLD_MS) {
            seekTo(0L)
            return
        }
        if (!state.hasPreviousChapter) return
        scope.launch {
            openBookChapter(
                bookId = bookId,
                chapterIndex = state.chapterIndex - 1,
                startPositionMs = 0L,
                autoPlay = state.isPlaying,
            )
        }
    }

    fun skipToNextChapter() {
        val state = _playbackState.value
        val bookId = state.bookId ?: return
        if (!state.hasNextChapter) return
        scope.launch {
            openBookChapter(
                bookId = bookId,
                chapterIndex = state.chapterIndex + 1,
                startPositionMs = 0L,
                autoPlay = state.isPlaying,
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val normalized = PlaybackSpeedConfig.normalize(speed)
        mediaController?.playbackParameters = PlaybackParameters(normalized, 1.0f)
        _playbackState.update { it.copy(playbackSpeed = normalized) }

        val bookId = _playbackState.value.bookId ?: return
        scope.launch {
            libraryRepository.updatePlaybackSpeed(bookId, normalized)
        }
    }

    fun clearError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    fun stopIfBookMatches(bookId: Long) {
        if (_playbackState.value.bookId != bookId) return
        stopPositionTicker()
        mediaController?.stop()
        mediaController?.clearMediaItems()
        _playbackState.value = PlaybackState()
    }

    private fun handleChapterFinished() {
        val state = _playbackState.value
        val bookId = state.bookId ?: return
        if (shouldStopAfterChapter()) {
            mediaController?.pause()
            _playbackState.update { it.copy(isPlaying = false) }
            persistCurrentPosition()
            return
        }
        if (state.hasNextChapter) {
            scope.launch {
                val startedNext = openBookChapter(
                    bookId = bookId,
                    chapterIndex = state.chapterIndex + 1,
                    startPositionMs = 0L,
                    autoPlay = true,
                )
                if (!startedNext) {
                    _playbackState.update { it.copy(isPlaying = false) }
                }
            }
        } else {
            persistCurrentPosition()
        }
    }

    private fun precacheNextChapterIfPossible(
        bookId: Long,
        chapters: List<ChapterEntity>,
        currentIndex: Int,
    ) {
        val nextChapter = chapters.getOrNull(currentIndex + 1) ?: return
        if (nextChapter.cacheStatus != ChapterCacheStatus.NOT_CACHED) return
        if (voiceModelManager.getActiveInstalledVoice() == null) return

        scope.launch {
            chapterCacheScheduler.enqueueChapter(bookId, nextChapter.id)
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L } ?: _playbackState.value.durationMs
                    _playbackState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = controller.isPlaying,
                        )
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastPersistedAtMs >= PERSIST_INTERVAL_MS) {
                        persistCurrentPosition()
                    }
                }
                delay(POSITION_POLL_MS)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun persistCurrentPosition() {
        val state = _playbackState.value
        val bookId = state.bookId ?: return
        if (!state.isAudioReady) return
        val position = mediaController?.currentPosition?.coerceAtLeast(0L) ?: state.positionMs
        lastPersistedAtMs = System.currentTimeMillis()
        scope.launch {
            libraryRepository.updatePlaybackProgress(
                bookId = bookId,
                chapterIndex = state.chapterIndex,
                positionMs = position,
            )
        }
    }

    private fun buildMediaItem(
        book: BookEntity,
        chapter: ChapterEntity,
        audioFile: File,
    ): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(chapter.title)
            .setAlbumTitle(book.title)
            .setArtist(book.author.ifBlank { book.title })

        book.coverPath?.let { path ->
            val coverFile = File(path)
            if (coverFile.exists()) {
                metadataBuilder.setArtworkUri(Uri.fromFile(coverFile))
            }
        }

        return MediaItem.Builder()
            .setMediaId("${book.id}:${chapter.id}")
            .setUri(Uri.fromFile(audioFile))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private suspend fun awaitController(): MediaController {
        val existing = mediaController
        if (existing != null && existing.isConnected) return existing

        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, AudiobookPlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, sessionToken).buildAsync()

        val connected = suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    try {
                        val controller = future.get()
                        if (continuation.isActive) {
                            continuation.resume(controller)
                        } else {
                            MediaController.releaseFuture(future)
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }
                },
                ContextCompat.getMainExecutor(appContext),
            )
            continuation.invokeOnCancellation {
                MediaController.releaseFuture(future)
            }
        }

        connected.addListener(playerListener)
        mediaController = connected
        return connected
    }

    companion object {
        private const val POSITION_POLL_MS = 500L
        private const val PERSIST_INTERVAL_MS = 3_000L
        private const val PREVIOUS_CHAPTER_RESTART_THRESHOLD_MS = 5_000L
    }
}
