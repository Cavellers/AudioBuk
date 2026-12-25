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
import com.audiobuk.app.data.tts.CachedAudioChunk
import com.audiobuk.app.data.tts.ChapterChunkStore
import com.audiobuk.app.data.tts.ChapterSynthesizer
import com.audiobuk.app.data.tts.ChapterTimeline
import com.audiobuk.app.data.tts.InstalledVoiceFiles
import com.audiobuk.app.data.tts.NarrationChunk
import com.audiobuk.app.data.tts.PronunciationProcessor
import com.audiobuk.app.data.tts.TextChunker
import com.audiobuk.app.data.tts.VoiceModelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AudiobookPlaybackController(
    context: Context,
    private val libraryRepository: LibraryRepository,
    private val chapterSynthesizer: ChapterSynthesizer,
    private val chunkStore: ChapterChunkStore,
    private val voiceModelManager: VoiceModelManager,
    private val shouldStopAfterChapter: () -> Boolean = { false },
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaController: MediaController? = null
    private var positionTickerJob: Job? = null
    private var rollingJob: Job? = null
    private var activeSessionId: Long = 0L
    private var lastPersistedAtMs = 0L

    private var activeBook: BookEntity? = null
    private var activeChapter: ChapterEntity? = null
    private var activeTotalChapters: Int = 0
    private var activeVoice: InstalledVoiceFiles? = null
    private var activeDisplayChunks: List<NarrationChunk> = emptyList()
    private var activeChunks: List<NarrationChunk> = emptyList()
    private var activeTimeline: ChapterTimeline? = null

    private data class PreparedChapterChunks(
        val displayChunks: List<NarrationChunk>,
        val spokenChunks: List<NarrationChunk>,
        val cachedMap: Map<Int, CachedAudioChunk>,
        val timeline: ChapterTimeline,
    )
    private var playlistStartChunkIndex: Int = 0
    private var loadedChunkCount: Int = 0
    private var wantPlaying: Boolean = false

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    init {
        scope.launch {
            voiceModelManager.selectedVoiceId.collect { newVoiceId ->
                val currentVoiceId = activeVoice?.profile?.id ?: return@collect
                val book = activeBook ?: return@collect
                val chapter = activeChapter ?: return@collect
                if (newVoiceId != currentVoiceId && voiceModelManager.resolveInstalledVoice(newVoiceId) != null) {
                    switchActiveSessionVoice(book, chapter, newVoiceId)
                }
            }
        }
    }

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

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncPositionFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncPositionFromController()
            val allChunksLoaded = playlistStartChunkIndex + loadedChunkCount >= activeChunks.size
            _playbackState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING ||
                        (playbackState == Player.STATE_ENDED && !allChunksLoaded && wantPlaying),
                )
            }
            if (playbackState == Player.STATE_ENDED && allChunksLoaded && activeChunks.isNotEmpty()) {
                handleChapterFinished()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            wantPlaying = false
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    isSynthesizingChunk = false,
                    errorMessage = error.message ?: "Audio playback error",
                )
            }
        }
    }

    suspend fun openBookChapter(
        bookId: Long,
        chapterIndex: Int? = null,
        startPositionMs: Long? = null,
        startChunkIndex: Int? = null,
        autoPlay: Boolean = true,
    ): Boolean {
        val voice = voiceModelManager.getActiveInstalledVoice() ?: return false
        val book = libraryRepository.getBook(bookId) ?: return false
        val chapters = libraryRepository.getChapters(bookId)
        if (chapters.isEmpty()) return false

        val targetIndex = (chapterIndex ?: book.currentChapterIndex).coerceIn(0, chapters.lastIndex)
        val targetChapter = chapters[targetIndex]

        val sameActiveChapter = activeBook?.id == bookId &&
            activeChapter?.id == targetChapter.id &&
            activeVoice?.profile?.id == voice.profile.id &&
            (_playbackState.value.isAudioReady || _playbackState.value.isSynthesizingChunk)

        if (sameActiveChapter && startPositionMs == null && startChunkIndex == null) {
            if (autoPlay && !wantPlaying) {
                wantPlaying = true
                mediaController?.play()
            }
            return true
        }

        val resumePos = when {
            startPositionMs != null -> startPositionMs.coerceAtLeast(0L)
            targetIndex == book.currentChapterIndex -> book.currentPositionMs.coerceAtLeast(0L)
            else -> 0L
        }

        val rules = libraryRepository.getEnabledPronunciationRules(book.id)
        val prepared = withContext(Dispatchers.Default) {
            val displayChunks = TextChunker.chunkChapter(targetChapter.title, targetChapter.textContent)
            if (displayChunks.isEmpty()) return@withContext null
            val spokenChunks = PronunciationProcessor.applyToChunks(displayChunks, rules)
            val cachedMap = chunkStore.loadCachedChunks(book.id, voice.profile.id, targetChapter.id)
            val timeline = ChapterTimeline(
                chunks = spokenChunks,
                actualDurationsMs = cachedMap.mapValues { it.value.durationMs },
            )
            PreparedChapterChunks(
                displayChunks = displayChunks,
                spokenChunks = spokenChunks,
                cachedMap = cachedMap,
                timeline = timeline,
            )
        }
        if (prepared == null) {
            _playbackState.update { it.copy(errorMessage = "Chapter has no readable text.") }
            return false
        }
        val resolvedStartChunk: Int
        val resolvedOffsetMs: Long
        if (startChunkIndex != null) {
            resolvedStartChunk = startChunkIndex.coerceIn(0, prepared.spokenChunks.lastIndex)
            resolvedOffsetMs = 0L
        } else {
            val resolved = prepared.timeline.resolvePosition(resumePos)
            resolvedStartChunk = resolved.chunkIndex
            resolvedOffsetMs = resolved.offsetInChunkMs
        }

        startRollingSession(
            book = book,
            chapter = targetChapter,
            totalChapters = chapters.size,
            voice = voice,
            displayChunks = prepared.displayChunks,
            chunks = prepared.spokenChunks,
            timeline = prepared.timeline,
            startChunkIndex = resolvedStartChunk,
            startOffsetInChunkMs = resolvedOffsetMs,
            autoPlay = autoPlay,
            initialCachedMap = prepared.cachedMap,
        )
        return true
    }

    fun switchVoice(voiceModelId: String) {
        if (voiceModelManager.resolveInstalledVoice(voiceModelId) == null) return
        val wasSelected = voiceModelManager.selectedVoiceId.value == voiceModelId
        voiceModelManager.selectVoice(voiceModelId)
        if (wasSelected) {
            val book = activeBook ?: return
            val chapter = activeChapter ?: return
            if (activeVoice?.profile?.id != voiceModelId) {
                switchActiveSessionVoice(book, chapter, voiceModelId)
            }
        }
    }

    fun togglePlayPause() {
        val state = _playbackState.value
        val controller = mediaController
        if (controller != null && state.isAudioReady) {
            if (controller.isPlaying || wantPlaying) {
                wantPlaying = false
                controller.pause()
            } else {
                wantPlaying = true
                val allLoaded = playlistStartChunkIndex + loadedChunkCount >= activeChunks.size
                if (controller.playbackState == Player.STATE_ENDED && allLoaded) {
                    seekTo(0L)
                }
                controller.play()
            }
        }
    }

    fun pause() {
        wantPlaying = false
        mediaController?.pause()
    }

    fun seekTo(chapterPositionMs: Long) {
        val timeline = activeTimeline ?: return
        val book = activeBook ?: return
        val chapter = activeChapter ?: return
        val voice = activeVoice ?: return
        if (activeChunks.isEmpty()) return

        val clampedTarget = chapterPositionMs.coerceIn(0L, timeline.totalDurationMs())
        val resolved = timeline.resolvePosition(clampedTarget)
        val controller = mediaController

        val loadedEndExclusive = playlistStartChunkIndex + loadedChunkCount
        if (controller != null &&
            _playbackState.value.isAudioReady &&
            resolved.chunkIndex in playlistStartChunkIndex until loadedEndExclusive
        ) {
            val windowIndex = resolved.chunkIndex - playlistStartChunkIndex
            controller.seekTo(windowIndex, resolved.offsetInChunkMs)
            _playbackState.update {
                it.copy(
                    currentChunkIndex = resolved.chunkIndex,
                    positionMs = clampedTarget,
                )
            }
            persistCurrentPosition()
        } else {
            val keepPlaying = wantPlaying || _playbackState.value.isPlaying
            scope.launch {
                val cachedMap = withContext(Dispatchers.IO) {
                    chunkStore.loadCachedChunks(book.id, voice.profile.id, chapter.id)
                }
                startRollingSession(
                    book = book,
                    chapter = chapter,
                    totalChapters = activeTotalChapters,
                    voice = voice,
                    displayChunks = activeDisplayChunks,
                    chunks = activeChunks,
                    timeline = timeline,
                    startChunkIndex = resolved.chunkIndex,
                    startOffsetInChunkMs = resolved.offsetInChunkMs,
                    autoPlay = keepPlaying,
                    initialCachedMap = cachedMap,
                )
            }
        }
    }

    fun seekToChunk(chunkIndex: Int) {
        val timeline = activeTimeline ?: return
        val book = activeBook ?: return
        val chapter = activeChapter ?: return
        val voice = activeVoice ?: return
        if (activeChunks.isEmpty()) return

        val clampedIndex = chunkIndex.coerceIn(0, activeChunks.lastIndex)
        val targetMs = timeline.chunkStartOffsetMs(clampedIndex)
        val controller = mediaController
        val loadedEndExclusive = playlistStartChunkIndex + loadedChunkCount

        if (controller != null &&
            _playbackState.value.isAudioReady &&
            clampedIndex in playlistStartChunkIndex until loadedEndExclusive
        ) {
            val windowIndex = clampedIndex - playlistStartChunkIndex
            controller.seekTo(windowIndex, 0L)
            _playbackState.update {
                it.copy(
                    currentChunkIndex = clampedIndex,
                    positionMs = targetMs,
                )
            }
            persistCurrentPosition()
        } else {
            val keepPlaying = wantPlaying || _playbackState.value.isPlaying
            scope.launch {
                val cachedMap = withContext(Dispatchers.IO) {
                    chunkStore.loadCachedChunks(book.id, voice.profile.id, chapter.id)
                }
                startRollingSession(
                    book = book,
                    chapter = chapter,
                    totalChapters = activeTotalChapters,
                    voice = voice,
                    displayChunks = activeDisplayChunks,
                    chunks = activeChunks,
                    timeline = timeline,
                    startChunkIndex = clampedIndex,
                    startOffsetInChunkMs = 0L,
                    autoPlay = keepPlaying,
                    initialCachedMap = cachedMap,
                )
            }
        }
    }

    fun rewind15Seconds() {
        val currentPos = currentChapterPositionMs()
        seekTo(currentPos - AudiobookPlaybackService.SEEK_BACK_MS)
    }

    fun forward30Seconds() {
        val currentPos = currentChapterPositionMs()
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
        val keepPlaying = wantPlaying || state.isPlaying
        scope.launch {
            openBookChapter(
                bookId = bookId,
                chapterIndex = state.chapterIndex - 1,
                startPositionMs = 0L,
                autoPlay = keepPlaying,
            )
        }
    }

    fun skipToNextChapter() {
        val state = _playbackState.value
        val bookId = state.bookId ?: return
        if (!state.hasNextChapter) return
        val keepPlaying = wantPlaying || state.isPlaying
        scope.launch {
            openBookChapter(
                bookId = bookId,
                chapterIndex = state.chapterIndex + 1,
                startPositionMs = 0L,
                autoPlay = keepPlaying,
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

    fun onBookPronunciationsChanged(bookId: Long) {
        scope.launch {
            val wasActiveBook = activeBook?.id == bookId
            val chapter = activeChapter
            val voice = activeVoice
            val keepPlaying = wantPlaying || _playbackState.value.isPlaying
            val resumeChunkIndex = currentChunkIndex()

            if (wasActiveBook) {
                cancelSession()
                mediaController?.pause()
                mediaController?.clearMediaItems()
            }

            chunkStore.deleteBookCache(bookId)
            libraryRepository.clearBookChapterCache(bookId)

            if (wasActiveBook && chapter != null && voice != null) {
                val freshBook = libraryRepository.getBook(bookId) ?: return@launch
                val rules = libraryRepository.getEnabledPronunciationRules(bookId)
                val (displayChunks, spokenChunks) = withContext(Dispatchers.Default) {
                    val base = TextChunker.chunkChapter(chapter.title, chapter.textContent)
                    base to PronunciationProcessor.applyToChunks(base, rules)
                }
                if (spokenChunks.isEmpty()) return@launch

                val timeline = ChapterTimeline(spokenChunks)
                startRollingSession(
                    book = freshBook,
                    chapter = chapter,
                    totalChapters = activeTotalChapters,
                    voice = voice,
                    displayChunks = displayChunks,
                    chunks = spokenChunks,
                    timeline = timeline,
                    startChunkIndex = resumeChunkIndex.coerceIn(0, spokenChunks.lastIndex),
                    startOffsetInChunkMs = 0L,
                    autoPlay = keepPlaying,
                    initialCachedMap = emptyMap(),
                )
            }
        }
    }

    fun stopIfBookMatches(bookId: Long) {
        if (activeBook?.id != bookId && _playbackState.value.bookId != bookId) return
        cancelSession()
        mediaController?.stop()
        mediaController?.clearMediaItems()
        activeBook = null
        activeChapter = null
        activeVoice = null
        activeDisplayChunks = emptyList()
        activeChunks = emptyList()
        activeTimeline = null
        _playbackState.value = PlaybackState()
    }

    private fun switchActiveSessionVoice(
        book: BookEntity,
        chapter: ChapterEntity,
        newVoiceId: String,
    ) {
        val newVoice = voiceModelManager.resolveInstalledVoice(newVoiceId) ?: return
        val keepPlaying = wantPlaying || _playbackState.value.isPlaying
        val targetChunkIndex = currentChunkIndex().coerceIn(0, (activeChunks.size - 1).coerceAtLeast(0))

        scope.launch {
            val freshBook = libraryRepository.getBook(book.id) ?: book
            val rules = libraryRepository.getEnabledPronunciationRules(freshBook.id)
            val prepared = withContext(Dispatchers.Default) {
                val displayChunks = TextChunker.chunkChapter(chapter.title, chapter.textContent)
                if (displayChunks.isEmpty()) return@withContext null
                val spokenChunks = PronunciationProcessor.applyToChunks(displayChunks, rules)
                val cachedMap = chunkStore.loadCachedChunks(freshBook.id, newVoice.profile.id, chapter.id)
                val timeline = ChapterTimeline(
                    chunks = spokenChunks,
                    actualDurationsMs = cachedMap.mapValues { it.value.durationMs },
                )
                PreparedChapterChunks(
                    displayChunks = displayChunks,
                    spokenChunks = spokenChunks,
                    cachedMap = cachedMap,
                    timeline = timeline,
                )
            } ?: return@launch

            startRollingSession(
                book = freshBook,
                chapter = chapter,
                totalChapters = activeTotalChapters,
                voice = newVoice,
                displayChunks = prepared.displayChunks,
                chunks = prepared.spokenChunks,
                timeline = prepared.timeline,
                startChunkIndex = targetChunkIndex.coerceIn(0, prepared.spokenChunks.lastIndex),
                startOffsetInChunkMs = 0L,
                autoPlay = keepPlaying,
                initialCachedMap = prepared.cachedMap,
            )
        }
    }

    private suspend fun startRollingSession(
        book: BookEntity,
        chapter: ChapterEntity,
        totalChapters: Int,
        voice: InstalledVoiceFiles,
        displayChunks: List<NarrationChunk>,
        chunks: List<NarrationChunk>,
        timeline: ChapterTimeline,
        startChunkIndex: Int,
        startOffsetInChunkMs: Long,
        autoPlay: Boolean,
        initialCachedMap: Map<Int, CachedAudioChunk> = emptyMap(),
    ) {
        cancelSession()
        val sessionId = ++activeSessionId

        activeBook = book
        activeChapter = chapter
        activeTotalChapters = totalChapters
        activeVoice = voice
        activeDisplayChunks = displayChunks
        activeChunks = chunks
        activeTimeline = timeline
        playlistStartChunkIndex = startChunkIndex
        loadedChunkCount = 0
        wantPlaying = autoPlay

        val normalizedSpeed = PlaybackSpeedConfig.normalize(book.playbackSpeed)
        val initialPositionMs = timeline.toChapterPositionMs(startChunkIndex, startOffsetInChunkMs)
        val cachedChunkIndices = initialCachedMap.keys.toMutableSet()

        mediaController?.pause()
        mediaController?.clearMediaItems()

        _playbackState.value = PlaybackState(
            bookId = book.id,
            bookTitle = book.title,
            bookAuthor = book.author,
            coverPath = book.coverPath,
            chapterId = chapter.id,
            chapterIndex = chapter.chapterIndex,
            totalChapters = totalChapters,
            chapterTitle = chapter.title,
            activeVoiceId = voice.profile.id,
            activeVoiceName = voice.profile.displayName,
            isPlaying = false,
            isBuffering = true,
            isSynthesizingChunk = true,
            isAudioReady = false,
            currentChunkIndex = startChunkIndex,
            totalChunks = chunks.size,
            cachedChunkCount = cachedChunkIndices.size,
            displayChunks = displayChunks,
            positionMs = initialPositionMs,
            durationMs = timeline.totalDurationMs(),
            playbackSpeed = normalizedSpeed,
            errorMessage = null,
        )

        libraryRepository.updatePlaybackProgress(book.id, chapter.chapterIndex, initialPositionMs)

        rollingJob = scope.launch {
            try {
                val controllerDeferred = async { awaitController() }
                val firstChunk = chapterSynthesizer.synthesizeChunk(
                    bookId = book.id,
                    chapterId = chapter.id,
                    chunkIndex = startChunkIndex,
                    chunk = chunks[startChunkIndex],
                    voiceId = voice.profile.id,
                )
                if (sessionId != activeSessionId) return@launch

                val controller = controllerDeferred.await()
                if (sessionId != activeSessionId) return@launch

                cachedChunkIndices.add(startChunkIndex)
                timeline.updateChunkDuration(startChunkIndex, firstChunk.durationMs)
                val firstOffset = startOffsetInChunkMs.coerceIn(0L, firstChunk.durationMs)
                val firstMediaItem = buildMediaItem(book, chapter, firstChunk.file, startChunkIndex)

                controller.setMediaItem(firstMediaItem, firstOffset)
                controller.playbackParameters = PlaybackParameters(normalizedSpeed, 1.0f)
                controller.prepare()
                loadedChunkCount = 1

                if (wantPlaying) {
                    controller.play()
                }

                _playbackState.update {
                    it.copy(
                        isAudioReady = true,
                        isSynthesizingChunk = false,
                        isBuffering = false,
                        isPlaying = wantPlaying,
                        cachedChunkCount = cachedChunkIndices.size,
                        positionMs = timeline.toChapterPositionMs(startChunkIndex, firstOffset),
                        durationMs = timeline.totalDurationMs(),
                    )
                }

                for (nextIndex in (startChunkIndex + 1) until chunks.size) {
                    while (isActive && sessionId == activeSessionId && !wantPlaying) {
                        val ahead = nextIndex - currentChunkIndex()
                        if (ahead < PAUSED_PREFETCH_CHUNKS) break
                        delay(PAUSED_WAIT_POLL_MS)
                    }
                    if (!isActive || sessionId != activeSessionId) return@launch

                    val synthesized = chapterSynthesizer.synthesizeChunk(
                        bookId = book.id,
                        chapterId = chapter.id,
                        chunkIndex = nextIndex,
                        chunk = chunks[nextIndex],
                        voiceId = voice.profile.id,
                    )
                    if (!isActive || sessionId != activeSessionId) return@launch

                    cachedChunkIndices.add(nextIndex)
                    timeline.updateChunkDuration(nextIndex, synthesized.durationMs)
                    val nextItem = buildMediaItem(book, chapter, synthesized.file, nextIndex)
                    val appendWindowIndex = loadedChunkCount
                    controller.addMediaItem(nextItem)
                    loadedChunkCount++

                    if (wantPlaying && controller.playbackState == Player.STATE_ENDED) {
                        controller.seekTo(appendWindowIndex, 0L)
                        controller.prepare()
                        controller.play()
                    }

                    _playbackState.update {
                        it.copy(
                            cachedChunkCount = cachedChunkIndices.size,
                            durationMs = timeline.totalDurationMs(),
                        )
                    }
                }

                val fullyCached = sessionId == activeSessionId &&
                    cachedChunkIndices.size >= chunks.size &&
                    withContext(Dispatchers.IO) {
                        chunkStore.isChapterFullyCached(book.id, voice.profile.id, chapter.id, chunks.size)
                    }
                if (fullyCached) {
                    libraryRepository.updateChapterCacheState(
                        chapterId = chapter.id,
                        status = ChapterCacheStatus.CACHED,
                        audioFilePath = chunkStore.chapterDir(book.id, voice.profile.id, chapter.id).absolutePath,
                        cachedVoiceId = voice.profile.id,
                        durationMs = timeline.totalDurationMs(),
                        error = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionId == activeSessionId) {
                    wantPlaying = false
                    _playbackState.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            isSynthesizingChunk = false,
                            errorMessage = error.message ?: "Failed to synthesize chapter audio",
                        )
                    }
                }
            }
        }
    }

    private fun cancelSession() {
        rollingJob?.cancel()
        rollingJob = null
        stopPositionTicker()
    }

    private fun handleChapterFinished() {
        val state = _playbackState.value
        val bookId = state.bookId ?: return
        if (shouldStopAfterChapter()) {
            wantPlaying = false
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
                    wantPlaying = false
                    _playbackState.update { it.copy(isPlaying = false) }
                }
            }
        } else {
            wantPlaying = false
            persistCurrentPosition()
        }
    }

    private fun currentChunkIndex(): Int {
        val controller = mediaController ?: return _playbackState.value.currentChunkIndex
        if (activeChunks.isEmpty() || loadedChunkCount <= 0) return _playbackState.value.currentChunkIndex
        val windowIdx = controller.currentMediaItemIndex.coerceIn(0, loadedChunkCount - 1)
        return (playlistStartChunkIndex + windowIdx).coerceIn(0, activeChunks.lastIndex)
    }

    private fun currentChapterPositionMs(): Long {
        val timeline = activeTimeline ?: return _playbackState.value.positionMs
        val controller = mediaController ?: return _playbackState.value.positionMs
        if (!_playbackState.value.isAudioReady || loadedChunkCount <= 0) return _playbackState.value.positionMs
        val chunkIdx = currentChunkIndex()
        val offsetInChunk = controller.currentPosition.coerceAtLeast(0L)
        return timeline.toChapterPositionMs(chunkIdx, offsetInChunk)
    }

    private fun syncPositionFromController() {
        val controller = mediaController ?: return
        val timeline = activeTimeline ?: return
        if (!_playbackState.value.isAudioReady || loadedChunkCount <= 0) return
        val chunkIdx = currentChunkIndex()
        val chapterPos = currentChapterPositionMs()
        _playbackState.update {
            it.copy(
                currentChunkIndex = chunkIdx,
                positionMs = chapterPos,
                durationMs = timeline.totalDurationMs(),
                isPlaying = controller.isPlaying,
            )
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            while (isActive) {
                syncPositionFromController()
                val now = System.currentTimeMillis()
                if (now - lastPersistedAtMs >= PERSIST_INTERVAL_MS) {
                    persistCurrentPosition()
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
        val position = currentChapterPositionMs()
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
        chunkIndex: Int,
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
            .setMediaId("${book.id}:${chapter.id}:$chunkIndex")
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
        private const val PAUSED_PREFETCH_CHUNKS = 3
        private const val PAUSED_WAIT_POLL_MS = 300L
    }
}
