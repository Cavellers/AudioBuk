package com.audiobuk.app.data.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {
    @Test
    fun prependsChapterTitleAndPreservesParagraphBreaks() {
        val chunks = TextChunker.chunkChapter(
            chapterTitle = "Chapter 1",
            textContent = "First paragraph sentence one. Sentence two.\n\nSecond paragraph begins here.",
            maxChars = 100,
        )

        assertEquals(3, chunks.size)
        assertEquals("Chapter 1", chunks[0].text)
        assertTrue(chunks[0].pauseAfterMs > chunks[1].pauseAfterMs)
        assertEquals("First paragraph sentence one. Sentence two.", chunks[1].text)
        assertEquals("Second paragraph begins here.", chunks[2].text)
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

        assertEquals(2, chunks.size)
        assertEquals("Prologue", chunks[0].text)
        assertEquals("Rain drummed softly on the slate roof.", chunks[1].text)
    }
}
