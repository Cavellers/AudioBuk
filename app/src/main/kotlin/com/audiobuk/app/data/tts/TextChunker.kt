package com.audiobuk.app.data.tts

data class NarrationChunk(
    val text: String,
    val pauseAfterMs: Long,
)

object TextChunker {
    private const val DEFAULT_MAX_CHARS = 420
    private const val SENTENCE_PAUSE_MS = 160L
    private const val PARAGRAPH_PAUSE_MS = 380L
    private const val TITLE_PAUSE_MS = 550L

    private val sentenceSplitRegex = Regex("""(?<=[.!?]["”’)\]]?)\s+""")

    fun chunkChapter(
        chapterTitle: String,
        textContent: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): List<NarrationChunk> {
        val result = mutableListOf<NarrationChunk>()
        val cleanTitle = chapterTitle.trim()
        val cleanBody = textContent.trim()

        if (cleanTitle.isNotEmpty() && !cleanBody.startsWith(cleanTitle, ignoreCase = true)) {
            result.add(NarrationChunk(text = cleanTitle, pauseAfterMs = TITLE_PAUSE_MS))
        }

        val paragraphs = cleanBody
            .replace("\r\n", "\n")
            .split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        for (paragraph in paragraphs) {
            val paragraphChunks = splitParagraph(paragraph, maxChars)
            paragraphChunks.forEachIndexed { index, chunkText ->
                val pause = if (index == paragraphChunks.lastIndex) {
                    PARAGRAPH_PAUSE_MS
                } else {
                    SENTENCE_PAUSE_MS
                }
                result.add(NarrationChunk(text = chunkText, pauseAfterMs = pause))
            }
        }

        return result
    }

    private fun splitParagraph(paragraph: String, maxChars: Int): List<String> {
        val normalized = paragraph.replace(Regex("""\s+"""), " ").trim()
        if (normalized.length <= maxChars) return listOf(normalized)

        val sentences = sentenceSplitRegex.split(normalized)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (sentence.length > maxChars) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString())
                    current.clear()
                }
                chunks.addAll(splitOversizedSentence(sentence, maxChars))
            } else if (current.isEmpty()) {
                current.append(sentence)
            } else if (current.length + 1 + sentence.length <= maxChars) {
                current.append(' ').append(sentence)
            } else {
                chunks.add(current.toString())
                current.clear()
                current.append(sentence)
            }
        }

        if (current.isNotEmpty()) {
            chunks.add(current.toString())
        }

        return chunks
    }

    private fun splitOversizedSentence(sentence: String, maxChars: Int): List<String> {
        val parts = mutableListOf<String>()
        val words = sentence.split(' ').filter { it.isNotEmpty() }
        val current = StringBuilder()

        for (word in words) {
            if (word.length > maxChars) {
                if (current.isNotEmpty()) {
                    parts.add(current.toString())
                    current.clear()
                }
                var offset = 0
                while (offset < word.length) {
                    val end = minOf(offset + maxChars, word.length)
                    parts.add(word.substring(offset, end))
                    offset = end
                }
            } else if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxChars) {
                current.append(' ').append(word)
            } else {
                parts.add(current.toString())
                current.clear()
                current.append(word)
            }
        }

        if (current.isNotEmpty()) {
            parts.add(current.toString())
        }
        return parts
    }
}
