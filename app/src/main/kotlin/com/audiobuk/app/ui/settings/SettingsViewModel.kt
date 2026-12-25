package com.audiobuk.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobuk.app.data.tts.ChapterCacheScheduler
import com.audiobuk.app.data.tts.ChapterSynthesizer
import com.audiobuk.app.data.tts.PronunciationPreviewPlayer
import com.audiobuk.app.data.tts.VoiceDownloadState
import com.audiobuk.app.data.tts.VoiceModelCatalog
import com.audiobuk.app.data.tts.VoiceModelManager
import com.audiobuk.app.data.tts.VoicePackSpec
import kotlinx.coroutines.Job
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
    val previewingVoiceId: String? = null,
    val cacheSizeBytes: Long = 0L,
    val statusMessage: String? = null,
)

class SettingsViewModel(
    private val voiceModelManager: VoiceModelManager,
    private val chapterSynthesizer: ChapterSynthesizer,
    private val chapterCacheScheduler: ChapterCacheScheduler,
    private val previewPlayer: PronunciationPreviewPlayer,
) : ViewModel() {
    private val cacheSizeBytes = MutableStateFlow(0L)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val previewingVoiceId = MutableStateFlow<String?>(null)
    private var previewJob: Job? = null

    private data class SettingsExtraState(
        val previewingVoiceId: String?,
        val cacheBytes: Long,
        val message: String?,
    )

    val uiState: StateFlow<SettingsUiState> =
        combine(
            voiceModelManager.selectedVoiceId,
            voiceModelManager.installedPackIds,
            voiceModelManager.downloadState,
            combine(previewingVoiceId, cacheSizeBytes, statusMessage, ::SettingsExtraState),
        ) { selectedVoiceId, installedPackIds, downloadState, extra ->
            SettingsUiState(
                packs = VoiceModelCatalog.packs,
                selectedVoiceId = selectedVoiceId,
                installedPackIds = installedPackIds,
                downloadState = downloadState,
                previewingVoiceId = extra.previewingVoiceId,
                cacheSizeBytes = extra.cacheBytes,
                statusMessage = extra.message,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(),
        )

    init {
        refreshCacheSize()
        viewModelScope.launch {
            runCatching { chapterSynthesizer.warmUp() }
        }
    }

    fun selectVoice(voiceId: String) {
        if (voiceModelManager.resolveInstalledVoice(voiceId) != null) {
            voiceModelManager.selectVoice(voiceId)
            val voiceName = VoiceModelCatalog.findVoiceById(voiceId)?.displayName ?: "voice"
            statusMessage.value = "Active narrator set to $voiceName"
            viewModelScope.launch {
                runCatching { chapterSynthesizer.warmUp(voiceId) }
            }
        }
    }

    fun previewVoice(voiceId: String) {
        if (voiceModelManager.resolveInstalledVoice(voiceId) == null) return
        previewJob?.cancel()
        previewPlayer.stop()
        previewJob = viewModelScope.launch {
            previewingVoiceId.value = voiceId
            runCatching {
                previewPlayer.speakPreview(
                    text = SAMPLE_PREVIEW_TEXT,
                    voiceId = voiceId,
                )
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to preview voice"
            }
            previewingVoiceId.value = null
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        previewPlayer.stop()
        previewingVoiceId.value = null
    }

    fun downloadPack(packId: String) {
        viewModelScope.launch {
            val result = voiceModelManager.downloadPack(packId)
            result.onSuccess { pack ->
                chapterSynthesizer.releaseEngine()
                statusMessage.value = "${pack.displayName} installed"
                launch {
                    runCatching { chapterSynthesizer.warmUp() }
                }
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Failed to download voice pack"
            }
        }
    }

    fun deletePack(packId: String) {
        viewModelScope.launch {
            stopPreview()
            previewPlayer.clearCache()
            chapterSynthesizer.releaseEngine()
            voiceModelManager.deletePack(packId)
            statusMessage.value = "Voice pack deleted"
        }
    }

    fun clearAudioCache() {
        viewModelScope.launch {
            previewPlayer.clearCache()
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

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }

    companion object {
        private const val SAMPLE_PREVIEW_TEXT =
            "Evening light settled gently over the quiet harbor."
    }
}
