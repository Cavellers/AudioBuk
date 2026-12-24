package com.audiobuk.app.data.tts

import android.content.Context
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

data class SynthesizedChapter(
    val audioFilePath: String,
    val durationMs: Long,
)

interface ChapterSynthesizer {
    suspend fun synthesizeChapter(
        bookId: Long,
        chapterId: Long,
        chapterTitle: String,
        textContent: String,
        onProgress: suspend (completedChunks: Int, totalChunks: Int) -> Unit = { _, _ -> },
    ): SynthesizedChapter

    fun releaseEngine()
}

class SherpaOnnxSynthesizer(
    context: Context,
    private val voiceModelManager: VoiceModelManager,
) : ChapterSynthesizer {
    private val cacheRootDir = File(context.applicationContext.filesDir, "audio_cache")
    private val synthesisMutex = Mutex()

    private var loadedModelId: String? = null
    private var offlineTts: OfflineTts? = null

    override suspend fun synthesizeChapter(
        bookId: Long,
        chapterId: Long,
        chapterTitle: String,
        textContent: String,
        onProgress: suspend (completedChunks: Int, totalChunks: Int) -> Unit,
    ): SynthesizedChapter = withContext(Dispatchers.Default) {
        val voice = voiceModelManager.getActiveInstalledVoice()
            ?: throw IllegalStateException("No offline voice installed. Download a voice model in Settings first.")

        val chunks = TextChunker.chunkChapter(
            chapterTitle = chapterTitle,
            textContent = textContent,
        )
        if (chunks.isEmpty()) {
            throw IllegalStateException("Chapter has no speakable text.")
        }

        synthesisMutex.withLock {
            val tts = getOrLoadEngine(voice)
            val sampleRate = tts.sampleRate().takeIf { it > 0 } ?: FALLBACK_SAMPLE_RATE

            val bookDir = File(cacheRootDir, "book_$bookId").apply { mkdirs() }
            val (tempFile, targetFile, sink) = createAudioSink(bookDir, chapterId, sampleRate)

            try {
                onProgress(0, chunks.size)
                chunks.forEachIndexed { index, chunk ->
                    ensureActive()
                    val generated = tts.generate(text = chunk.text, sid = 0, speed = 1.0f)
                    if (generated.samples.isNotEmpty()) {
                        sink.writeSamples(generated.samples)
                        if (chunk.pauseAfterMs > 0L) {
                            sink.writeSilence(chunk.pauseAfterMs)
                        }
                    }
                    onProgress(index + 1, chunks.size)
                }

                val durationMs = sink.finish()
                deletePreviousAudioVariants(bookDir, chapterId)
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                SynthesizedChapter(
                    audioFilePath = targetFile.absolutePath,
                    durationMs = durationMs,
                )
            } catch (e: Throwable) {
                runCatching { sink.close() }
                tempFile.delete()
                throw e
            }
        }
    }

    override fun releaseEngine() {
        offlineTts?.release()
        offlineTts = null
        loadedModelId = null
    }

    private fun getOrLoadEngine(voice: InstalledVoiceFiles): OfflineTts {
        val existing = offlineTts
        if (existing != null && loadedModelId == voice.spec.id) {
            return existing
        }

        releaseEngine()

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

    private fun createAudioSink(
        bookDir: File,
        chapterId: Long,
        sampleRate: Int,
    ): Triple<File, File, PcmAudioSink> {
        val m4aTemp = File(bookDir, "chapter_${chapterId}.m4a.tmp")
        val m4aTarget = File(bookDir, "chapter_${chapterId}.m4a")
        m4aTemp.delete()

        val m4aSink = runCatching { M4aStreamEncoder(m4aTemp, sampleRate) }.getOrNull()
        if (m4aSink != null) {
            return Triple(m4aTemp, m4aTarget, m4aSink)
        }
        m4aTemp.delete()

        val wavTemp = File(bookDir, "chapter_${chapterId}.wav.tmp")
        val wavTarget = File(bookDir, "chapter_${chapterId}.wav")
        wavTemp.delete()
        return Triple(wavTemp, wavTarget, WavStreamWriter(wavTemp, sampleRate))
    }

    private fun deletePreviousAudioVariants(bookDir: File, chapterId: Long) {
        File(bookDir, "chapter_${chapterId}.m4a").delete()
        File(bookDir, "chapter_${chapterId}.wav").delete()
    }

    companion object {
        private const val FALLBACK_SAMPLE_RATE = 22_050
    }
}
