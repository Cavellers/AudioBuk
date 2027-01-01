package com.audiobuk.app.data.tts

import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class SynthesizedChapter(
    val audioDirectoryPath: String,
    val voiceModelId: String,
    val durationMs: Long,
)

data class SynthesizedPreview(
    val samples: FloatArray,
    val sampleRate: Int,
)

interface ChapterSynthesizer {
    suspend fun synthesizeChunk(
        bookId: Long,
        chapterId: Long,
        chunkIndex: Int,
        chunk: NarrationChunk,
        voiceId: String? = null,
    ): CachedAudioChunk

    suspend fun synthesizeChapter(
        bookId: Long,
        chapterId: Long,
        chapterTitle: String,
        textContent: String,
        voiceId: String? = null,
        pronunciationRules: List<PronunciationRuleEntity> = emptyList(),
        onProgress: suspend (completedChunks: Int, totalChunks: Int) -> Unit = { _, _ -> },
    ): SynthesizedChapter

    suspend fun synthesizePreview(
        text: String,
        voiceId: String? = null,
    ): SynthesizedPreview

    suspend fun warmUp(voiceId: String? = null)

    suspend fun releaseEngine()
}

class SherpaOnnxSynthesizer(
    private val voiceModelManager: VoiceModelManager,
    private val chunkStore: ChapterChunkStore,
) : ChapterSynthesizer {
    private val synthesisMutex = Mutex()

    @Volatile
    private var loadedPackId: String? = null
    @Volatile
    private var offlineTts: OfflineTts? = null

    override suspend fun synthesizeChunk(
        bookId: Long,
        chapterId: Long,
        chunkIndex: Int,
        chunk: NarrationChunk,
        voiceId: String?,
    ): CachedAudioChunk = withContext(Dispatchers.Default) {
        val voice = resolveVoice(voiceId)
        val existing = chunkStore.getCachedChunk(bookId, voice.profile.id, chapterId, chunkIndex)
        if (existing != null) return@withContext existing

        synthesisMutex.withLock {
            ensureActive()
            val cachedAgain = chunkStore.getCachedChunk(bookId, voice.profile.id, chapterId, chunkIndex)
            if (cachedAgain != null) return@withLock cachedAgain

            val tts = getOrLoadEngineLocked(voice)
            val sampleRate = tts.sampleRate().takeIf { it > 0 } ?: FALLBACK_SAMPLE_RATE
            val chapterDir = chunkStore.chapterDir(bookId, voice.profile.id, chapterId).apply { mkdirs() }
            val (tempFile, targetFile, sink) = createChunkSink(chapterDir, chunkIndex, sampleRate)

            try {
                ensureActive()
                val generated = tts.generate(
                    text = chunk.text,
                    sid = voice.profile.speakerId,
                    speed = 1.0f,
                )
                if (generated.samples.isNotEmpty()) {
                    sink.writeSamples(generated.samples)
                }
                if (chunk.pauseAfterMs > 0L) {
                    sink.writeSilence(chunk.pauseAfterMs)
                }

                val durationMs = sink.finish().coerceAtLeast(MIN_WRITTEN_DURATION_MS)
                deleteChunkVariants(chapterDir, chunkIndex)
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                chunkStore.recordChunk(
                    bookId = bookId,
                    voiceId = voice.profile.id,
                    chapterId = chapterId,
                    chunkIndex = chunkIndex,
                    audioFile = targetFile,
                    durationMs = durationMs,
                )

                CachedAudioChunk(
                    chunkIndex = chunkIndex,
                    file = targetFile,
                    durationMs = durationMs,
                )
            } catch (e: Throwable) {
                runCatching { sink.close() }
                tempFile.delete()
                throw e
            }
        }
    }

    override suspend fun synthesizeChapter(
        bookId: Long,
        chapterId: Long,
        chapterTitle: String,
        textContent: String,
        voiceId: String?,
        pronunciationRules: List<PronunciationRuleEntity>,
        onProgress: suspend (completedChunks: Int, totalChunks: Int) -> Unit,
    ): SynthesizedChapter = withContext(Dispatchers.Default) {
        val voice = resolveVoice(voiceId)
        val displayChunks = TextChunker.chunkChapter(
            chapterTitle = chapterTitle,
            textContent = textContent,
        )
        if (displayChunks.isEmpty()) {
            throw IllegalStateException("Chapter has no speakable text.")
        }
        val chunks = PronunciationProcessor.applyToChunks(displayChunks, pronunciationRules)

        var totalDurationMs = 0L
        onProgress(0, chunks.size)
        chunks.forEachIndexed { index, chunk ->
            ensureActive()
            val cached = synthesizeChunk(
                bookId = bookId,
                chapterId = chapterId,
                chunkIndex = index,
                chunk = chunk,
                voiceId = voice.profile.id,
            )
            totalDurationMs += cached.durationMs
            onProgress(index + 1, chunks.size)
        }

        SynthesizedChapter(
            audioDirectoryPath = chunkStore.chapterDir(bookId, voice.profile.id, chapterId).absolutePath,
            voiceModelId = voice.profile.id,
            durationMs = totalDurationMs,
        )
    }

    override suspend fun synthesizePreview(
        text: String,
        voiceId: String?,
    ): SynthesizedPreview = withContext(Dispatchers.Default) {
        val voice = resolveVoice(voiceId)
        synthesisMutex.withLock {
            ensureActive()
            val tts = getOrLoadEngineLocked(voice)
            val generated = tts.generate(
                text = text,
                sid = voice.profile.speakerId,
                speed = 1.0f,
            )
            SynthesizedPreview(
                samples = generated.samples,
                sampleRate = generated.sampleRate.takeIf { it > 0 } ?: FALLBACK_SAMPLE_RATE,
            )
        }
    }

    override suspend fun warmUp(voiceId: String?) = withContext(Dispatchers.Default) {
        val voice = resolveVoiceOrNull(voiceId) ?: return@withContext
        if (offlineTts != null && loadedPackId == voice.pack.id) return@withContext
        synthesisMutex.withLock {
            ensureActive()
            getOrLoadEngineLocked(voice)
        }
        Unit
    }

    override suspend fun releaseEngine() {
        synthesisMutex.withLock {
            releaseEngineLocked()
        }
    }

    private fun resolveVoiceOrNull(requestedVoiceId: String?): InstalledVoiceFiles? {
        if (!requestedVoiceId.isNullOrBlank()) {
            val resolved = voiceModelManager.resolveInstalledVoice(requestedVoiceId)
            if (resolved != null) return resolved
        }
        return voiceModelManager.getActiveInstalledVoice()
    }

    private fun resolveVoice(requestedVoiceId: String?): InstalledVoiceFiles {
        return resolveVoiceOrNull(requestedVoiceId)
            ?: throw IllegalStateException("No offline voice installed. Download a voice model in Settings first.")
    }

    private fun getOrLoadEngineLocked(voice: InstalledVoiceFiles): OfflineTts {
        val existing = offlineTts
        if (existing != null && loadedPackId == voice.pack.id) {
            return existing
        }

        releaseEngineLocked()

        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        val modelConfig = when (voice.pack.engineType) {
            VoiceEngineType.KOKORO -> OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = voice.modelPath,
                    voices = voice.voicesPath,
                    tokens = voice.tokensPath,
                    dataDir = voice.dataDirPath,
                    lexicon = voice.lexiconPath,
                    lang = voice.lang,
                    lengthScale = 1.0f,
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu",
            )

            VoiceEngineType.PIPER_VITS -> OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = voice.modelPath,
                    tokens = voice.tokensPath,
                    dataDir = voice.dataDirPath,
                    noiseScale = 0.72f,
                    noiseScaleW = 0.85f,
                    lengthScale = 1.0f,
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu",
            )
        }

        val config = OfflineTtsConfig(
            model = modelConfig,
            maxNumSentences = 2,
            silenceScale = 0.25f,
        )

        val created = OfflineTts(assetManager = null, config = config)
        offlineTts = created
        loadedPackId = voice.pack.id
        return created
    }

    private fun releaseEngineLocked() {
        offlineTts?.release()
        offlineTts = null
        loadedPackId = null
    }

    private fun createChunkSink(
        chapterDir: File,
        chunkIndex: Int,
        sampleRate: Int,
    ): Triple<File, File, PcmAudioSink> {
        val baseName = String.format(Locale.US, "chunk_%04d", chunkIndex)
        val m4aTemp = File(chapterDir, "$baseName.m4a.tmp")
        val m4aTarget = File(chapterDir, "$baseName.m4a")
        m4aTemp.delete()

        val m4aSink = runCatching { M4aStreamEncoder(m4aTemp, sampleRate) }.getOrNull()
        if (m4aSink != null) {
            return Triple(m4aTemp, m4aTarget, m4aSink)
        }
        m4aTemp.delete()

        val wavTemp = File(chapterDir, "$baseName.wav.tmp")
        val wavTarget = File(chapterDir, "$baseName.wav")
        wavTemp.delete()
        return Triple(wavTemp, wavTarget, WavStreamWriter(wavTemp, sampleRate))
    }

    private fun deleteChunkVariants(chapterDir: File, chunkIndex: Int) {
        val baseName = String.format(Locale.US, "chunk_%04d", chunkIndex)
        File(chapterDir, "$baseName.m4a").delete()
        File(chapterDir, "$baseName.wav").delete()
    }

    companion object {
        private const val FALLBACK_SAMPLE_RATE = 24_000
        private const val MIN_WRITTEN_DURATION_MS = 100L
    }
}
