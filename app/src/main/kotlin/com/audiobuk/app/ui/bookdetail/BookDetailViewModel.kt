package com.audiobuk.app.ui.bookdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.VoiceModelCatalog
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.playback.AudiobookPlaybackController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BookDetailUiState(
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val activeVoiceId: String? = null,
    val activeVoiceName: String = "",
    val hasInstalledVoice: Boolean = false,
    val isLoading: Boolean = true,
    val showVoiceRequiredDialog: Boolean = false,
) {
    val isCachingActive: Boolean
        get() = chapters.any {
            it.cacheStatus == ChapterCacheStatus.QUEUED || it.cacheStatus == ChapterCacheStatus.GENERATING
        }
}

class BookDetailViewModel(
    private val bookId: Long,
    private val libraryRepository: LibraryRepository,
    private val bookImportManager: BookImportManager,
    private val voiceModelManager: VoiceModelManager,
    private val chapterCacheScheduler: ChapterCacheScheduler,
    private val playbackController: AudiobookPlaybackController,
) : ViewModel() {
    private val showVoiceRequiredDialog = MutableStateFlow(false)

    val uiState: StateFlow<BookDetailUiState> =
        combine(
            libraryRepository.observeBook(bookId),
            libraryRepository.observeChapters(bookId),
            libraryRepository.observeBookmarks(bookId),
            combine(voiceModelManager.selectedVoiceId, voiceModelManager.installedPackIds, ::Pair),
            showVoiceRequiredDialog,
        ) { book, chapters, bookmarks, voiceState, showVoiceDialog ->
            val (selectedId, installedPackIds) = voiceState
            val installedVoices = VoiceModelCatalog.allVoices.filter { it.packId in installedPackIds }
            val activeVoice = installedVoices.firstOrNull { it.id == selectedId } ?: installedVoices.firstOrNull()
            BookDetailUiState(
                book = book,
                chapters = chapters,
                bookmarks = bookmarks,
                activeVoiceId = activeVoice?.id,
                activeVoiceName = activeVoice?.displayName.orEmpty(),
                hasInstalledVoice = installedVoices.isNotEmpty(),
                isLoading = false,
                showVoiceRequiredDialog = showVoiceDialog,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = BookDetailUiState(),
        )

    fun cacheAllChapters() {
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }
        viewModelScope.launch {
            chapterCacheScheduler.enqueueBook(bookId)
        }
    }

    fun cacheChapter(chapterId: Long) {
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            showVoiceRequiredDialog.value = true
            return
        }
        viewModelScope.launch {
            chapterCacheScheduler.enqueueChapter(bookId, chapterId)
        }
    }

    fun cancelCaching() {
        viewModelScope.launch {
            chapterCacheScheduler.cancelBookCaching(bookId)
        }
    }

    fun dismissVoiceRequiredDialog() {
        showVoiceRequiredDialog.value = false
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteBookmark(bookmarkId)
        }
    }

    fun deleteBook(onDeleted: () -> Unit) {
        viewModelScope.launch {
            playbackController.stopIfBookMatches(bookId)
            chapterCacheScheduler.cancelBookCaching(bookId)
            bookImportManager.deleteBook(bookId)
            onDeleted()
        }
    }
}
