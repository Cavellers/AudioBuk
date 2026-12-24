package com.audiobuk.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.audiobuk.app.AppContainer
import com.audiobuk.app.ui.bookdetail.BookDetailScreen
import com.audiobuk.app.ui.bookdetail.BookDetailViewModel
import com.audiobuk.app.ui.library.LibraryScreen
import com.audiobuk.app.ui.library.LibraryViewModel
import com.audiobuk.app.ui.player.PlayerScreen
import com.audiobuk.app.ui.player.PlayerViewModel
import com.audiobuk.app.ui.settings.SettingsScreen

@Composable
fun AudioBukNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(LibraryDestination)

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        modifier = modifier,
        entryProvider = entryProvider {
            entry<LibraryDestination> {
                val viewModel = viewModel<LibraryViewModel> {
                    LibraryViewModel(
                        libraryRepository = container.libraryRepository,
                        bookImportManager = container.bookImportManager,
                    )
                }
                LibraryScreen(
                    viewModel = viewModel,
                    onBookClick = { bookId -> backStack.add(BookDetailDestination(bookId)) },
                    onSettingsClick = { backStack.add(SettingsDestination) },
                )
            }

            entry<BookDetailDestination> { destination ->
                val viewModel = viewModel<BookDetailViewModel>(key = "book-detail-${destination.bookId}") {
                    BookDetailViewModel(
                        bookId = destination.bookId,
                        libraryRepository = container.libraryRepository,
                        bookImportManager = container.bookImportManager,
                    )
                }
                BookDetailScreen(
                    viewModel = viewModel,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenPlayer = { bookId -> backStack.add(PlayerDestination(bookId)) },
                )
            }

            entry<PlayerDestination> { destination ->
                val viewModel = viewModel<PlayerViewModel>(key = "player-${destination.bookId}") {
                    PlayerViewModel(
                        bookId = destination.bookId,
                        libraryRepository = container.libraryRepository,
                    )
                }
                PlayerScreen(
                    viewModel = viewModel,
                    onBack = { backStack.removeLastOrNull() },
                )
            }

            entry<SettingsDestination> {
                SettingsScreen(
                    onBack = { backStack.removeLastOrNull() },
                )
            }
        },
    )
}
