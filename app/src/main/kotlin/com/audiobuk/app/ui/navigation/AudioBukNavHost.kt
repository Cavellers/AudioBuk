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
import com.audiobuk.app.ui.pronunciation.PronunciationsScreen
import com.audiobuk.app.ui.pronunciation.PronunciationsViewModel
import com.audiobuk.app.ui.settings.SettingsScreen
import com.audiobuk.app.ui.settings.SettingsViewModel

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
                        playbackController = container.playbackController,
                    )
                }
                LibraryScreen(
                    viewModel = viewModel,
                    onBookClick = { bookId -> backStack.add(BookDetailDestination(bookId)) },
                    onOpenPlayer = { bookId -> backStack.add(PlayerDestination(bookId)) },
                    onSettingsClick = { backStack.add(SettingsDestination) },
                )
            }

            entry<BookDetailDestination> { destination ->
                val viewModel = viewModel<BookDetailViewModel>(key = "book-detail-${destination.bookId}") {
                    BookDetailViewModel(
                        bookId = destination.bookId,
                        libraryRepository = container.libraryRepository,
                        bookImportManager = container.bookImportManager,
                        voiceModelManager = container.voiceModelManager,
                        chapterCacheScheduler = container.chapterCacheScheduler,
                        playbackController = container.playbackController,
                    )
                }
                BookDetailScreen(
                    viewModel = viewModel,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenPlayer = { bookId, chapterIndex, positionMs ->
                        backStack.add(
                            PlayerDestination(
                                bookId = bookId,
                                initialChapterIndex = chapterIndex,
                                initialPositionMs = positionMs,
                            )
                        )
                    },
                    onOpenPronunciations = { bookId -> backStack.add(PronunciationsDestination(bookId)) },
                    onOpenSettings = { backStack.add(SettingsDestination) },
                )
            }

            entry<PlayerDestination> { destination ->
                val viewModel = viewModel<PlayerViewModel>(
                    key = "player-${destination.bookId}-${destination.initialChapterIndex}-${destination.initialPositionMs}",
                ) {
                    PlayerViewModel(
                        bookId = destination.bookId,
                        initialChapterIndex = destination.initialChapterIndex,
                        initialPositionMs = destination.initialPositionMs,
                        libraryRepository = container.libraryRepository,
                        playbackController = container.playbackController,
                        chapterCacheScheduler = container.chapterCacheScheduler,
                        voiceModelManager = container.voiceModelManager,
                        sleepTimerManager = container.sleepTimerManager,
                    )
                }
                PlayerScreen(
                    viewModel = viewModel,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenPronunciations = { bookId -> backStack.add(PronunciationsDestination(bookId)) },
                    onOpenSettings = { backStack.add(SettingsDestination) },
                )
            }

            entry<PronunciationsDestination> { destination ->
                val viewModel = viewModel<PronunciationsViewModel>(key = "pronunciations-${destination.bookId}") {
                    PronunciationsViewModel(
                        bookId = destination.bookId,
                        libraryRepository = container.libraryRepository,
                        playbackController = container.playbackController,
                        previewPlayer = container.pronunciationPreviewPlayer,
                        voiceModelManager = container.voiceModelManager,
                    )
                }
                PronunciationsScreen(
                    viewModel = viewModel,
                    onBack = { backStack.removeLastOrNull() },
                )
            }

            entry<SettingsDestination> {
                val viewModel = viewModel<SettingsViewModel> {
                    SettingsViewModel(
                        voiceModelManager = container.voiceModelManager,
                        chapterSynthesizer = container.chapterSynthesizer,
                        chapterCacheScheduler = container.chapterCacheScheduler,
                        previewPlayer = container.pronunciationPreviewPlayer,
                    )
                }
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { backStack.removeLastOrNull() },
                )
            }
        },
    )
}
