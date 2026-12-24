package com.audiobuk.app.data.tts

import com.audiobuk.app.data.parser.BookTextCleaner

data class ChunkPosition(
    val chunkIndex: Int,
    val offsetInChunkMs: Long,
)

class ChapterTimeline(
    chunks: List<NarrationChunk>,
    actualDurationsMs: Map<Int, Long> = emptyMap(),
) {
    private val estimatedDurationsMs: LongArray = LongArray(chunks.size) { idx ->
        val chunk = chunks[idx]
        val spokenEstimate = BookTextCleaner.estimateReadingDurationMs(chunk.text).coerceAtLeast(MIN_CHUNK_ESTIMATE_MS)
        spokenEstimate + chunk.pauseAfterMs
    }

    private val durationsMs: LongArray = LongArray(chunks.size) { idx ->
        actualDurationsMs[idx]?.takeIf { it > 0L } ?: estimatedDurationsMs[idx]
    }

    val chunkCount: Int
        get() = durationsMs.size

    fun updateChunkDuration(chunkIndex: Int, durationMs: Long) {
        if (chunkIndex in durationsMs.indices && durationMs > 0L) {
            durationsMs[chunkIndex] = durationMs
        }
    }

    fun chunkDurationMs(chunkIndex: Int): Long =
        if (chunkIndex in durationsMs.indices) durationsMs[chunkIndex] else 0L

    fun totalDurationMs(): Long {
        var total = 0L
        for (duration in durationsMs) {
            total += duration
        }
        return total
    }

    fun chunkStartOffsetMs(chunkIndex: Int): Long {
        val clamped = chunkIndex.coerceIn(0, durationsMs.size)
        var offset = 0L
        for (i in 0 until clamped) {
            offset += durationsMs[i]
        }
        return offset
    }

    fun toChapterPositionMs(chunkIndex: Int, offsetInChunkMs: Long): Long {
        if (durationsMs.isEmpty()) return 0L
        val clampedIdx = chunkIndex.coerceIn(0, durationsMs.lastIndex)
        val clampedOffset = offsetInChunkMs.coerceIn(0L, durationsMs[clampedIdx])
        return chunkStartOffsetMs(clampedIdx) + clampedOffset
    }

    fun resolvePosition(chapterPositionMs: Long): ChunkPosition {
        if (durationsMs.isEmpty()) return ChunkPosition(0, 0L)
        val total = totalDurationMs()
        val target = chapterPositionMs.coerceIn(0L, total)
        var elapsed = 0L
        for (i in durationsMs.indices) {
            val end = elapsed + durationsMs[i]
            if (target < end || i == durationsMs.lastIndex) {
                return ChunkPosition(
                    chunkIndex = i,
                    offsetInChunkMs = (target - elapsed).coerceIn(0L, durationsMs[i]),
                )
            }
            elapsed = end
        }
        return ChunkPosition(durationsMs.lastIndex, 0L)
    }

    companion object {
        private const val MIN_CHUNK_ESTIMATE_MS = 600L
    }
}
