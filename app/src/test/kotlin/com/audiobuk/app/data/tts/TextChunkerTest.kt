package com.audiobuk.app.data.tts

import com.audiobuk.app.data.parser.BookTextCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {
    @Test
    fun prependsChapterTitleAndGroupsShortDialogueSmoothly() {
        val chunks = TextChunker.chunkChapter(
            chapterTitle = "Chapter 1",
            textContent = "\"Come here,\" she said.\n\n\"Why?\" he asked.",
            maxChars = 200,
        )

        assertEquals(2, chunks.size)
        assertEquals("Chapter 1", chunks[0].text)
        assertTrue(chunks[0].isTitle)
        assertTrue(chunks[0].pauseAfterMs > chunks[1].pauseAfterMs)
        assertEquals("\"Come here,\" she said. \"Why?\" he asked.", chunks[1].text)
    }

    @Test
    fun attachesSceneBreakPauseWithoutEmittingMarkerText() {
        val chunks = TextChunker.chunkChapter(
            chapterTitle = "",
            textContent = "The desert fell silent.\n\n${BookTextCleaner.SCENE_BREAK_MARKER}\n\nDawn broke over the ridge.",
        )

        assertEquals(2, chunks.size)
        assertEquals("The desert fell silent.", chunks[0].text)
        assertTrue(chunks[0].pauseAfterMs >= 800L)
        assertTrue(chunks[0].hasSceneBreakAfter)
        assertEquals("Dawn broke over the ridge.", chunks[1].text)
        assertTrue(!chunks[1].hasSceneBreakAfter)
    }

    @Test
    fun splitsLongParagraphsWithinMaxLength() {
        val longText = List(12) { idx -> "Sentence number $idx explores a distant coastal village." }
            .joinToString(" ")

        val chunks = TextChunker.chunkChapter(
            chapterTitle = "",
            textContent = longText,
            maxChars = 140,
        )

        assertTrue(chunks.size >= 4)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded max length: ${chunk.text.length}", chunk.text.length <= 140)
        }
    }

    @Test
    fun skipsDuplicateTitleWhenBodyStartsWithTitle() {
        val chunks = TextChunker.chunkChapter(
            chapterTitle = "Prologue",
            textContent = "Prologue\n\nRain drummed softly on the slate roof.",
        )

        assertEquals(1, chunks.size)
        assertEquals("Prologue Rain drummed softly on the slate roof.", chunks[0].text)
    }

    @Test
    fun adaptiveChunkingStartsCompactAndUsesExpressiveFollowUpChunks() {
        val longText = List(12) { idx -> "Sentence number $idx describes the distant mountains under twilight." }
            .joinToString(" ")

        val chunks = TextChunker.chunkChapter(
            chapterTitle = "",
            textContent = longText,
        )

        assertTrue(chunks.size >= 3)
        assertTrue(
            "Opening chunk exceeded fast-start limit: ${chunks.first().text.length}",
            chunks.first().text.length <= TextChunker.FIRST_CHUNK_MAX_CHARS,
        )
        assertTrue(
            "Expected follow-up chunks to group multiple sentences beyond fast-start limit",
            chunks.drop(1).any { it.text.length > TextChunker.FIRST_CHUNK_MAX_CHARS },
        )
        chunks.forEach { chunk ->
            assertTrue(
                "Default chunk exceeded max length: ${chunk.text.length}",
                chunk.text.length <= TextChunker.DEFAULT_MAX_CHARS,
            )
        }
    }
}
