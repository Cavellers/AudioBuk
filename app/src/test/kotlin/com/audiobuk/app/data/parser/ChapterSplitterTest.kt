package com.audiobuk.app.data.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterSplitterTest {
    @Test
    fun splitsPagesUsingOutlineEntries() {
        val pages = listOf(
            "Preface content that is long enough to be kept as an opening chapter before chapter one starts.",
            "Chapter one opens with a storm rolling across the harbour at dusk while ships return.",
            "Chapter one continues as the lighthouse keeper climbs the narrow stairs to check the lamp.",
            "Chapter two begins the following morning under clear skies and calm waters along the pier.",
        )
        val outline = listOf(
            OutlineEntry("Chapter 1: The Storm", 1),
            OutlineEntry("Chapter 2: Clear Skies", 3),
        )

        val chapters = ChapterSplitter.splitPages(pages, outlineEntries = outline)
        assertEquals(3, chapters.size)
        assertEquals("Opening", chapters[0].title)
        assertEquals("Chapter 1: The Storm", chapters[1].title)
        assertEquals("Chapter 2: Clear Skies", chapters[2].title)
    }

    @Test
    fun splitsPagesUsingDetectedHeadingsWhenNoOutlineExists() {
        val pages = listOf(
            "Chapter 1\nIt was a bright cold day in April, and the clocks were striking thirteen across the city.",
            "Chapter 2\nWinston made for the stairs because the lift was seldom working even at the best of times.",
        )

        val chapters = ChapterSplitter.splitPages(pages)
        assertEquals(2, chapters.size)
        assertEquals("Chapter 1", chapters[0].title)
        assertEquals("Chapter 2", chapters[1].title)
    }

    @Test
    fun fallsBackToPageChunksWhenBookHasNoHeadings() {
        val pages = (1..20).map { i ->
            "Unstructured page $i containing enough narration text to form a readable paragraph."
        }

        val chapters = ChapterSplitter.splitPages(pages, fallbackTitle = "Notes")
        assertEquals(2, chapters.size)
        assertEquals("Section 1 (Pages 1–15)", chapters[0].title)
        assertEquals("Section 2 (Pages 16–20)", chapters[1].title)
    }
}
