package com.audiobuk.app.data.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PronunciationPreviewPlayer(
    private val chapterSynthesizer: ChapterSynthesizer,
) {
    private var activeTrack: AudioTrack? = null

    suspend fun speakPreview(
        text: String,
        voiceId: String? = null,
    ) = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext

        val preview = chapterSynthesizer.synthesizePreview(text = clean, voiceId = voiceId)
        if (preview.samples.isEmpty()) return@withContext

        stop()

        val bufferBytes = preview.samples.size * Float.SIZE_BYTES
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(preview.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(preview.samples, 0, preview.samples.size, AudioTrack.WRITE_BLOCKING)
        activeTrack = track
        track.play()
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
}
