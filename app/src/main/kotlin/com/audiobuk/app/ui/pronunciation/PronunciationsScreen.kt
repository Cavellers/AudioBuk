package com.audiobuk.app.ui.pronunciation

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import com.audiobuk.app.data.tts.DetectedUnusualTerm

private data class EditRuleDialogState(
    val term: String,
    val replacement: String,
    val lockTerm: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PronunciationsScreen(
    viewModel: PronunciationsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var dialogState by remember { mutableStateOf<EditRuleDialogState?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val autoSuggestionCount = remember(uiState.detectedTerms) {
        uiState.detectedTerms.count { !it.suggestedReplacement.equals(it.term, ignoreCase = true) }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Pronunciations")
                        if (uiState.bookTitle.isNotBlank()) {
                            Text(
                                text = uiState.bookTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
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
                    IconButton(
                        onClick = {
                            dialogState = EditRuleDialogState(term = "", replacement = "", lockTerm = false)
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add custom pronunciation",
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (uiState.savedRules.isNotEmpty()) {
                item {
                    Text(
                        text = "Active Rules (${uiState.savedRules.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                items(items = uiState.savedRules, key = { "rule_${it.id}" }) { rule ->
                    SavedRuleRow(
                        rule = rule,
                        isPreviewing = uiState.isPreviewingText == rule.replacement,
                        onPreview = { viewModel.testPronunciation(rule.replacement) },
                        onToggle = { enabled -> viewModel.toggleRule(rule.id, enabled) },
                        onEdit = {
                            dialogState = EditRuleDialogState(
                                term = rule.term,
                                replacement = rule.replacement,
                                lockTerm = true,
                            )
                        },
                        onDelete = { viewModel.deleteRule(rule.id) },
                    )
                    HorizontalDivider()
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Auto-Detected Unusual Terms",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap the speaker icon to hear how the narrator pronounces a book term, or tap Fix to adjust its phonetic spelling.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (autoSuggestionCount > 0) {
                            Spacer(modifier = Modifier.height(10.dp))
                            FilledTonalButton(
                                onClick = { viewModel.applySuggestedFixes() },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoFixHigh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Auto-Apply $autoSuggestionCount Suggested Fixes")
                            }
                        }
                    }
                }
            }

            when {
                uiState.isScanning -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Scanning book for unusual names...")
                            }
                        }
                    }
                }

                uiState.detectedTerms.isEmpty() -> {
                    item {
                        Text(
                            text = "No additional unusual terms detected. Use + above to add any custom word or phrase.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }

                else -> {
                    items(items = uiState.detectedTerms, key = { "term_${it.term.lowercase()}" }) { item ->
                        DetectedTermRow(
                            detected = item,
                            isPreviewing = uiState.isPreviewingText == item.term,
                            onPreview = { viewModel.testPronunciation(item.term) },
                            onFix = {
                                dialogState = EditRuleDialogState(
                                    term = item.term,
                                    replacement = item.suggestedReplacement,
                                    lockTerm = true,
                                )
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    dialogState?.let { current ->
        var termInput by remember(current) { mutableStateOf(current.term) }
        var replacementInput by remember(current) { mutableStateOf(current.replacement) }

        AlertDialog(
            onDismissRequest = { dialogState = null },
            title = { Text(if (current.lockTerm) "Pronunciation for ${current.term}" else "Add Pronunciation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = termInput,
                        onValueChange = { termInput = it },
                        label = { Text("Book word or phrase") },
                        enabled = !current.lockTerm,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = replacementInput,
                        onValueChange = { replacementInput = it },
                        label = { Text("Spoken phonetic spelling") },
                        placeholder = { Text("e.g. Kah-len-dar") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(
                                onClick = { viewModel.testPronunciation(replacementInput) },
                                enabled = replacementInput.isNotBlank() && uiState.isPreviewingText == null,
                            ) {
                                if (uiState.isPreviewingText == replacementInput.trim()) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Test pronunciation",
                                    )
                                }
                            }
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveRule(termInput, replacementInput)
                        dialogState = null
                    },
                    enabled = termInput.isNotBlank() && replacementInput.isNotBlank(),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogState = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SavedRuleRow(
    rule: PronunciationRuleEntity,
    isPreviewing: Boolean,
    onPreview: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                text = "${rule.term} → ${rule.replacement}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPreview) {
                    if (isPreviewing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Hear pronunciation",
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit rule",
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete rule",
                    )
                }
            }
        },
    )
}

@Composable
private fun DetectedTermRow(
    detected: DetectedUnusualTerm,
    isPreviewing: Boolean,
    onPreview: () -> Unit,
    onFix: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                text = "${detected.term} (${detected.occurrences}×)",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = detected.sampleSnippet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPreview) {
                    if (isPreviewing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Hear current pronunciation",
                        )
                    }
                }
                TextButton(onClick = onFix) {
                    Text("Fix")
                }
            }
        },
    )
}
