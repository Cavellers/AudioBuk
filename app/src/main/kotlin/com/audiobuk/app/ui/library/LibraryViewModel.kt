package com.audiobuk.app.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.playback.AudiobookPlaybackController
import com.audiobuk.app.playback.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val activePlayback: PlaybackState = PlaybackState(),
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
)

class LibraryViewModel(
    libraryRepository: LibraryRepository,
    private val bookImportManager: BookImportManager,
    private val playbackController: AudiobookPlaybackController,
) : ViewModel() {
    private val isImporting = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> =
        combine(
            libraryRepository.observeBooks(),
            playbackController.playbackState,
            isImporting,
            statusMessage,
        ) { books, playback, importing, message ->
            LibraryUiState(
                books = books,
                activePlayback = playback,
                isLoading = false,
                isImporting = importing,
                statusMessage = message,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = LibraryUiState(),
        )

    fun importBook(uri: Uri) {
        if (isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            val result = bookImportManager.importBook(uri)
            isImporting.value = false
            statusMessage.value = result.fold(
                onSuccess = { "Book added to library" },
                onFailure = { error -> error.message ?: "Failed to import book" },
            )
        }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            playbackController.stopIfBookMatches(bookId)
            bookImportManager.deleteBook(bookId)
            statusMessage.value = "Book removed from library"
        }
    }

    fun toggleMiniPlayerPlayPause() {
        playbackController.togglePlayPause()
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }
}
