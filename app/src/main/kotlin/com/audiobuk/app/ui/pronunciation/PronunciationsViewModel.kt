package com.audiobuk.app.ui.pronunciation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import com.audiobuk.app.data.repository.LibraryRepository
import com.audiobuk.app.data.tts.DetectedUnusualTerm
import com.audiobuk.app.data.tts.PronunciationPreviewPlayer
import com.audiobuk.app.data.tts.UnusualTermScanner
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.playback.AudiobookPlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PronunciationsUiState(
    val bookTitle: String = "",
    val savedRules: List<PronunciationRuleEntity> = emptyList(),
    val detectedTerms: List<DetectedUnusualTerm> = emptyList(),
    val isScanning: Boolean = true,
    val isPreviewingText: String? = null,
    val hasInstalledVoice: Boolean = false,
    val statusMessage: String? = null,
)

class PronunciationsViewModel(
    private val bookId: Long,
    private val libraryRepository: LibraryRepository,
    private val playbackController: AudiobookPlaybackController,
    private val previewPlayer: PronunciationPreviewPlayer,
    private val voiceModelManager: VoiceModelManager,
) : ViewModel() {
    private val detectedTermsRaw = MutableStateFlow<List<DetectedUnusualTerm>>(emptyList())
    private val isScanning = MutableStateFlow(true)
    private val isPreviewingText = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    private data class ScanUiSlice(
        val detected: List<DetectedUnusualTerm>,
        val scanning: Boolean,
        val previewing: String?,
        val message: String?,
    )

    val uiState: StateFlow<PronunciationsUiState> =
        combine(
            libraryRepository.observeBook(bookId),
            libraryRepository.observePronunciationRules(bookId),
            voiceModelManager.installedPackIds,
            combine(detectedTermsRaw, isScanning, isPreviewingText, statusMessage, ::ScanUiSlice),
        ) { book, rules, installedPacks, scan ->
            val savedLower = rules.map { it.term.lowercase() }.toSet()
            PronunciationsUiState(
                bookTitle = book?.title.orEmpty(),
                savedRules = rules,
                detectedTerms = scan.detected.filterNot { it.term.lowercase() in savedLower },
                isScanning = scan.scanning,
                isPreviewingText = scan.previewing,
                hasInstalledVoice = installedPacks.isNotEmpty(),
                statusMessage = scan.message,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PronunciationsUiState(),
        )

    init {
        scanBookTerms()
    }

    fun scanBookTerms() {
        viewModelScope.launch {
            isScanning.value = true
            val chapters = libraryRepository.getChapters(bookId)
            val detected = withContext(Dispatchers.Default) {
                UnusualTermScanner.scan(
                    chapterTexts = chapters.map { it.textContent },
                    limit = 35,
                )
            }
            detectedTermsRaw.value = detected
            isScanning.value = false
        }
    }

    fun applySuggestedFixes() {
        val candidates = uiState.value.detectedTerms.filter {
            !it.suggestedReplacement.equals(it.term, ignoreCase = true)
        }
        if (candidates.isEmpty()) {
            statusMessage.value = "No automatic phonetic suggestions pending"
            return
        }
        viewModelScope.launch {
            candidates.forEach { detected ->
                libraryRepository.upsertPronunciationRule(
                    PronunciationRuleEntity(
                        bookId = bookId,
                        term = detected.term,
                        replacement = detected.suggestedReplacement,
                        enabled = true,
                    )
                )
            }
            playbackController.onBookPronunciationsChanged(bookId)
            statusMessage.value = "Applied ${candidates.size} suggested pronunciations"
        }
    }

    fun saveRule(term: String, replacement: String) {
        val cleanTerm = term.trim()
        val cleanReplacement = replacement.trim()
        if (cleanTerm.isEmpty() || cleanReplacement.isEmpty()) return

        viewModelScope.launch {
            libraryRepository.upsertPronunciationRule(
                PronunciationRuleEntity(
                    bookId = bookId,
                    term = cleanTerm,
                    replacement = cleanReplacement,
                    enabled = true,
                )
            )
            playbackController.onBookPronunciationsChanged(bookId)
            statusMessage.value = "Saved pronunciation for \"$cleanTerm\""
        }
    }

    fun toggleRule(ruleId: Long, enabled: Boolean) {
        viewModelScope.launch {
            libraryRepository.setPronunciationRuleEnabled(ruleId, enabled)
            playbackController.onBookPronunciationsChanged(bookId)
        }
    }

    fun deleteRule(ruleId: Long) {
        viewModelScope.launch {
            libraryRepository.deletePronunciationRule(ruleId)
            playbackController.onBookPronunciationsChanged(bookId)
            statusMessage.value = "Pronunciation rule removed"
        }
    }

    fun testPronunciation(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (voiceModelManager.getActiveInstalledVoice() == null) {
            statusMessage.value = "Download an offline voice in Settings first"
            return
        }
        viewModelScope.launch {
            isPreviewingText.value = trimmed
            runCatching {
                previewPlayer.speakPreview(trimmed)
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to play preview"
            }
            isPreviewingText.value = null
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    override fun onCleared() {
        previewPlayer.stop()
        super.onCleared()
    }
}
