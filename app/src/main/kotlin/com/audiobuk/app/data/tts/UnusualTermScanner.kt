package com.audiobuk.app.data.tts

data class DetectedUnusualTerm(
    val term: String,
    val occurrences: Int,
    val suggestedReplacement: String,
    val sampleSnippet: String,
)

object UnusualTermScanner {
    private val tokenRegex = Regex("""\b[A-Za-z][A-Za-z'\-]{2,28}\b""")
    private val apostropheNameRegex = Regex("""^[A-Z][a-z]+'[A-Za-z]{2,}$""")
    private val hyphenProperRegex = Regex("""^[A-Z][a-z]+-[A-Za-z]{2,}$""")
    private val unusualClusterRegex = Regex(
        """(?:kh|zh|dz|tz|qh|kw|sz|aa|ii|uu|ae|ei|oi|ou'|'d|'h|'k|'l|'t|ach$|eides$|onnen$|akis$|etch$)""",
        RegexOption.IGNORE_CASE,
    )
    private val possessiveSuffixRegex = Regex("""(?i)'s$""")
    private val englishContractionSuffixRegex = Regex("""(?i)'(?:t|re|ve|ll|d|m)$""")

    private val commonWords = setOf(
        "the", "and", "that", "this", "with", "from", "have", "were", "they", "their", "there", "where",
        "when", "what", "which", "while", "about", "after", "again", "against", "before", "being", "below",
        "between", "both", "could", "would", "should", "might", "must", "shall", "these", "those", "through",
        "under", "until", "very", "because", "however", "though", "although", "within", "without", "never",
        "always", "sometimes", "perhaps", "maybe", "still", "already", "almost", "enough", "other", "another",
        "chapter", "part", "book", "section", "prologue", "epilogue", "introduction", "preface", "appendix",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "january", "february", "march", "april", "june", "july", "august", "september", "october", "november", "december",
        "lord", "lady", "duke", "baron", "emperor", "king", "queen", "prince", "princess", "captain", "doctor",
        "father", "mother", "brother", "sister", "master", "mistress", "sir", "madam", "mister", "miss",
        "god", "heaven", "earth", "world", "water", "desert", "house", "great", "imperial", "guild",
        "then", "than", "here", "into", "onto", "over", "upon", "down", "back", "away", "only", "just",
        "even", "also", "well", "much", "many", "more", "most", "some", "such", "each", "every", "either",
        "neither", "none", "nothing", "something", "everything", "anyone", "someone", "everyone", "nobody",
        "himself", "herself", "itself", "themselves", "ourselves", "yourself", "yourselves",
        "first", "second", "third", "fourth", "fifth", "hundred", "thousand", "million",
        "said", "asked", "replied", "answered", "whispered", "shouted", "thought", "knew", "looked", "turned",
        "voice", "eyes", "hand", "hands", "head", "face", "mind", "heart", "body", "blood", "death", "life",
        "night", "morning", "evening", "today", "tomorrow", "yesterday", "years", "months", "weeks", "hours",
    )

    private data class TermStats(
        var canonicalForm: String,
        var totalCount: Int = 0,
        var midSentenceCapitalizedCount: Int = 0,
        var sampleSnippet: String = "",
    )

