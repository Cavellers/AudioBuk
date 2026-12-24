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
}
