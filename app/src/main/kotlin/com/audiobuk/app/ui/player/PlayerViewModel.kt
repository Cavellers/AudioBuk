package com.audiobuk.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.NarrationChunk
import com.audiobuk.app.data.tts.TextChunker
import com.audiobuk.app.data.tts.VoiceModelCatalog
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.data.tts.VoiceProfile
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
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val installedVoices: List<VoiceProfile> = emptyList(),
    val activeVoiceId: String? = null,
    val activeVoiceName: String = "",
    val selectedChapterIndex: Int = 0,
    val isCurrentChapterActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isSynthesizingChunk: Boolean = false,
    val currentChunkIndex: Int = 0,
    val cachedChunkCount: Int = 0,
    val totalChunks: Int = 0,
    val readAlongChunks: List<NarrationChunk> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerState: SleepTimerState = SleepTimerState.Off,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val showVoiceRequiredDialog: Boolean = false,
    val isLoading: Boolean = true,
) {
    val currentChapter: ChapterEntity?
        get() = chapters.getOrNull(selectedChapterIndex)

    val hasInstalledVoice: Boolean
        get() = installedVoices.isNotEmpty()

    val hasPreviousChapter: Boolean
        get() = selectedChapterIndex > 0

    val hasNextChapter: Boolean
        get() = chapters.isNotEmpty() && selectedChapterIndex + 1 < chapters.size
}

