package com.audiobuk.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.ChapterSynthesizer
import com.audiobuk.app.data.tts.VoiceDownloadState
import com.audiobuk.app.data.tts.VoiceModelCatalog
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.data.tts.VoiceModelSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val models: List<VoiceModelSpec> = VoiceModelCatalog.models,
    val selectedModelId: String = VoiceModelCatalog.defaultModel.id,
    val installedModelIds: Set<String> = emptySet(),
    val downloadState: VoiceDownloadState = VoiceDownloadState.Idle,
    val cacheSizeBytes: Long = 0L,
    val statusMessage: String? = null,
)

class SettingsViewModel(
    private val voiceModelManager: VoiceModelManager,
    private val chapterSynthesizer: ChapterSynthesizer,
    private val chapterCacheScheduler: ChapterCacheScheduler,
) : ViewModel() {
    private val cacheSizeBytes = MutableStateFlow(0L)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> =
        combine(
            voiceModelManager.selectedModelId,
            voiceModelManager.installedModelIds,
            voiceModelManager.downloadState,
            cacheSizeBytes,
            statusMessage,
        ) { selectedId, installedIds, downloadState, cacheBytes, message ->
            SettingsUiState(
                models = VoiceModelCatalog.models,
                selectedModelId = selectedId,
                installedModelIds = installedIds,
                downloadState = downloadState,
                cacheSizeBytes = cacheBytes,
                statusMessage = message,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(),
        )

    init {
        refreshCacheSize()
    }

    fun selectModel(modelId: String) {
        if (modelId in voiceModelManager.installedModelIds.value) {
            voiceModelManager.selectModel(modelId)
            viewModelScope.launch {
                chapterSynthesizer.releaseEngine()
            }
        }
    }

    fun downloadModel(modelId: String) {
        viewModelScope.launch {
            val result = voiceModelManager.downloadModel(modelId)
            result.onSuccess {
                chapterSynthesizer.releaseEngine()
                statusMessage.value = "${it.spec.displayName} voice installed and active"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Failed to download voice model"
            }
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            chapterSynthesizer.releaseEngine()
            voiceModelManager.deleteModel(modelId)
            statusMessage.value = "Voice model deleted"
        }
    }

    fun clearAudioCache() {
        viewModelScope.launch {
            chapterCacheScheduler.clearAllAudioCache()
            refreshCacheSize()
            statusMessage.value = "Cached chapter audio cleared"
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            cacheSizeBytes.value = chapterCacheScheduler.computeCacheSizeBytes()
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
        voiceModelManager.clearDownloadError()
    }
}
