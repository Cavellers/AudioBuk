package com.audiobuk.app.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
)

class LibraryViewModel(
    libraryRepository: LibraryRepository,
    private val bookImportManager: BookImportManager,
) : ViewModel() {
    private val isImporting = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> =
        combine(
            libraryRepository.observeBooks(),
            isImporting,
            statusMessage,
        ) { books, importing, message ->
            LibraryUiState(
                books = books,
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
            bookImportManager.deleteBook(bookId)
            statusMessage.value = "Book removed from library"
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }
}
