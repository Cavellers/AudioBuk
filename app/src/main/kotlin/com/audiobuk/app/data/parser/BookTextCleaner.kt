package com.audiobuk.app.data.parser

object BookTextCleaner {
    const val SCENE_BREAK_MARKER = "[SCENE_BREAK]"

    private val pageNumberLineRegex = Regex(
        pattern = """^\s*(?:[-–—•|]?\s*\d{1,5}\s*[-–—•|]?|page\s+\d{1,5}(?:\s+of\s+\d{1,5})?)\s*$""",
        option = RegexOption.IGNORE_CASE,
    )
    private val sceneDividerLineRegex = Regex("""^\s*(?:[*•~#—–_=-]\s*){3,}$""")
    private val hyphenBreakRegex = Regex("""(\p{L}+)-\s*\n\s*(\p{L}+)""")
    private val multipleBlankLinesRegex = Regex("""\n{3,}""")
    private val inlineWhitespaceRegex = Regex("""[ \t\u00A0]+""")
    private val digitsRegex = Regex("""\d+""")
    private val gluedEmDashRegex = Regex("""(\S)[—–](\S)""")
    private val doubleHyphenRegex = Regex("""(\S)\s*--\s*(\S)""")
    private val terminalSentenceRegex = Regex("""[.!?:…]["”’)\]]*$""")

    fun stripRepeatedHeadersAndFooters(pages: List<String>): List<String> {
        if (pages.size < 4) {
            return pages.map(::removeStandalonePageNumbers)
        }

        val pageLines = pages.map { page ->
            page.replace("\r\n", "\n").replace("\r", "\n").lines()
        }

        val topCounts = mutableMapOf<String, Int>()
        val bottomCounts = mutableMapOf<String, Int>()

        for (lines in pageLines) {
            val firstNonBlank = lines.firstOrNull { it.isNotBlank() }?.let(::normalizeEdgeLine)
            val lastNonBlank = lines.lastOrNull { it.isNotBlank() }?.let(::normalizeEdgeLine)
            if (!firstNonBlank.isNullOrEmpty() && firstNonBlank.length <= 90) {
                topCounts[firstNonBlank] = (topCounts[firstNonBlank] ?: 0) + 1
            }
            if (!lastNonBlank.isNullOrEmpty() && lastNonBlank.length <= 90) {
                bottomCounts[lastNonBlank] = (bottomCounts[lastNonBlank] ?: 0) + 1
            }
        }

        val threshold = maxOf(3, (pages.size * 0.35).toInt())
        val repeatedTop = topCounts.filterValues { it >= threshold }.keys
        val repeatedBottom = bottomCounts.filterValues { it >= threshold }.keys

        return pageLines.map { lines ->
            val mutable = lines.toMutableList()
            val firstIdx = mutable.indexOfFirst { it.isNotBlank() }
            if (firstIdx >= 0 && normalizeEdgeLine(mutable[firstIdx]) in repeatedTop) {
                mutable.removeAt(firstIdx)
            }
            val lastIdx = mutable.indexOfLast { it.isNotBlank() }
            if (lastIdx >= 0 && normalizeEdgeLine(mutable[lastIdx]) in repeatedBottom) {
                mutable.removeAt(lastIdx)
            }
            removeStandalonePageNumbers(mutable.joinToString("\n"))
        }
    }

    fun joinPagesPreservingSentences(pages: List<String>): String {
        val nonBlankPages = pages.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlankPages.isEmpty()) return ""

        val combined = StringBuilder(nonBlankPages.first())
        for (i in 1 until nonBlankPages.size) {
            val nextPage = nonBlankPages[i]
            val prevText = combined.toString().trimEnd()
            val lastChar = prevText.lastOrNull()
            val firstNextChar = nextPage.firstOrNull()

            when {
                lastChar == '-' && firstNextChar != null && firstNextChar.isLowerCase() -> {
                    combined.setLength(prevText.length - 1)
                    combined.append(nextPage)
                }

                !terminalSentenceRegex.containsMatchIn(prevText) -> {
                    combined.setLength(prevText.length)
                    combined.append(' ').append(nextPage)
                }

                else -> {
                    combined.setLength(prevText.length)
                    combined.append("\n\n").append(nextPage)
                }
            }
        }
        return combined.toString()
    }

    fun cleanForNarration(rawText: String): String {
        if (rawText.isBlank()) return ""

        var text = rawText
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\u00AD", "")
            .replace("\uFB01", "fi")
            .replace("\uFB02", "fl")
            .replace("\uFB00", "ff")
            .replace("\uFB03", "ffi")
            .replace("\uFB04", "ffl")
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace("\u2026", "...")

        text = removeStandalonePageNumbers(text)
        text = hyphenBreakRegex.replace(text, "$1$2")

        val paragraphs = mutableListOf<String>()
        val currentParagraph = StringBuilder()

        fun flushParagraph() {
            if (currentParagraph.isNotEmpty()) {
                paragraphs.add(normalizeNarrationPunctuation(currentParagraph.toString()))
                currentParagraph.clear()
            }
        }

        for (rawLine in text.lines()) {
            val line = inlineWhitespaceRegex.replace(rawLine, " ").trim()
            when {
                line.isEmpty() -> flushParagraph()
                sceneDividerLineRegex.matches(line) -> {
                    flushParagraph()
                    if (paragraphs.isNotEmpty() && paragraphs.last() != SCENE_BREAK_MARKER) {
                        paragraphs.add(SCENE_BREAK_MARKER)
                    }
                }
                else -> {
                    if (currentParagraph.isNotEmpty()) {
                        currentParagraph.append(' ')
                    }
                    currentParagraph.append(line)
                }
            }
        }
        flushParagraph()

        while (paragraphs.isNotEmpty() && paragraphs.last() == SCENE_BREAK_MARKER) {
            paragraphs.removeAt(paragraphs.lastIndex)
        }

        return multipleBlankLinesRegex
            .replace(paragraphs.joinToString("\n\n"), "\n\n")
            .trim()
    }

    fun estimateReadingDurationMs(text: String, wordsPerMinute: Int = 155): Long {
        if (text.isBlank()) return 0L
        val wordCount = text.trim().split(Regex("""\s+""")).count { it.isNotBlank() }
        return ((wordCount.toDouble() / wordsPerMinute.toDouble()) * 60_000.0).toLong()
    }

    private fun normalizeNarrationPunctuation(paragraph: String): String {
        var result = doubleHyphenRegex.replace(paragraph, "$1, $2")
        result = gluedEmDashRegex.replace(result, "$1 — $2")
        return inlineWhitespaceRegex.replace(result, " ").trim()
    }

    private fun removeStandalonePageNumbers(text: String): String =
        text.lines()
            .filterNot { pageNumberLineRegex.matches(it) }
            .joinToString("\n")

    private fun normalizeEdgeLine(line: String): String =
        inlineWhitespaceRegex.replace(line, " ")
            .trim()
            .lowercase()
            .replace(digitsRegex, "#")
}
