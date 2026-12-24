package com.audiobuk.app.data.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterTimelineTest {
    @Test
    fun mapsPositionsAcrossChunksUsingActualDurations() {
        val chunks = listOf(
            NarrationChunk("First sentence.", 160L),
            NarrationChunk("Second sentence.", 160L),
            NarrationChunk("Third sentence.", 380L),
        )
        val timeline = ChapterTimeline(
            chunks = chunks,
            actualDurationsMs = mapOf(
                0 to 4_000L,
                1 to 6_000L,
                2 to 5_000L,
            ),
        )

        assertEquals(15_000L, timeline.totalDurationMs())
        assertEquals(0L, timeline.chunkStartOffsetMs(0))
        assertEquals(4_000L, timeline.chunkStartOffsetMs(1))
        assertEquals(10_000L, timeline.chunkStartOffsetMs(2))

        assertEquals(ChunkPosition(0, 2_500L), timeline.resolvePosition(2_500L))
        assertEquals(ChunkPosition(1, 1_500L), timeline.resolvePosition(5_500L))
        assertEquals(ChunkPosition(2, 2_000L), timeline.resolvePosition(12_000L))
        assertEquals(12_000L, timeline.toChapterPositionMs(2, 2_000L))
    }

    @Test
    fun updatesDurationWhenChunkFinishesSynthesis() {
        val chunks = listOf(
            NarrationChunk("Short line.", 160L),
            NarrationChunk("Another line.", 160L),
        )
        val timeline = ChapterTimeline(chunks)
        timeline.updateChunkDuration(0, 3_200L)
        timeline.updateChunkDuration(1, 4_800L)

        assertEquals(8_000L, timeline.totalDurationMs())
        assertEquals(ChunkPosition(1, 800L), timeline.resolvePosition(4_000L))
    }
}
