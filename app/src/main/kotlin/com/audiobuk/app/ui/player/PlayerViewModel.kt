package com.audiobuk.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.playback.AudiobookPlaybackController
import com.audiobuk.app.playback.PlaybackState
import com.audiobuk.app.playback.SleepTimerManager
import com.audiobuk.app.playback.SleepTimerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlayerUiState(
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val selectedChapterIndex: Int = 0,
    val isCurrentChapterActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerState: SleepTimerState = SleepTimerState.Off,
    val errorMessage: String? = null,
    val showVoiceRequiredDialog: Boolean = false,
    val isLoading: Boolean = true,
) {
    val currentChapter: ChapterEntity?
        get() = chapters.getOrNull(selectedChapterIndex)

    val hasPreviousChapter: Boolean
        get() = selectedChapterIndex > 0

    val hasNextChapter: Boolean
        get() = chapters.isNotEmpty() && selectedChapterIndex + 1 < chapters.size
}

class PlayerViewModel(
    private val bookId: Long,
    private val initialChapterIndex: Int?,
    private val libraryRepository: LibraryRepository,
    private val playbackController: AudiobookPlaybackController,
    private val chapterCacheScheduler: ChapterCacheScheduler,
    private val voiceModelManager: VoiceModelManager,
    private val sleepTimerManager: SleepTimerManager,
) : ViewModel() {
    private val selectedChapterOverride = MutableStateFlow(initialChapterIndex)
    private val showVoiceRequiredDialog = MutableStateFlow(false)
    private var autoPlayWhenCachedChapterId: Long? = null

    val uiState: StateFlow<PlayerUiState> =
        combine(
            libraryRepository.observeBook(bookId),
            libraryRepository.observeChapters(bookId),
            playbackController.playbackState,
            combine(selectedChapterOverride, showVoiceRequiredDialog, sleepTimerManager.state, ::Triple),
        ) { book, chapters, playback, controls ->
            buildUiState(
                book = book,
                chapters = chapters,
                playback = playback,
                chapterOverride = controls.first,
                showVoiceDialog = controls.second,
                sleepTimerState = controls.third,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PlayerUiState(),
        )

    init {
        viewModelScope.launch {
            val targetIdx = initialChapterIndex
            if (targetIdx != null) {
                playbackController.openBookChapter(
                    bookId = bookId,
                    chapterIndex = targetIdx,
                    startPositionMs = 0L,
                    autoPlay = true,
                )
            } else {
                val active = playbackController.playbackState.value
                if (active.bookId != bookId || !active.isAudioReady) {
                    playbackController.openBookChapter(
                        bookId = bookId,
                        chapterIndex = null,
                        autoPlay = false,
                    )
                }
            }
        }

        viewModelScope.launch {
            libraryRepository.observeChapters(bookId).collect { chapters ->
                val waitingId = autoPlayWhenCachedChapterId ?: return@collect
                val matched = chapters.firstOrNull { it.id == waitingId } ?: return@collect
                if (matched.cacheStatus == ChapterCacheStatus.CACHED) {
                    autoPlayWhenCachedChapterId = null
                    selectedChapterOverride.value = matched.chapterIndex
                    playbackController.openBookChapter(
                        bookId = bookId,
                        chapterIndex = matched.chapterIndex,
                        startPositionMs = 0L,
                        autoPlay = true,
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        val state = uiState.value
        val chapter = state.currentChapter ?: return

        if (state.isCurrentChapterActive) {
            playbackController.togglePlayPause()
            return
        }

        if (chapter.cacheStatus == ChapterCacheStatus.CACHED) {
            viewModelScope.launch {
                val startPos = if (state.book?.currentChapterIndex == chapter.chapterIndex) {
                    state.book.currentPositionMs
                } else {
                    0L
                }
                playbackController.openBookChapter(
                    bookId = bookId,
                    chapterIndex = chapter.chapterIndex,
                    startPositionMs = startPos,
                    autoPlay = true,
                )
            }
        } else {
            cacheCurrentChapter(autoPlayWhenReady = true)
        }
    }

    fun seekTo(positionMs: Long) {
        if (uiState.value.isCurrentChapterActive) {
            playbackController.seekTo(positionMs)
        }
    }

    fun rewind15Seconds() {
        if (uiState.value.isCurrentChapterActive) {
            playbackController.rewind15Seconds()
        }
    }

    fun forward30Seconds() {
        if (uiState.value.isCurrentChapterActive) {
            playbackController.forward30Seconds()
        }
    }

    fun previousChapter() {
        val state = uiState.value
        if (state.isCurrentChapterActive && state.positionMs > 5_000L) {
            playbackController.seekTo(0L)
            return
        }
        if (!state.hasPreviousChapter) return
        selectChapter(state.selectedChapterIndex - 1)
    }

    fun nextChapter() {
        val state = uiState.value
        if (!state.hasNextChapter) return
        selectChapter(state.selectedChapterIndex + 1)
    }

    fun selectChapter(chapterIndex: Int) {
        val chapters = uiState.value.chapters
        if (chapterIndex !in chapters.indices) return
        val wasPlaying = uiState.value.isPlaying
        selectedChapterOverride.value = chapterIndex

        viewModelScope.launch {
            val loaded = playbackController.openBookChapter(
                bookId = bookId,
                chapterIndex = chapterIndex,
                startPositionMs = 0L,
                autoPlay = wasPlaying,
            )
            if (!loaded) {
                playbackController.pause()
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        if (uiState.value.isCurrentChapterActive) {
            playbackController.setPlaybackSpeed(speed)
        } else {
            viewModelScope.launch {
                libraryRepository.updatePlaybackSpeed(bookId, speed)
            }
        }
    }

    fun cacheCurrentChapter(autoPlayWhenReady: Boolean = true) {
        val chapter = uiState.value.currentChapter ?: return
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }
        if (autoPlayWhenReady) {
            autoPlayWhenCachedChapterId = chapter.id
        }
        viewModelScope.launch {
            chapterCacheScheduler.enqueueChapter(bookId, chapter.id)
        }
    }

    fun startSleepTimerMinutes(minutes: Int) {
        sleepTimerManager.startCountdown(minutes * 60_000L)
    }

    fun setSleepAtEndOfChapter() {
        sleepTimerManager.setEndOfChapter()
    }

    fun extendSleepTimer() {
        sleepTimerManager.extendCountdown()
    }

    fun cancelSleepTimer() {
        sleepTimerManager.cancel()
    }

    fun dismissVoiceRequiredDialog() {
        showVoiceRequiredDialog.value = false
    }

    fun clearPlaybackError() {
        playbackController.clearError()
    }

    private fun buildUiState(
        book: BookEntity?,
        chapters: List<ChapterEntity>,
        playback: PlaybackState,
        chapterOverride: Int?,
        showVoiceDialog: Boolean,
        sleepTimerState: SleepTimerState,
    ): PlayerUiState {
        if (book == null) {
            return PlayerUiState(isLoading = false)
        }

        val isThisBookLoaded = playback.bookId == book.id && playback.isAudioReady
        val effectiveIndex = when {
            chapterOverride != null && chapterOverride in chapters.indices -> chapterOverride
            isThisBookLoaded && playback.chapterIndex in chapters.indices -> playback.chapterIndex
            chapters.isNotEmpty() -> book.currentChapterIndex.coerceIn(0, chapters.lastIndex)
            else -> 0
        }

        val selectedChapter = chapters.getOrNull(effectiveIndex)
        val isCurrentChapterActive = isThisBookLoaded && selectedChapter != null && playback.chapterId == selectedChapter.id

        val durationMs = when {
            isCurrentChapterActive && playback.durationMs > 0L -> playback.durationMs
            selectedChapter != null -> selectedChapter.durationMs
            else -> 0L
        }
        val positionMs = when {
            isCurrentChapterActive -> playback.positionMs
            book.currentChapterIndex == effectiveIndex -> book.currentPositionMs
            else -> 0L
        }

        return PlayerUiState(
            book = book,
            chapters = chapters,
            selectedChapterIndex = effectiveIndex,
            isCurrentChapterActive = isCurrentChapterActive,
            isPlaying = isCurrentChapterActive && playback.isPlaying,
            isBuffering = isCurrentChapterActive && playback.isBuffering,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackSpeed = if (isThisBookLoaded) playback.playbackSpeed else book.playbackSpeed,
            sleepTimerState = sleepTimerState,
            errorMessage = if (playback.bookId == book.id) playback.errorMessage else null,
            showVoiceRequiredDialog = showVoiceDialog,
            isLoading = false,
        )
    }
}
