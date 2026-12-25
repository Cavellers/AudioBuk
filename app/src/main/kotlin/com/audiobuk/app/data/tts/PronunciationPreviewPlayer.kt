package com.audiobuk.app.data.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

class PronunciationPreviewPlayer(
    private val chapterSynthesizer: ChapterSynthesizer,
    private val previewCacheDir: File? = null,
) {
    private var activeTrack: AudioTrack? = null

    private data class CachedPreviewAudio(
        val sampleRate: Int,
        val pcm16: ShortArray,
    )

    suspend fun speakPreview(
        text: String,
        voiceId: String? = null,
    ) = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext

        val cacheFile = if (!voiceId.isNullOrBlank() && previewCacheDir != null) {
            previewFileFor(previewCacheDir, voiceId, clean)
        } else {
            null
        }

        val audio = cacheFile?.let { readCachedPreview(it) } ?: run {
            val preview = chapterSynthesizer.synthesizePreview(text = clean, voiceId = voiceId)
            if (preview.samples.isEmpty()) return@withContext
            val pcm16 = floatToPcm16(preview.samples)
            val generated = CachedPreviewAudio(
                sampleRate = preview.sampleRate,
                pcm16 = pcm16,
            )
            if (cacheFile != null) {
                writeCachedPreview(cacheFile, generated)
            }
            generated
        }

        if (audio.pcm16.isEmpty()) return@withContext

        stop()

        val bufferBytes = audio.pcm16.size * Short.SIZE_BYTES
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(audio.pcm16, 0, audio.pcm16.size, AudioTrack.WRITE_BLOCKING)
        activeTrack = track
        track.play()
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        previewCacheDir?.deleteRecursively()
        Unit
    }

    fun stop() {
        activeTrack?.let { track ->
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track.release()
            }
        }
        activeTrack = null
    }

    private fun previewFileFor(cacheDir: File, voiceId: String, text: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$voiceId|$text".toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }
        val safeVoice = voiceId.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        return File(cacheDir, "${safeVoice}_$digest.pcm16")
    }

    private fun readCachedPreview(file: File): CachedPreviewAudio? {
        if (!file.isFile || file.length() <= HEADER_BYTES) return null
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val magic = input.readInt()
                if (magic != CACHE_MAGIC) return null
                val sampleRate = input.readInt()
                val sampleCount = input.readInt()
                if (sampleRate <= 0 || sampleCount <= 0 || sampleCount > MAX_CACHED_SAMPLES) return null
                val pcm16 = ShortArray(sampleCount)
                for (i in 0 until sampleCount) {
                    pcm16[i] = input.readShort()
                }
                CachedPreviewAudio(sampleRate = sampleRate, pcm16 = pcm16)
            }
        }.getOrNull()
    }

    private fun writeCachedPreview(file: File, audio: CachedPreviewAudio) {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(temp.outputStream().buffered()).use { output ->
                output.writeInt(CACHE_MAGIC)
                output.writeInt(audio.sampleRate)
                output.writeInt(audio.pcm16.size)
                for (sample in audio.pcm16) {
                    output.writeShort(sample.toInt())
                }
            }
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }

    private fun floatToPcm16(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val clamped = samples[i].coerceIn(-1f, 1f)
            out[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    companion object {
        private const val CACHE_MAGIC = 0x41425056
        private const val HEADER_BYTES = 12L
        private const val MAX_CACHED_SAMPLES = 48_000 * 30
    }
}
