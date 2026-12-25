package com.audiobuk.app.ui.player

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.audiobuk.app.data.model.ChapterCacheStatus
import com.audiobuk.app.data.tts.NarrationChunk
import com.audiobuk.app.playback.PlaybackSpeedConfig
import com.audiobuk.app.playback.SleepTimerPresets
import com.audiobuk.app.playback.SleepTimerState
import com.audiobuk.app.ui.common.BookCoverImage
import com.audiobuk.app.ui.common.formatPlaybackTime
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenPronunciations: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val currentView = LocalView.current
    val readerPrefs = remember(context) {
        context.getSharedPreferences(READER_PREFS_NAME, Context.MODE_PRIVATE)
    }

    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showReadAlong by remember { mutableStateOf(false) }
    var readAlongFontSize by remember {
        mutableStateOf(
            ReadAlongFontSize.fromName(readerPrefs.getString(KEY_READ_ALONG_FONT_SIZE, null))
        )
    }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(0f) }

    DisposableEffect(currentView, showReadAlong, uiState.isPlaying) {
        currentView.keepScreenOn = showReadAlong && uiState.isPlaying
        onDispose {
            currentView.keepScreenOn = false
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        val err = uiState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
        viewModel.clearPlaybackError()
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.book?.title ?: "Player",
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
                    if (uiState.readAlongChunks.isNotEmpty()) {
                        IconButton(onClick = { showReadAlong = !showReadAlong }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = if (showReadAlong) "Show cover art" else "Read along",
                                tint = if (showReadAlong) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    uiState.book?.let { activeBook ->
                        IconButton(onClick = { onOpenPronunciations(activeBook.id) }) {
                            Icon(
                                imageVector = Icons.Filled.Spellcheck,
                                contentDescription = "Pronunciations",
                            )
                        }
                    }
                    if (uiState.chapters.isNotEmpty()) {
                        IconButton(onClick = { showChaptersSheet = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = "Chapters",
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
                val chapter = uiState.currentChapter
                val durationMs = uiState.durationMs
                val displayedPositionMs = if (isScrubbing) {
                    scrubPositionMs.toLong()
                } else {
                    uiState.positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L))
                }
                val sliderValue = if (durationMs > 0L) {
                    (displayedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (showReadAlong && uiState.readAlongChunks.isNotEmpty()) {
                        ReadAlongSection(
                            chapterId = chapter?.id ?: -1L,
                            chapterTitle = chapter?.title ?: "No chapter selected",
                            chunks = uiState.readAlongChunks,
                            activeChunkIndex = uiState.currentChunkIndex,
                            isChapterActive = uiState.isCurrentChapterActive,
                            fontSize = readAlongFontSize,
                            onFontSizeChange = { updated ->
                                readAlongFontSize = updated
                                readerPrefs.edit().putString(KEY_READ_ALONG_FONT_SIZE, updated.name).apply()
                            },
                            onChunkClick = { chunkIndex -> viewModel.seekToChunk(chunkIndex) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    } else {
                        BookCoverImage(
                            coverPath = book.coverPath,
                            contentDescription = book.title,
                            modifier = Modifier
                                .fillMaxWidth(0.56f)
                                .aspectRatio(0.74f),
                            shape = MaterialTheme.shapes.extraLarge,
                            placeholderIcon = Icons.Filled.Headphones,
                            placeholderIconSize = 80.dp,
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = chapter?.title ?: "No chapter selected",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                if (uiState.chapters.isNotEmpty()) {
                                    append("Chapter ${uiState.selectedChapterIndex + 1} of ${uiState.chapters.size}")
                                }
                                if (book.author.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(book.author)
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!uiState.hasInstalledVoice) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Download an offline voice to start listening",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Button(onClick = onOpenSettings) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Voices")
                                }
                            }
                        }
                    } else if (uiState.isSynthesizingChunk) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Preparing ${uiState.activeVoiceName.ifBlank { "voice" }}...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else if (uiState.totalChunks > 0 && !showReadAlong) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val statusText = if (uiState.cachedChunkCount >= uiState.totalChunks) {
                            "${uiState.activeVoiceName} • Chapter cached"
                        } else {
                            "${uiState.activeVoiceName} • Rolling (${uiState.cachedChunkCount}/${uiState.totalChunks} segments)"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(if (showReadAlong) 8.dp else 14.dp))

                    Slider(
                        value = sliderValue,
                        onValueChange = { fraction ->
                            if (durationMs > 0L) {
                                isScrubbing = true
                                scrubPositionMs = fraction * durationMs
                            }
                        },
                        onValueChangeFinished = {
                            if (isScrubbing) {
                                viewModel.seekTo(scrubPositionMs.toLong())
                                isScrubbing = false
                            }
                        },
                        enabled = uiState.isCurrentChapterActive && durationMs > 0L,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatPlaybackTime(displayedPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatPlaybackTime(durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { viewModel.previousChapter() },
                            enabled = uiState.hasPreviousChapter || uiState.positionMs > 5_000L,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = "Previous chapter",
                            )
                        }
                        IconButton(
                            onClick = { viewModel.rewind15Seconds() },
                            enabled = uiState.isCurrentChapterActive,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Replay10,
                                contentDescription = "Rewind 15 seconds",
                            )
                        }
                        FilledIconButton(
                            onClick = { viewModel.togglePlayPause() },
                            modifier = Modifier.size(64.dp),
                            enabled = chapter != null,
                        ) {
                            if (uiState.isBuffering || uiState.isSynthesizingChunk) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = if (uiState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.forward30Seconds() },
                            enabled = uiState.isCurrentChapterActive,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Forward30,
                                contentDescription = "Forward 30 seconds",
                            )
                        }
                        IconButton(
                            onClick = { viewModel.nextChapter() },
                            enabled = uiState.hasNextChapter,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = "Next chapter",
                            )
                        }
                    }

                    if (showReadAlong && uiState.readAlongChunks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerActionButton(
                            icon = Icons.Filled.RecordVoiceOver,
                            label = uiState.activeVoiceName.ifBlank { "Voice" },
                            onClick = { showVoiceSheet = true },
                            modifier = Modifier.weight(1f),
                        )
                        PlayerActionButton(
                            icon = Icons.Filled.Speed,
                            label = String.format(Locale.US, "%.2gx", uiState.playbackSpeed),
                            onClick = { showSpeedSheet = true },
                            modifier = Modifier.weight(1f),
                        )
                        val sleepLabel = when (val timer = uiState.sleepTimerState) {
                            SleepTimerState.Off -> "Sleep"
                            is SleepTimerState.Countdown -> formatPlaybackTime(timer.remainingMs)
                            SleepTimerState.EndOfChapter -> "End ch."
                        }
                        PlayerActionButton(
                            icon = Icons.Filled.Bedtime,
                            label = sleepLabel,
                            onClick = { showSleepSheet = true },
                            highlighted = uiState.sleepTimerState.isActive,
                            modifier = Modifier.weight(1f),
                        )
                        PlayerActionButton(
                            icon = if (uiState.bookmarks.isNotEmpty()) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Filled.BookmarkAdd
                            },
                            label = if (uiState.bookmarks.isNotEmpty()) {
                                "Marks (${uiState.bookmarks.size})"
                            } else {
                                "Bookmark"
                            },
                            onClick = { showBookmarksSheet = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    if (showVoiceSheet) {
        ModalBottomSheet(onDismissRequest = { showVoiceSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = "Narrator Voice",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Switching voices resumes from the current sentence.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (uiState.installedVoices.isEmpty()) {
                    Text(
                        text = "No offline voices installed yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                    ) {
                        items(items = uiState.installedVoices, key = { it.id }) { voice ->
                            val isSelected = voice.id == uiState.activeVoiceId
                            ListItem(
                                modifier = Modifier.clickable {
                                    if (!isSelected) {
                                        viewModel.switchVoice(voice.id)
                                    }
                                    showVoiceSheet = false
                                },
                                headlineContent = {
                                    Text(
                                        text = "${voice.displayName} • ${voice.languageLabel}",
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                },
                                supportingContent = { Text(voice.description) },
                                trailingContent = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Active voice",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        showVoiceSheet = false
                        onOpenSettings()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Download or Manage Voices")
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "Playback Speed",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(Locale.US, "%.2fx", uiState.playbackSpeed),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Slider(
                    value = uiState.playbackSpeed,
                    onValueChange = { viewModel.setPlaybackSpeed(it) },
                    valueRange = PlaybackSpeedConfig.MIN_SPEED..PlaybackSpeedConfig.MAX_SPEED,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlaybackSpeedConfig.presets.forEach { preset ->
                        FilterChip(
                            selected = abs(uiState.playbackSpeed - preset) < 0.01f,
                            onClick = { viewModel.setPlaybackSpeed(preset) },
                            label = { Text(String.format(Locale.US, "%.2gx", preset)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showSleepSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "Sleep Timer",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when (val timer = uiState.sleepTimerState) {
                        SleepTimerState.Off -> "Off"
                        is SleepTimerState.Countdown -> "Pausing in ${formatPlaybackTime(timer.remainingMs)}"
                        SleepTimerState.EndOfChapter -> "Pausing at end of current chapter"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (uiState.sleepTimerState.isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SleepTimerPresets.durationsMinutes.forEach { minutes ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                viewModel.startSleepTimerMinutes(minutes)
                                showSleepSheet = false
                            },
                            label = { Text("$minutes min") },
                        )
                    }
                    FilterChip(
                        selected = uiState.sleepTimerState is SleepTimerState.EndOfChapter,
                        onClick = {
                            viewModel.setSleepAtEndOfChapter()
                            showSleepSheet = false
                        },
                        label = { Text("End of chapter") },
                    )
                }
                if (uiState.sleepTimerState.isActive) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (uiState.sleepTimerState is SleepTimerState.Countdown) {
                            FilledTonalButton(
                                onClick = { viewModel.extendSleepTimer() },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("+5 min")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.cancelSleepTimer()
                                showSleepSheet = false
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Turn Off")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showBookmarksSheet) {
        var noteText by remember { mutableStateOf("") }
        val chapterById = remember(uiState.chapters) { uiState.chapters.associateBy { it.id } }

        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = "Bookmarks",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "${uiState.currentChapter?.title ?: "Current chapter"} • ${formatPlaybackTime(uiState.positionMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text("Optional note") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                viewModel.addBookmark(noteText)
                                noteText = ""
                            },
                            enabled = uiState.currentChapter != null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Bookmark")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (uiState.bookmarks.isEmpty()) {
                    Text(
                        text = "No bookmarks saved for this book yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                    ) {
                        items(items = uiState.bookmarks, key = { it.id }) { bookmark ->
                            val chapterTitle = chapterById[bookmark.chapterId]?.title
                                ?: "Chapter ${bookmark.chapterIndex + 1}"
                            ListItem(
                                modifier = Modifier.clickable {
                                    viewModel.jumpToBookmark(bookmark)
                                    showBookmarksSheet = false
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
                                    IconButton(onClick = { viewModel.deleteBookmark(bookmark.id) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete bookmark",
                                        )
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showChaptersSheet) {
        ModalBottomSheet(onDismissRequest = { showChaptersSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Chapters",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                ) {
                    items(items = uiState.chapters, key = { it.id }) { chapter ->
                        val isSelected = chapter.chapterIndex == uiState.selectedChapterIndex
                        val cachedForActiveVoice = chapter.cacheStatus == ChapterCacheStatus.CACHED &&
                            chapter.cachedVoiceId == uiState.activeVoiceId
                        ListItem(
                            modifier = Modifier.clickable {
                                viewModel.selectChapter(chapter.chapterIndex)
                                showChaptersSheet = false
                            },
                            headlineContent = {
                                Text(
                                    text = chapter.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = when {
                                        cachedForActiveVoice -> "Cached • ${formatPlaybackTime(chapter.durationMs)}"
                                        chapter.cacheStatus == ChapterCacheStatus.GENERATING -> "Caching audio..."
                                        chapter.cacheStatus == ChapterCacheStatus.QUEUED -> "Queued"
                                        else -> "Streams on play"
                                    },
                                )
                            },
                            trailingContent = {
                                if (cachedForActiveVoice) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Cached",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (uiState.showVoiceRequiredDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissVoiceRequiredDialog() },
            title = { Text("Offline voice required") },
            text = {
                Text("Download a free offline neural voice in Settings to start listening.")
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
}

@Composable
private fun PlayerActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val contentColor = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val READER_PREFS_NAME = "audiobuk_reader_prefs"
private const val KEY_READ_ALONG_FONT_SIZE = "read_along_font_size"

private enum class ReadAlongFontSize(
    val shortLabel: String,
    val fontSizeSp: Int,
    val lineHeightSp: Int,
) {
    SMALL("S", 15, 23),
    MEDIUM("M", 18, 28),
    LARGE("L", 21, 33),
    EXTRA_LARGE("XL", 24, 37);

    fun smaller(): ReadAlongFontSize = entries.getOrElse(ordinal - 1) { this }

    fun larger(): ReadAlongFontSize = entries.getOrElse(ordinal + 1) { this }

    companion object {
        fun fromName(name: String?): ReadAlongFontSize =
            entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

@Composable
private fun ReadAlongSection(
    chapterId: Long,
    chapterTitle: String,
    chunks: List<NarrationChunk>,
    activeChunkIndex: Int,
    isChapterActive: Boolean,
    fontSize: ReadAlongFontSize,
    onFontSizeChange: (ReadAlongFontSize) -> Unit,
    onChunkClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var autoFollow by remember(chapterId) { mutableStateOf(true) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                if (inProgress && !isProgrammaticScroll && autoFollow) {
                    autoFollow = false
                }
            }
    }

    LaunchedEffect(chapterId, activeChunkIndex, autoFollow, chunks.size) {
        if (!autoFollow || chunks.isEmpty()) return@LaunchedEffect
        val targetIndex = activeChunkIndex.coerceIn(0, chunks.lastIndex)
        isProgrammaticScroll = true
        try {
            listState.animateScrollToItem(index = targetIndex, scrollOffset = -120)
        } finally {
            isProgrammaticScroll = false
        }
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = chapterTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(
                    onClick = { onFontSizeChange(fontSize.smaller()) },
                    enabled = fontSize != ReadAlongFontSize.SMALL,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "A-",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Text(
                    text = fontSize.shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                TextButton(
                    onClick = { onFontSizeChange(fontSize.larger()) },
                    enabled = fontSize != ReadAlongFontSize.EXTRA_LARGE,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "A+",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(
                        items = chunks,
                        key = { index, _ -> "${chapterId}_$index" },
                    ) { index, chunk ->
                        val isHighlighted = isChapterActive && index == activeChunkIndex
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isHighlighted) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .clickable {
                                        autoFollow = true
                                        onChunkClick(index)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = chunk.text,
                                    fontSize = if (chunk.isTitle) {
                                        (fontSize.fontSizeSp + 2).sp
                                    } else {
                                        fontSize.fontSizeSp.sp
                                    },
                                    lineHeight = if (chunk.isTitle) {
                                        (fontSize.lineHeightSp + 2).sp
                                    } else {
                                        fontSize.lineHeightSp.sp
                                    },
                                    fontWeight = when {
                                        chunk.isTitle -> FontWeight.SemiBold
                                        isHighlighted -> FontWeight.Medium
                                        else -> FontWeight.Normal
                                    },
                                    color = if (isHighlighted || chunk.isTitle) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                    },
                                )
                            }

                            if (chunk.hasSceneBreakAfter) {
                                SceneBreakDivider()
                            }
                        }
                    }
                }

                if (!autoFollow && isChapterActive) {
                    FilledTonalButton(
                        onClick = { autoFollow = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Follow",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneBreakDivider(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "•   •   •",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
        )
    }
}