    fun scan(
        chapterTexts: List<String>,
        existingTerms: Set<String> = emptySet(),
        limit: Int = 30,
    ): List<DetectedUnusualTerm> {
        val ignoredLower = existingTerms.map { it.lowercase() }.toSet()
        val statsByLower = HashMap<String, TermStats>()

        for (chapterText in chapterTexts) {
            if (chapterText.isBlank()) continue
            val matches = tokenRegex.findAll(chapterText)
            for (match in matches) {
                val raw = match.value.trim('\'', '-')
                if (raw.length < 3) continue
                if (englishContractionSuffixRegex.containsMatchIn(raw)) continue

                val cleaned = possessiveSuffixRegex.replace(raw, "")
                if (cleaned.length < 3) continue
                if (cleaned.all { it.isUpperCase() } && cleaned.length <= 4) continue

                val lower = cleaned.lowercase()
                if (lower in commonWords || lower in ignoredLower) continue

                val isMidSentenceCap = cleaned.first().isUpperCase() && !isSentenceStart(chapterText, match.range.first)
                val existing = statsByLower[lower]
                if (existing == null) {
                    statsByLower[lower] = TermStats(
                        canonicalForm = cleaned,
                        totalCount = 1,
                        midSentenceCapitalizedCount = if (isMidSentenceCap) 1 else 0,
                        sampleSnippet = extractSnippet(chapterText, match.range.first, match.range.last),
                    )
                } else {
                    existing.totalCount++
                    if (isMidSentenceCap) existing.midSentenceCapitalizedCount++
                    if (cleaned.first().isUpperCase() && !existing.canonicalForm.first().isUpperCase()) {
                        existing.canonicalForm = cleaned
                    }
                }
            }
        }

        val scored = mutableListOf<Pair<Double, DetectedUnusualTerm>>()

        for ((_, stat) in statsByLower) {
            val term = stat.canonicalForm
            val hasApostropheName = apostropheNameRegex.matches(term)
            val hasHyphenProper = hyphenProperRegex.matches(term)
            val hasUnusualCluster = unusualClusterRegex.containsMatchIn(term)
            val isRepeatedProperNoun = stat.midSentenceCapitalizedCount >= 2 && stat.totalCount >= 3

            val score = computeScore(
                term = term,
                totalCount = stat.totalCount,
                midSentenceCapCount = stat.midSentenceCapitalizedCount,
                hasApostropheName = hasApostropheName,
                hasHyphenProper = hasHyphenProper,
                hasUnusualCluster = hasUnusualCluster,
                isRepeatedProperNoun = isRepeatedProperNoun,
            )

            if (score >= MIN_DETECTION_SCORE) {
                scored.add(
                    score to DetectedUnusualTerm(
                        term = term,
                        occurrences = stat.totalCount,
                        suggestedReplacement = suggestPhoneticHint(term),
                        sampleSnippet = stat.sampleSnippet,
                    )
                )
            }
        }

        return scored
            .sortedWith(
                compareByDescending<Pair<Double, DetectedUnusualTerm>> { it.first }
                    .thenByDescending { it.second.occurrences }
            )
            .take(limit)
            .map { it.second }
    }

    fun suggestPhoneticHint(term: String): String {
        var hint = term
        if (apostropheNameRegex.matches(hint)) {
            hint = hint.replace("'", " ")
        }
        hint = hint
            .replace(Regex("(?i)kwisatz"), "kwee-sahts")
            .replace(Regex("(?i)muad[ ']?dib"), "mwah-deeb")
            .replace(Regex("(?i)kh"), "k")
            .replace(Regex("(?i)zh"), "z")
            .replace(Regex("(?i)ae"), "ay")
        return hint
    }

    private fun computeScore(
        term: String,
        totalCount: Int,
        midSentenceCapCount: Int,
        hasApostropheName: Boolean,
        hasHyphenProper: Boolean,
        hasUnusualCluster: Boolean,
        isRepeatedProperNoun: Boolean,
    ): Double {
        if (!hasApostropheName && !hasHyphenProper && !hasUnusualCluster && !isRepeatedProperNoun) {
            return 0.0
        }
        if (totalCount < 2 && !hasApostropheName && !hasHyphenProper) {
            return 0.0
        }

        var score = 0.0
        if (hasApostropheName) score += 6.0
        if (hasHyphenProper) score += 4.5
        if (hasUnusualCluster) score += 3.5
        if (isRepeatedProperNoun) score += 2.5
        if (midSentenceCapCount >= 2 && hasUnusualCluster) score += 2.0
        if (term.any { it == '\'' || it == '-' }) score += 1.5

        val frequencyBoost = kotlin.math.ln((totalCount + 1).toDouble()) * 1.4
        return score + frequencyBoost
    }

    private fun isSentenceStart(text: String, tokenStart: Int): Boolean {
        var i = tokenStart - 1
        while (i >= 0) {
            val c = text[i]
            if (c.isWhitespace() || c == '"' || c == '\'' || c == '(' || c == '“' || c == '‘') {
                i--
                continue
            }
            return c == '.' || c == '!' || c == '?' || c == '\n'
        }
        return true
    }

    private fun extractSnippet(text: String, start: Int, end: Int): String {
        val from = (start - 28).coerceAtLeast(0)
        val to = (end + 36).coerceAtMost(text.length)
        val raw = text.substring(from, to).replace(Regex("""\s+"""), " ").trim()
        val prefix = if (from > 0) "..." else ""
        val suffix = if (to < text.length) "..." else ""
        return "$prefix$raw$suffix"
    }

    private const val MIN_DETECTION_SCORE = 5.0
}
