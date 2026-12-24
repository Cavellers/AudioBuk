package com.audiobuk.app.data.tts

data class VoiceModelSpec(
    val id: String,
    val displayName: String,
    val languageLabel: String,
    val description: String,
    val archiveUrl: String,
    val sha256: String,
    val approximateSizeMb: Int,
)

object VoiceModelCatalog {
    val models: List<VoiceModelSpec> = listOf(
        VoiceModelSpec(
            id = "vits-piper-en_US-lessac-medium",
            displayName = "Lessac",
            languageLabel = "English (US)",
            description = "Balanced narration voice suited for long listening sessions",
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            sha256 = "9e3febfacf0abf4270172d2958bcec246032b7e88efc2720840cc80c93de334e",
            approximateSizeMb = 64,
        ),
        VoiceModelSpec(
            id = "vits-piper-en_GB-alan-medium",
            displayName = "Alan",
            languageLabel = "English (UK)",
            description = "Clear British narrator voice for fiction and non-fiction",
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-alan-medium.tar.bz2",
            sha256 = "a48d4017da0f77668b27bed63fe6e04dd64c6397e1fadad4f460efb0ef7c9012",
            approximateSizeMb = 64,
        ),
        VoiceModelSpec(
            id = "vits-piper-en_US-amy-medium",
            displayName = "Amy",
            languageLabel = "English (US)",
            description = "Smooth female voice with clear articulation",
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium.tar.bz2",
            sha256 = "9a5d1fc497f85e8022b785bff5f8105203b1e33099ee6265203efc70b0cb0264",
            approximateSizeMb = 64,
        ),
    )

    val defaultModel: VoiceModelSpec = models.first()

    fun findById(id: String): VoiceModelSpec? = models.firstOrNull { it.id == id }
}

data class InstalledVoiceFiles(
    val spec: VoiceModelSpec,
    val modelPath: String,
    val tokensPath: String,
    val dataDirPath: String,
)
