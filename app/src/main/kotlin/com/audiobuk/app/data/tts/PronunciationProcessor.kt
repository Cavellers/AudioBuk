package com.audiobuk.app.data.tts

import com.audiobuk.app.data.local.entity.PronunciationRuleEntity

object PronunciationProcessor {
    private val romanChapterRegex = Regex(
        pattern = """\b(chapter|part|book|act|scene)\s+([IVXLCDM]{1,6})\b""",
        option = RegexOption.IGNORE_CASE,
    )
    private val internalApostropheNameRegex = Regex("""\b([A-Z][a-z]{1,12})'([A-Z][a-z]{1,12})\b""")

    fun apply(
        text: String,
        rules: List<PronunciationRuleEntity>,
    ): String {
        if (text.isBlank()) return text
        var result = normalizeRomanHeadings(text)

        val activeRules = rules
            .filter { it.enabled && it.term.isNotBlank() && it.replacement.isNotBlank() }
            .sortedByDescending { it.term.length }

        for (rule in activeRules) {
            val escaped = Regex.escape(rule.term.trim())
            val pattern = Regex(
                pattern = """(?<![A-Za-z0-9])$escaped(?:'s)?(?![A-Za-z0-9])""",
                option = RegexOption.IGNORE_CASE,
            )
            result = pattern.replace(result) { match ->
                val hasPossessive = match.value.endsWith("'s", ignoreCase = true) &&
                    !rule.term.endsWith("'s", ignoreCase = true)
                if (hasPossessive) "${rule.replacement.trim()}'s" else rule.replacement.trim()
            }
        }

        result = internalApostropheNameRegex.replace(result, "$1 $2")
        return result
    }

    fun applyToChunks(
        chunks: List<NarrationChunk>,
        rules: List<PronunciationRuleEntity>,
    ): List<NarrationChunk> = chunks.map { chunk ->
        chunk.copy(text = apply(chunk.text, rules))
    }

    private fun normalizeRomanHeadings(text: String): String =
        romanChapterRegex.replace(text) { match ->
            val label = match.groupValues[1]
            val numeral = match.groupValues[2].uppercase()
            val arabic = romanToInt(numeral)
            if (arabic != null) "$label $arabic" else match.value
        }

    private fun romanToInt(roman: String): Int? {
        if (roman.isEmpty()) return null
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        var total = 0
        var prev = 0
        for (ch in roman.reversed()) {
            val value = values[ch] ?: return null
            if (value < prev) {
                total -= value
            } else {
                total += value
                prev = value
            }
        }
        return total.takeIf { it in 1..200 }
    }
}
