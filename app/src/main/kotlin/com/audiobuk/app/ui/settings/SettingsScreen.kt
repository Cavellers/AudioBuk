package com.audiobuk.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.audiobuk.app.data.tts.VoiceDownloadState
import com.audiobuk.app.data.tts.VoicePackSpec
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearCacheDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    val isAnyDownloadBusy = uiState.downloadState is VoiceDownloadState.Downloading ||
        uiState.downloadState is VoiceDownloadState.Extracting

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "Offline Neural Voices",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Kokoro provides 11 expressive US & UK storytelling voices in one download. Piper voices are lighter and faster on older CPUs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            items(items = uiState.packs, key = { it.id }) { pack ->
                VoicePackCard(
                    pack = pack,
                    isInstalled = pack.id in uiState.installedPackIds,
                    selectedVoiceId = uiState.selectedVoiceId,
                    previewingVoiceId = uiState.previewingVoiceId,
                    downloadState = uiState.downloadState,
                    isAnyDownloadBusy = isAnyDownloadBusy,
                    onDownload = { viewModel.downloadPack(pack.id) },
                    onSelectVoice = { voiceId -> viewModel.selectVoice(voiceId) },
                    onPreviewVoice = { voiceId -> viewModel.previewVoice(voiceId) },
                    onDelete = { viewModel.deletePack(pack.id) },
                )
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Chapter Audio Cache",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    ListItem(
                        headlineContent = { Text("Cached audio storage") },
                        supportingContent = {
                            Text("Currently using ${formatByteSize(uiState.cacheSizeBytes)}")
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                            )
                        },
                        trailingContent = {
                            OutlinedButton(
                                onClick = { showClearCacheDialog = true },
                                enabled = uiState.cacheSizeBytes > 0L,
                            ) {
                                Text("Clear")
                            }
                        },
                    )
                }
            }
        }
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text("Clear cached chapter audio?") },
            text = {
                Text("This deletes all generated audio files (${formatByteSize(uiState.cacheSizeBytes)}). Your imported books and bookmarks will be kept.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCacheDialog = false
                        viewModel.clearAudioCache()
                    },
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoicePackCard(
    pack: VoicePackSpec,
    isInstalled: Boolean,
    selectedVoiceId: String,
    previewingVoiceId: String?,
    downloadState: VoiceDownloadState,
    isAnyDownloadBusy: Boolean,
    onDownload: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val activeVoiceInPack = pack.voices.firstOrNull { it.id == selectedVoiceId }
    val hasActiveVoice = isInstalled && activeVoiceInPack != null
    val previewTargetVoice = activeVoiceInPack ?: pack.voices.first()
    val isPreviewingThisPack = previewingVoiceId != null && pack.voices.any { it.id == previewingVoiceId }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.displayName,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "${pack.subtitle} • ~${pack.approximateSizeMb} MB",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = pack.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hasActiveVoice) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Active voice pack",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (downloadState is VoiceDownloadState.Downloading && downloadState.packId == pack.id) {
                val progress = downloadState.progress
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Downloading ${(progress * 100).toInt()}%...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (downloadState is VoiceDownloadState.Extracting && downloadState.packId == pack.id) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Extracting voice pack...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (isInstalled) {
                Spacer(modifier = Modifier.height(12.dp))
                if (pack.voices.size > 1) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pack.voices.forEach { voice ->
                            val selected = voice.id == selectedVoiceId
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectVoice(voice.id) },
                                label = { Text("${voice.displayName} (${voice.languageLabel.substringBefore(' ')})") },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { onPreviewVoice(previewTargetVoice.id) },
                            enabled = previewingVoiceId == null,
                        ) {
                            if (isPreviewingThisPack) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Preview ${previewTargetVoice.displayName}")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remove voice pack",
                            )
                        }
                    }
                } else {
                    val onlyVoice = pack.voices.first()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onlyVoice.id == selectedVoiceId) {
                            FilledTonalButton(onClick = {}, enabled = false) {
                                Text("Active")
                            }
                        } else {
                            Button(onClick = { onSelectVoice(onlyVoice.id) }) {
                                Text("Use Voice")
                            }
                        }
                        OutlinedButton(
                            onClick = { onPreviewVoice(onlyVoice.id) },
                            enabled = previewingVoiceId == null,
                        ) {
                            if (isPreviewingThisPack) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Preview")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete voice pack",
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onDownload,
                    enabled = !isAnyDownloadBusy,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Download")
                }
            }
        }
    }
}

private fun formatByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}
