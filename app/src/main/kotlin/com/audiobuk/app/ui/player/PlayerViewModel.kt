package com.audiobuk.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.repository.LibraryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class PlayerUiState(
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val isLoading: Boolean = true,
) {
    val currentChapter: ChapterEntity?
        get() = book?.let { chapters.getOrNull(it.currentChapterIndex) }
}

class PlayerViewModel(
    bookId: Long,
    libraryRepository: LibraryRepository,
) : ViewModel() {
    val uiState: StateFlow<PlayerUiState> =
        combine(
            libraryRepository.observeBook(bookId),
            libraryRepository.observeChapters(bookId),
        ) { book, chapters ->
            PlayerUiState(
                book = book,
                chapters = chapters,
                isLoading = false,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PlayerUiState(),
        )
}
