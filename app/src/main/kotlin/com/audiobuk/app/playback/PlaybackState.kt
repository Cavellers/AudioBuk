package com.audiobuk.app.playback

import com.audiobuk.app.data.tts.NarrationChunk
import kotlin.math.roundToInt

data class PlaybackState(
    val bookId: Long? = null,
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val coverPath: String? = null,
    val chapterId: Long? = null,
    val chapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val chapterTitle: String = "",
    val activeVoiceId: String? = null,
    val activeVoiceName: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isSynthesizingChunk: Boolean = false,
    val isAudioReady: Boolean = false,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val cachedChunkCount: Int = 0,
    val displayChunks: List<NarrationChunk> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val errorMessage: String? = null,
) {
    val hasActiveBook: Boolean
        get() = bookId != null && (isAudioReady || isSynthesizingChunk)

    val hasPreviousChapter: Boolean
        get() = chapterIndex > 0

    val hasNextChapter: Boolean
        get() = totalChapters > 0 && chapterIndex + 1 < totalChapters
}

object PlaybackSpeedConfig {
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 3.0f
    const val STEP = 0.05f

    val presets: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

    fun normalize(speed: Float): Float {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val roundedSteps = (clamped / STEP).roundToInt()
        return (roundedSteps * STEP).coerceIn(MIN_SPEED, MAX_SPEED)
    }
}
