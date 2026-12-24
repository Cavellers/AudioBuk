package com.audiobuk.app.data.tts

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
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
        onProgress: suspend (completedChunks: Int, totalChunks: Int) -> Unit = { _, _ -> },
    ): SynthesizedChapter

    suspend fun releaseEngine()
}

class SherpaOnnxSynthesizer(
    private val voiceModelManager: VoiceModelManager,
    private val chunkStore: ChapterChunkStore,
) : ChapterSynthesizer {
    private val synthesisMutex = Mutex()

    private var loadedModelId: String? = null
    private var offlineTts: OfflineTts? = null

    override suspend fun synthesizeChunk(
        bookId: Long,
        chapterId: Long,
        chunkIndex: Int,
        chunk: NarrationChunk,
        voiceId: String?,
    ): CachedAudioChunk = withContext(Dispatchers.Default) {
        val voice = resolveVoice(voiceId)
        val existing = chunkStore.getCachedChunk(bookId, voice.spec.id, chapterId, chunkIndex)
        if (existing != null) return@withContext existing

        synthesisMutex.withLock {
            ensureActive()
            val cachedAgain = chunkStore.getCachedChunk(bookId, voice.spec.id, chapterId, chunkIndex)
            if (cachedAgain != null) return@withLock cachedAgain

            val tts = getOrLoadEngineLocked(voice)
            val sampleRate = tts.sampleRate().takeIf { it > 0 } ?: FALLBACK_SAMPLE_RATE
            val chapterDir = chunkStore.chapterDir(bookId, voice.spec.id, chapterId).apply { mkdirs() }
            val (tempFile, targetFile, sink) = createChunkSink(chapterDir, chunkIndex, sampleRate)

            try {
                ensureActive()
                val generated = tts.generate(text = chunk.text, sid = 0, speed = 1.0f)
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
                    voiceId = voice.spec.id,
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
        onProgress: suspend (completedChunks: Int, totalChunks: Int) -> Unit,
    ): SynthesizedChapter = withContext(Dispatchers.Default) {
        val voice = resolveVoice(voiceId)
        val chunks = TextChunker.chunkChapter(
            chapterTitle = chapterTitle,
            textContent = textContent,
        )
        if (chunks.isEmpty()) {
            throw IllegalStateException("Chapter has no speakable text.")
        }

        var totalDurationMs = 0L
        onProgress(0, chunks.size)
        chunks.forEachIndexed { index, chunk ->
            ensureActive()
            val cached = synthesizeChunk(
                bookId = bookId,
                chapterId = chapterId,
                chunkIndex = index,
                chunk = chunk,
                voiceId = voice.spec.id,
            )
            totalDurationMs += cached.durationMs
            onProgress(index + 1, chunks.size)
        }

        SynthesizedChapter(
            audioDirectoryPath = chunkStore.chapterDir(bookId, voice.spec.id, chapterId).absolutePath,
            voiceModelId = voice.spec.id,
            durationMs = totalDurationMs,
        )
    }

    override suspend fun releaseEngine() {
        synthesisMutex.withLock {
            releaseEngineLocked()
        }
    }

    private fun resolveVoice(requestedVoiceId: String?): InstalledVoiceFiles {
        if (!requestedVoiceId.isNullOrBlank()) {
            val resolved = voiceModelManager.resolveInstalledVoice(requestedVoiceId)
            if (resolved != null) return resolved
        }
        return voiceModelManager.getActiveInstalledVoice()
            ?: throw IllegalStateException("No offline voice installed. Download a voice model in Settings first.")
    }

    private fun getOrLoadEngineLocked(voice: InstalledVoiceFiles): OfflineTts {
        val existing = offlineTts
        if (existing != null && loadedModelId == voice.spec.id) {
            return existing
        }

        releaseEngineLocked()

        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = voice.modelPath,
                    tokens = voice.tokensPath,
                    dataDir = voice.dataDirPath,
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu",
            ),
            maxNumSentences = 1,
        )

        val created = OfflineTts(assetManager = null, config = config)
        offlineTts = created
        loadedModelId = voice.spec.id
        return created
    }

    private fun releaseEngineLocked() {
        offlineTts?.release()
        offlineTts = null
        loadedModelId = null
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
        private const val FALLBACK_SAMPLE_RATE = 22_050
        private const val MIN_WRITTEN_DURATION_MS = 100L
    }
}
