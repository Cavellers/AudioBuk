package com.audiobuk.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.ChapterSynthesizer
import com.audiobuk.app.data.tts.VoiceDownloadState
import com.audiobuk.app.data.tts.VoiceModelCatalog
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.data.tts.VoicePackSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val packs: List<VoicePackSpec> = VoiceModelCatalog.packs,
    val selectedVoiceId: String = VoiceModelCatalog.defaultVoice.id,
    val installedPackIds: Set<String> = emptySet(),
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
            voiceModelManager.selectedVoiceId,
            voiceModelManager.installedPackIds,
            voiceModelManager.downloadState,
            cacheSizeBytes,
            statusMessage,
        ) { selectedVoiceId, installedPackIds, downloadState, cacheBytes, message ->
            SettingsUiState(
                packs = VoiceModelCatalog.packs,
                selectedVoiceId = selectedVoiceId,
                installedPackIds = installedPackIds,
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

    fun selectVoice(voiceId: String) {
        if (voiceModelManager.resolveInstalledVoice(voiceId) != null) {
            voiceModelManager.selectVoice(voiceId)
            val voiceName = VoiceModelCatalog.findVoiceById(voiceId)?.displayName ?: "voice"
            statusMessage.value = "Active narrator set to $voiceName"
        }
    }

    fun downloadPack(packId: String) {
        viewModelScope.launch {
            val result = voiceModelManager.downloadPack(packId)
            result.onSuccess { pack ->
                chapterSynthesizer.releaseEngine()
                statusMessage.value = "${pack.displayName} installed"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Failed to download voice pack"
            }
        }
    }

    fun deletePack(packId: String) {
        viewModelScope.launch {
            chapterSynthesizer.releaseEngine()
            voiceModelManager.deletePack(packId)
            statusMessage.value = "Voice pack deleted"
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
