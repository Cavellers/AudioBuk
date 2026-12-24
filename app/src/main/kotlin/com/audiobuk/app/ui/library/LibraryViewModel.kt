package com.audiobuk.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.repository.LibraryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val isLoading: Boolean = true,
)

class LibraryViewModel(
    libraryRepository: LibraryRepository,
) : ViewModel() {
    val uiState: StateFlow<LibraryUiState> =
        libraryRepository.observeBooks()
            .map { books -> LibraryUiState(books = books, isLoading = false) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = LibraryUiState(),
            )
}
