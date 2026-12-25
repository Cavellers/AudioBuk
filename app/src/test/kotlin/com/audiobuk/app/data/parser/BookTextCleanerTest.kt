package com.audiobuk.app.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTextCleanerTest {
    @Test
    fun rejoinsHyphenatedWordsAndWrappedLines() {
        val raw = """
            Listening to an audio-
            book during a walk
            is relaxing.

            A second para-
            graph starts here.
        """.trimIndent()

        val cleaned = BookTextCleaner.cleanForNarration(raw)
        assertEquals(
            "Listening to an audiobook during a walk is relaxing.\n\nA second paragraph starts here.",
            cleaned,
        )
    }

    @Test
    fun removesStandalonePageNumbersAndNormalizesLigatures() {
        val raw = "12\nThe \uFB01rst \uFB02ight was smooth.\nPage 13 of 200\n- 14 -"
        val cleaned = BookTextCleaner.cleanForNarration(raw)
        assertEquals("The first flight was smooth.", cleaned)
    }

    @Test
    fun stripsRepeatedRunningHeadersAndFootersAcrossPages() {
        val pages = (1..6).map { pageNum ->
            "THE GREAT NOVEL\nBody paragraph on page $pageNum with unique sentences.\nPage $pageNum"
        }

        val stripped = BookTextCleaner.stripRepeatedHeadersAndFooters(pages)
        assertEquals(6, stripped.size)
        stripped.forEachIndexed { index, pageText ->
            assertFalse(pageText.contains("THE GREAT NOVEL"))
            assertFalse(pageText.contains("Page ${index + 1}"))
            assertTrue(pageText.contains("Body paragraph on page ${index + 1}"))
        }
    }

    @Test
    fun joinsMidSentencePageBreaksWithoutForcingParagraphs() {
        val pages = listOf(
            "Clara looked out across the quiet",
            "harbor as the wind rose.",
            "The second paragraph begins after a full stop.",
        )

        val joined = BookTextCleaner.joinPagesPreservingSentences(pages)
        assertEquals(
            "Clara looked out across the quiet harbor as the wind rose.\n\nThe second paragraph begins after a full stop.",
            joined,
        )
    }

    @Test
    fun convertsSceneDividersAndSmoothsEmDashes() {
        val raw = "He paused—listening closely.\n\n* * *\n\nLater that night.\n\n= = = = = =\n\nDawn broke."
        val cleaned = BookTextCleaner.cleanForNarration(raw)
        assertEquals(
            "He paused — listening closely.\n\n${BookTextCleaner.SCENE_BREAK_MARKER}\n\nLater that night.\n\n${BookTextCleaner.SCENE_BREAK_MARKER}\n\nDawn broke.",
            cleaned,
        )
    }
}
