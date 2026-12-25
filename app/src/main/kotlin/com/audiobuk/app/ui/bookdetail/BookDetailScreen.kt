package com.audiobuk.app.ui.bookdetail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.model.ChapterCacheStatus
import com.audiobuk.app.data.parser.BookTextCleaner
import com.audiobuk.app.ui.common.BookCoverImage
import com.audiobuk.app.ui.common.formatPlaybackTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    onBack: () -> Unit,
    onOpenPlayer: (Long, Int?, Long?) -> Unit,
    onOpenPronunciations: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteDialog by remember { mutableStateOf(false) }
    var previewChapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.book?.title ?: "Book Details",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    val activeBook = uiState.book
                    if (activeBook != null) {
                        IconButton(onClick = { onOpenPronunciations(activeBook.id) }) {
                            Icon(
                                imageVector = Icons.Filled.Spellcheck,
                                contentDescription = "Pronunciations",
                            )
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remove book",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val book = uiState.book
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            book == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Book not found")
                }
            }

            else -> {
                val cachedCount = uiState.chapters.count {
                    it.cacheStatus == ChapterCacheStatus.CACHED && it.cachedVoiceId == uiState.activeVoiceId
                }
                val allCached = uiState.chapters.isNotEmpty() && cachedCount == uiState.chapters.size

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BookCoverImage(
                                        coverPath = book.coverPath,
                                        contentDescription = book.title,
                                        modifier = Modifier.size(width = 72.dp, height = 104.dp),
                                        placeholderIconSize = 36.dp,
                                    )
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = book.title,
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (book.author.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = book.author,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "${book.format.name} • $cachedCount/${uiState.chapters.size} cached • ${uiState.bookmarks.size} bookmarks",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = { onOpenPlayer(book.id, null, null) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = null,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Listen")
                                    }

                                    if (uiState.isCachingActive) {
                                        FilledTonalButton(
                                            onClick = { viewModel.cancelCaching() },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = null,
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Stop")
                                        }
                                    } else {
                                        FilledTonalButton(
                                            onClick = { viewModel.cacheAllChapters() },
                                            enabled = !allCached,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Download,
                                                contentDescription = null,
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (allCached) "All Cached" else "Cache All")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SecondaryTabRow(selectedTabIndex = selectedTab) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                text = { Text("Chapters (${uiState.chapters.size})") },
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                text = { Text("Bookmarks (${uiState.bookmarks.size})") },
                            )
                        }
                    }

                    if (selectedTab == 0) {
                        items(items = uiState.chapters, key = { it.id }) { chapter ->
                            ChapterRow(
                                chapter = chapter,
                                isCurrent = chapter.chapterIndex == book.currentChapterIndex,
                                activeVoiceId = uiState.activeVoiceId,
                                activeVoiceName = uiState.activeVoiceName,
                                onClick = { onOpenPlayer(book.id, chapter.chapterIndex, null) },
                                onPreviewTextClick = { previewChapter = chapter },
                                onCacheClick = { viewModel.cacheChapter(chapter.id) },
                            )
                            HorizontalDivider()
                        }
                    } else if (uiState.bookmarks.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "No bookmarks yet. Save moments while listening in the player.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        val chaptersById = uiState.chapters.associateBy { it.id }
                        items(items = uiState.bookmarks, key = { it.id }) { bookmark ->
                            val chapterTitle = chaptersById[bookmark.chapterId]?.title
                                ?: "Chapter ${bookmark.chapterIndex + 1}"
                            BookmarkRow(
                                bookmark = bookmark,
                                chapterTitle = chapterTitle,
                                onClick = {
                                    onOpenPlayer(book.id, bookmark.chapterIndex, bookmark.positionMs)
                                },
                                onDeleteClick = { viewModel.deleteBookmark(bookmark.id) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (uiState.showVoiceRequiredDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissVoiceRequiredDialog() },
            title = { Text("Offline voice required") },
            text = {
                Text("Download a free offline neural voice in Settings before caching chapter audio.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissVoiceRequiredDialog()
                        onOpenSettings()
                    },
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissVoiceRequiredDialog() }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showDeleteDialog) {
        val title = uiState.book?.title.orEmpty()
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Remove book?") },
            text = { Text("This deletes \"$title\" along with its cached audio chapters and bookmarks.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteBook(onDeleted = onBack)
                    },
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    previewChapter?.let { chapter ->
        ModalBottomSheet(onDismissRequest = { previewChapter = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Extracted narration text preview",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    val formattedPreview = remember(chapter.id) {
                        chapter.textContent
                            .take(8_000)
                            .replace(BookTextCleaner.SCENE_BREAK_MARKER, "•   •   •")
                    }
                    Text(
                        text = formattedPreview,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ChapterRow(
    chapter: ChapterEntity,
    isCurrent: Boolean,
    activeVoiceId: String?,
    activeVoiceName: String,
    onClick: () -> Unit,
    onPreviewTextClick: () -> Unit,
    onCacheClick: () -> Unit,
) {
    val estimatedDurationMs = remember(chapter.id, chapter.textContent.length) {
        BookTextCleaner.estimateReadingDurationMs(chapter.textContent)
    }
    val effectiveStatus = if (chapter.cacheStatus == ChapterCacheStatus.CACHED &&
        chapter.cachedVoiceId != activeVoiceId
    ) {
        ChapterCacheStatus.NOT_CACHED
    } else {
        chapter.cacheStatus
    }

    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = {
            Text(
                text = chapter.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        },
        supportingContent = {
            val statusLabel = when (effectiveStatus) {
                ChapterCacheStatus.NOT_CACHED -> "Streams on play • ~${formatPlaybackTime(estimatedDurationMs)}"
                ChapterCacheStatus.QUEUED -> "Queued for synthesis"
                ChapterCacheStatus.GENERATING -> "Caching audio..."
                ChapterCacheStatus.CACHED -> {
                    val voiceTag = if (activeVoiceName.isNotBlank()) " ($activeVoiceName)" else ""
                    "Cached$voiceTag • ${formatPlaybackTime(chapter.durationMs)}"
                }
                ChapterCacheStatus.FAILED -> chapter.cacheError ?: "Synthesis failed"
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = if (effectiveStatus == ChapterCacheStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPreviewTextClick) {
                    Icon(
                        imageVector = Icons.Filled.Description,
                        contentDescription = "Preview extracted text",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (effectiveStatus) {
                    ChapterCacheStatus.CACHED -> Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Cached",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    ChapterCacheStatus.QUEUED -> Icon(
                        imageVector = Icons.Filled.HourglassTop,
                        contentDescription = "Queued",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    ChapterCacheStatus.GENERATING -> CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                    ChapterCacheStatus.FAILED -> IconButton(onClick = onCacheClick) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Retry chapter synthesis",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    ChapterCacheStatus.NOT_CACHED -> IconButton(onClick = onCacheClick) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Cache chapter audio",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun BookmarkRow(
    bookmark: BookmarkEntity,
    chapterTitle: String,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Icon(
                imageVector = Icons.Filled.Bookmark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        headlineContent = {
            Text(
                text = bookmark.note.ifBlank { chapterTitle },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = if (bookmark.note.isNotBlank()) {
                    "$chapterTitle • ${formatPlaybackTime(bookmark.positionMs)}"
                } else {
                    formatPlaybackTime(bookmark.positionMs)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete bookmark",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
