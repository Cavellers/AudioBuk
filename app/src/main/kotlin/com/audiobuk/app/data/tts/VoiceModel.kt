package com.audiobuk.app.data.tts

enum class VoiceEngineType {
    KOKORO,
    PIPER_VITS,
}

data class VoiceProfile(
    val id: String,
    val packId: String,
    val speakerId: Int,
    val displayName: String,
    val languageLabel: String,
    val description: String,
    val engineType: VoiceEngineType,
)

data class VoicePackSpec(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val description: String,
    val engineType: VoiceEngineType,
    val archiveUrl: String,
    val sha256: String,
    val approximateSizeMb: Int,
    val voices: List<VoiceProfile>,
)

object VoiceModelCatalog {
    const val KOKORO_EN_PACK_ID = "kokoro-int8-en-v0_19"

    val packs: List<VoicePackSpec> = listOf(
        VoicePackSpec(
            id = KOKORO_EN_PACK_ID,
            displayName = "Kokoro Expressive Pack",
            subtitle = "11 English narrators (US & UK)",
            description = "Expressive neural storytelling voices with natural dialogue cadence",
            engineType = VoiceEngineType.KOKORO,
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-en-v0_19.tar.bz2",
            sha256 = "c9f0dd393615805b0bab050c340834d5e684e732aec91c0e860cd30e982c08bd",
            approximateSizeMb = 99,
            voices = listOf(
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:9",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 9,
                    displayName = "George",
                    languageLabel = "UK Male • Kokoro",
                    description = "Warm British narrator suited for novels and epics",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:6",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 6,
                    displayName = "Michael",
                    languageLabel = "US Male • Kokoro",
                    description = "Deep American storytelling voice",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:1",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 1,
                    displayName = "Bella",
                    languageLabel = "US Female • Kokoro",
                    description = "Expressive American narrator with smooth pacing",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:7",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 7,
                    displayName = "Emma",
                    languageLabel = "UK Female • Kokoro",
                    description = "Clear British narrator for fiction and non-fiction",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:10",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 10,
                    displayName = "Lewis",
                    languageLabel = "UK Male • Kokoro",
                    description = "Poised British narrator with crisp diction",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:5",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 5,
                    displayName = "Adam",
                    languageLabel = "US Male • Kokoro",
                    description = "Steady American narrator for long sessions",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:3",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 3,
                    displayName = "Sarah",
                    languageLabel = "US Female • Kokoro",
                    description = "Balanced American voice with natural tone",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:2",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 2,
                    displayName = "Nicole",
                    languageLabel = "US Female • Kokoro",
                    description = "Soft atmospheric narrator for quiet listening",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:8",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 8,
                    displayName = "Isabella",
                    languageLabel = "UK Female • Kokoro",
                    description = "Warm British voice with gentle cadence",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:4",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 4,
                    displayName = "Sky",
                    languageLabel = "US Female • Kokoro",
                    description = "Bright contemporary American voice",
                    engineType = VoiceEngineType.KOKORO,
                ),
                VoiceProfile(
                    id = "$KOKORO_EN_PACK_ID:0",
                    packId = KOKORO_EN_PACK_ID,
                    speakerId = 0,
                    displayName = "Grace",
                    languageLabel = "US Female • Kokoro",
                    description = "Classic balanced Kokoro voice",
                    engineType = VoiceEngineType.KOKORO,
                ),
            ),
        ),
        VoicePackSpec(
            id = "vits-piper-en_US-lessac-medium",
            displayName = "Lessac (Fast)",
            subtitle = "English (US) • Piper",
            description = "Lightweight fast-rendering voice for older CPUs",
            engineType = VoiceEngineType.PIPER_VITS,
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            sha256 = "9e3febfacf0abf4270172d2958bcec246032b7e88efc2720840cc80c93de334e",
            approximateSizeMb = 64,
            voices = listOf(
                VoiceProfile(
                    id = "vits-piper-en_US-lessac-medium",
                    packId = "vits-piper-en_US-lessac-medium",
                    speakerId = 0,
                    displayName = "Lessac",
                    languageLabel = "US • Piper",
                    description = "Fast lightweight US narrator",
                    engineType = VoiceEngineType.PIPER_VITS,
                ),
            ),
        ),
        VoicePackSpec(
            id = "vits-piper-en_GB-alan-medium",
            displayName = "Alan (Fast)",
            subtitle = "English (UK) • Piper",
            description = "Lightweight fast-rendering British narrator",
            engineType = VoiceEngineType.PIPER_VITS,
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-alan-medium.tar.bz2",
            sha256 = "a48d4017da0f77668b27bed63fe6e04dd64c6397e1fadad4f460efb0ef7c9012",
            approximateSizeMb = 64,
            voices = listOf(
                VoiceProfile(
                    id = "vits-piper-en_GB-alan-medium",
                    packId = "vits-piper-en_GB-alan-medium",
                    speakerId = 0,
                    displayName = "Alan",
                    languageLabel = "UK • Piper",
                    description = "Fast lightweight UK narrator",
                    engineType = VoiceEngineType.PIPER_VITS,
                ),
            ),
        ),
        VoicePackSpec(
            id = "vits-piper-en_US-amy-medium",
            displayName = "Amy (Fast)",
            subtitle = "English (US) • Piper",
            description = "Lightweight fast-rendering female voice",
            engineType = VoiceEngineType.PIPER_VITS,
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium.tar.bz2",
            sha256 = "9a5d1fc497f85e8022b785bff5f8105203b1e33099ee6265203efc70b0cb0264",
            approximateSizeMb = 64,
            voices = listOf(
                VoiceProfile(
                    id = "vits-piper-en_US-amy-medium",
                    packId = "vits-piper-en_US-amy-medium",
                    speakerId = 0,
                    displayName = "Amy",
                    languageLabel = "US Female • Piper",
                    description = "Fast lightweight US female narrator",
                    engineType = VoiceEngineType.PIPER_VITS,
                ),
            ),
        ),
    )

    val allVoices: List<VoiceProfile> = packs.flatMap { it.voices }
    val defaultVoice: VoiceProfile = allVoices.first()

    fun findPackById(packId: String): VoicePackSpec? = packs.firstOrNull { it.id == packId }

    fun findVoiceById(voiceId: String): VoiceProfile? = allVoices.firstOrNull { it.id == voiceId }
}

data class InstalledVoiceFiles(
    val profile: VoiceProfile,
    val pack: VoicePackSpec,
    val modelPath: String,
    val tokensPath: String,
    val dataDirPath: String,
    val voicesPath: String = "",
)
