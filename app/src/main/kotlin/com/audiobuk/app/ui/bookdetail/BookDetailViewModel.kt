package com.audiobuk.app.ui.bookdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.repository.BookImportManager
import com.audiobuk.app.data.repository.LibraryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BookDetailUiState(
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val isLoading: Boolean = true,
)

class BookDetailViewModel(
    private val bookId: Long,
    libraryRepository: LibraryRepository,
    private val bookImportManager: BookImportManager,
) : ViewModel() {
    val uiState: StateFlow<BookDetailUiState> =
        combine(
            libraryRepository.observeBook(bookId),
            libraryRepository.observeChapters(bookId),
            libraryRepository.observeBookmarks(bookId),
        ) { book, chapters, bookmarks ->
            BookDetailUiState(
                book = book,
                chapters = chapters,
                bookmarks = bookmarks,
                isLoading = false,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = BookDetailUiState(),
        )

    fun deleteBook(onDeleted: () -> Unit) {
        viewModelScope.launch {
            bookImportManager.deleteBook(bookId)
            onDeleted()
        }
    }
}