class PlayerViewModel(
    private val bookId: Long,
    private val initialChapterIndex: Int?,
    private val initialPositionMs: Long?,
    private val libraryRepository: LibraryRepository,
    private val playbackController: AudiobookPlaybackController,
    private val chapterCacheScheduler: ChapterCacheScheduler,
    private val voiceModelManager: VoiceModelManager,
    private val sleepTimerManager: SleepTimerManager,
) : ViewModel() {
    private val selectedChapterOverride = MutableStateFlow(initialChapterIndex)
    private val showVoiceRequiredDialog = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private var cachedFallbackChapterId: Long = -1L
    private var cachedFallbackChunks: List<NarrationChunk> = emptyList()

    private data class VoiceUiSlice(
        val selectedVoiceId: String,
        val installedPackIds: Set<String>,
    )

    private data class ControlState(
        val chapterOverride: Int?,
        val showVoiceDialog: Boolean,
        val sleepTimerState: SleepTimerState,
        val statusMessage: String?,
        val voice: VoiceUiSlice,
    )

    val uiState: StateFlow<PlayerUiState> =
        combine(
            libraryRepository.observeBook(bookId),
            libraryRepository.observeChapters(bookId),
            libraryRepository.observeBookmarks(bookId),
            playbackController.playbackState,
            combine(
                selectedChapterOverride,
                showVoiceRequiredDialog,
                sleepTimerManager.state,
                statusMessage,
                combine(voiceModelManager.selectedVoiceId, voiceModelManager.installedPackIds, ::VoiceUiSlice),
            ) { overrideIdx, voiceDialog, timer, message, voiceSlice ->
                ControlState(overrideIdx, voiceDialog, timer, message, voiceSlice)
            },
        ) { book, chapters, bookmarks, playback, controls ->
            buildUiState(
                book = book,
                chapters = chapters,
                bookmarks = bookmarks,
                playback = playback,
                controls = controls,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PlayerUiState(),
        )

    init {
        viewModelScope.launch {
            if (voiceModelManager.getActiveInstalledVoice() == null) return@launch
            val targetIdx = initialChapterIndex
            if (targetIdx != null) {
                playbackController.openBookChapter(
                    bookId = bookId,
                    chapterIndex = targetIdx,
                    startPositionMs = initialPositionMs ?: 0L,
                    autoPlay = true,
                )
            } else {
                val active = playbackController.playbackState.value
                if (active.bookId != bookId || (!active.isAudioReady && !active.isSynthesizingChunk)) {
                    playbackController.openBookChapter(
                        bookId = bookId,
                        chapterIndex = null,
                        autoPlay = false,
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        val state = uiState.value
        val chapter = state.currentChapter ?: return

        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }

        if (state.isCurrentChapterActive) {
            playbackController.togglePlayPause()
            return
        }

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
    }

    fun switchVoice(voiceModelId: String) {
        if (voiceModelManager.resolveInstalledVoice(voiceModelId) == null) return
        val label = VoiceModelCatalog.findVoiceById(voiceModelId)?.displayName ?: "voice"
        playbackController.switchVoice(voiceModelId)
        statusMessage.value = "Switched narrator to $label"
    }

    fun seekTo(positionMs: Long) {
        if (uiState.value.isCurrentChapterActive) {
            playbackController.seekTo(positionMs)
        }
    }

    fun seekToChunk(chunkIndex: Int) {
        val state = uiState.value
        val chapter = state.currentChapter ?: return
        if (state.isCurrentChapterActive) {
            playbackController.seekToChunk(chunkIndex)
            return
        }
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }
        viewModelScope.launch {
            playbackController.openBookChapter(
                bookId = bookId,
                chapterIndex = chapter.chapterIndex,
                startChunkIndex = chunkIndex,
                autoPlay = true,
            )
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
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }
        val wasPlaying = uiState.value.isPlaying
        selectedChapterOverride.value = chapterIndex

        viewModelScope.launch {
            playbackController.openBookChapter(
                bookId = bookId,
                chapterIndex = chapterIndex,
                startPositionMs = 0L,
                autoPlay = wasPlaying,
            )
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

    fun cacheCurrentChapter() {
        val chapter = uiState.value.currentChapter ?: return
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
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

    fun addBookmark(note: String) {
        val state = uiState.value
        val chapter = state.currentChapter ?: return
        viewModelScope.launch {
            libraryRepository.addBookmark(
                BookmarkEntity(
                    bookId = bookId,
                    chapterId = chapter.id,
                    chapterIndex = chapter.chapterIndex,
                    positionMs = state.positionMs.coerceAtLeast(0L),
                    note = note.trim(),
                )
            )
            statusMessage.value = "Bookmark saved"
        }
    }

    fun jumpToBookmark(bookmark: BookmarkEntity) {
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }
        selectedChapterOverride.value = bookmark.chapterIndex
        viewModelScope.launch {
            playbackController.openBookChapter(
                bookId = bookId,
                chapterIndex = bookmark.chapterIndex,
                startPositionMs = bookmark.positionMs,
                autoPlay = true,
            )
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteBookmark(bookmarkId)
            statusMessage.value = "Bookmark removed"
        }
    }

    fun dismissVoiceRequiredDialog() {
        showVoiceRequiredDialog.value = false
    }

    fun clearPlaybackError() {
        playbackController.clearError()
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    private fun buildUiState(
        book: BookEntity?,
        chapters: List<ChapterEntity>,
        bookmarks: List<BookmarkEntity>,
        playback: PlaybackState,
        controls: ControlState,
    ): PlayerUiState {
        val installedVoices = VoiceModelCatalog.allVoices.filter { it.packId in controls.voice.installedPackIds }
        val resolvedActiveVoice = installedVoices.firstOrNull { it.id == controls.voice.selectedVoiceId }
            ?: installedVoices.firstOrNull()

        if (book == null) {
            return PlayerUiState(
                installedVoices = installedVoices,
                activeVoiceId = resolvedActiveVoice?.id,
                activeVoiceName = resolvedActiveVoice?.displayName.orEmpty(),
                isLoading = false,
            )
        }

        val isThisBookLoaded = playback.bookId == book.id && (playback.isAudioReady || playback.isSynthesizingChunk)
        val effectiveIndex = when {
            controls.chapterOverride != null && controls.chapterOverride in chapters.indices -> controls.chapterOverride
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

        val readAlongChunks = when {
            isCurrentChapterActive && playback.displayChunks.isNotEmpty() -> playback.displayChunks
            selectedChapter != null -> fallbackDisplayChunksFor(selectedChapter)
            else -> emptyList()
        }

        return PlayerUiState(
            book = book,
            chapters = chapters,
            bookmarks = bookmarks,
            installedVoices = installedVoices,
            activeVoiceId = playback.activeVoiceId?.takeIf { isCurrentChapterActive } ?: resolvedActiveVoice?.id,
            activeVoiceName = playback.activeVoiceName.takeIf { isCurrentChapterActive && it.isNotBlank() }
                ?: resolvedActiveVoice?.displayName.orEmpty(),
            selectedChapterIndex = effectiveIndex,
            isCurrentChapterActive = isCurrentChapterActive,
            isPlaying = isCurrentChapterActive && playback.isPlaying,
            isBuffering = isCurrentChapterActive && playback.isBuffering,
            isSynthesizingChunk = isCurrentChapterActive && playback.isSynthesizingChunk,
            currentChunkIndex = if (isCurrentChapterActive) playback.currentChunkIndex else 0,
            cachedChunkCount = if (isCurrentChapterActive) playback.cachedChunkCount else 0,
            totalChunks = if (isCurrentChapterActive) playback.totalChunks else 0,
            readAlongChunks = readAlongChunks,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackSpeed = if (isThisBookLoaded) playback.playbackSpeed else book.playbackSpeed,
            sleepTimerState = controls.sleepTimerState,
            errorMessage = if (playback.bookId == book.id) playback.errorMessage else null,
            statusMessage = controls.statusMessage,
            showVoiceRequiredDialog = controls.showVoiceDialog,
            isLoading = false,
        )
    }

    private fun fallbackDisplayChunksFor(chapter: ChapterEntity): List<NarrationChunk> {
        if (cachedFallbackChapterId != chapter.id) {
            cachedFallbackChapterId = chapter.id
            cachedFallbackChunks = TextChunker.chunkChapter(chapter.title, chapter.textContent)
        }
        return cachedFallbackChunks
    }
}
