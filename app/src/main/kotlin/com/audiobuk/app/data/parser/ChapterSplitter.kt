package com.audiobuk.app.data.parser

data class OutlineEntry(
    val title: String,
    val startPageIndex: Int,
)

object ChapterSplitter {
    private const val DEFAULT_PAGES_PER_SECTION = 15
    private const val MIN_CHAPTER_CHARACTERS = 40

    private val headingRegex = Regex(
        pattern = """^(?:(?:chapter|part|book|section)\s+(?:\d+|[ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty)(?:\s*[:.\-–—]\s*.*)?|prologue|epilogue|introduction|preface|foreword|afterword)$""",
        option = RegexOption.IGNORE_CASE,
    )

    fun splitPages(
        pages: List<String>,
        outlineEntries: List<OutlineEntry> = emptyList(),
        fallbackTitle: String = "Book",
    ): List<ParsedChapter> {
        if (pages.isEmpty()) return emptyList()

        val validOutline = outlineEntries
            .filter { it.title.isNotBlank() && it.startPageIndex in pages.indices }
            .sortedBy { it.startPageIndex }
            .distinctBy { it.startPageIndex }

        if (validOutline.size >= 2) {
            val fromOutline = splitByOutline(pages, validOutline)
            if (fromOutline.isNotEmpty()) return fromOutline
        }

        val fromHeadings = splitByDetectedHeadings(pages)
        if (fromHeadings.size >= 2) {
            return fromHeadings
        }

        return splitIntoPageSections(pages, fallbackTitle)
    }

    private fun splitByOutline(
        pages: List<String>,
        outline: List<OutlineEntry>,
    ): List<ParsedChapter> {
        val chapters = mutableListOf<ParsedChapter>()

        val firstStart = outline.first().startPageIndex
        if (firstStart > 0) {
            val frontText = BookTextCleaner.cleanForNarration(
                BookTextCleaner.joinPagesPreservingSentences(pages.subList(0, firstStart))
            )
            if (frontText.length >= MIN_CHAPTER_CHARACTERS) {
                chapters.add(ParsedChapter(title = "Opening", textContent = frontText))
            }
        }

        for (i in outline.indices) {
            val entry = outline[i]
            val endExclusive = if (i + 1 < outline.size) outline[i + 1].startPageIndex else pages.size
            if (endExclusive <= entry.startPageIndex) continue

            val raw = BookTextCleaner.joinPagesPreservingSentences(pages.subList(entry.startPageIndex, endExclusive))
            val cleaned = BookTextCleaner.cleanForNarration(raw)
            if (cleaned.length >= MIN_CHAPTER_CHARACTERS) {
                chapters.add(
                    ParsedChapter(
                        title = entry.title.trim(),
                        textContent = cleaned,
                    )
                )
            }
        }
        return chapters
    }

    private fun splitByDetectedHeadings(pages: List<String>): List<ParsedChapter> {
        val fullLines = BookTextCleaner.joinPagesPreservingSentences(pages).lines()

        val sections = mutableListOf<Pair<String, StringBuilder>>()
        var currentTitle: String? = null
        val currentBody = StringBuilder()

        fun flushSection() {
            val cleaned = BookTextCleaner.cleanForNarration(currentBody.toString())
            if (cleaned.length >= MIN_CHAPTER_CHARACTERS) {
                val title = currentTitle ?: if (sections.isEmpty()) "Opening" else "Section ${sections.size + 1}"
                sections.add(title to StringBuilder(cleaned))
            }
            currentBody.clear()
        }

        for (rawLine in fullLines) {
            val trimmed = rawLine.trim()
            if (trimmed.length in 3..80 && headingRegex.matches(trimmed)) {
                if (currentBody.isNotBlank()) {
                    flushSection()
                }
                currentTitle = trimmed
            } else {
                currentBody.append(rawLine).append('\n')
            }
        }
        if (currentBody.isNotBlank()) {
            flushSection()
        }

        return sections.map { (title, body) ->
            ParsedChapter(title = title, textContent = body.toString())
        }
    }

    private fun splitIntoPageSections(
        pages: List<String>,
        fallbackTitle: String,
    ): List<ParsedChapter> {
        if (pages.size <= DEFAULT_PAGES_PER_SECTION) {
            val cleaned = BookTextCleaner.cleanForNarration(BookTextCleaner.joinPagesPreservingSentences(pages))
            return if (cleaned.isNotBlank()) {
                listOf(ParsedChapter(title = fallbackTitle, textContent = cleaned))
            } else {
                emptyList()
            }
        }

        val chapters = mutableListOf<ParsedChapter>()
        var sectionIndex = 1
        var start = 0
        while (start < pages.size) {
            val end = minOf(start + DEFAULT_PAGES_PER_SECTION, pages.size)
            val cleaned = BookTextCleaner.cleanForNarration(
                BookTextCleaner.joinPagesPreservingSentences(pages.subList(start, end))
            )
            if (cleaned.isNotBlank()) {
                chapters.add(
                    ParsedChapter(
                        title = "Section $sectionIndex (Pages ${start + 1}–$end)",
                        textContent = cleaned,
                    )
                )
                sectionIndex++
            }
            start = end
        }
        return chapters
    }
}
