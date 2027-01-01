package com.audiobuk.app.data.tts

import com.audiobuk.app.data.parser.BookTextCleaner

data class NarrationChunk(
    val text: String,
    val pauseAfterMs: Long,
    val isTitle: Boolean = false,
    val hasSceneBreakAfter: Boolean = false,
)

object TextChunker {
    const val DEFAULT_MAX_CHARS = 420
    const val FIRST_CHUNK_MAX_CHARS = 180
    private const val CONTINUATION_PAUSE_MS = 90L
    private const val PARAGRAPH_PAUSE_MS = 300L
    private const val TITLE_PAUSE_MS = 550L
    private const val SCENE_BREAK_PAUSE_MS = 850L
    private const val SHORT_PARAGRAPH_MERGE_THRESHOLD = 160

    private val sentenceSplitRegex = Regex("""(?<=[.!?]["”’)\]]?)\s+""")
    private val speakableContentRegex = Regex("""[\p{L}\p{N}]""")

    fun chunkChapter(
        chapterTitle: String,
        textContent: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
        firstChunkMaxChars: Int = FIRST_CHUNK_MAX_CHARS,
    ): List<NarrationChunk> {
        val result = mutableListOf<NarrationChunk>()
        val cleanTitle = chapterTitle.trim()
        val cleanBody = textContent.trim()
        val effectiveFirstMax = firstChunkMaxChars.coerceIn(60, maxChars)

        if (cleanTitle.isNotEmpty() &&
            speakableContentRegex.containsMatchIn(cleanTitle) &&
            !cleanBody.startsWith(cleanTitle, ignoreCase = true)
        ) {
            result.add(
                NarrationChunk(
                    text = cleanTitle,
                    pauseAfterMs = TITLE_PAUSE_MS,
                    isTitle = true,
                )
            )
        }

        val rawBlocks = cleanBody
            .replace("\r\n", "\n")
            .split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val groupedBlocks = mergeShortConsecutiveParagraphs(rawBlocks, maxChars)
        var hasEmittedBodyChunk = false

        for (block in groupedBlocks) {
            if (block == BookTextCleaner.SCENE_BREAK_MARKER) {
                if (result.isNotEmpty()) {
                    val prev = result.removeAt(result.lastIndex)
                    result.add(
                        prev.copy(
                            pauseAfterMs = maxOf(prev.pauseAfterMs, SCENE_BREAK_PAUSE_MS),
                            hasSceneBreakAfter = true,
                        )
                    )
                }
                continue
            }

            if (!speakableContentRegex.containsMatchIn(block)) continue

            val parts = splitParagraph(
                paragraph = block,
                maxChars = maxChars,
                firstPartMaxChars = if (!hasEmittedBodyChunk) effectiveFirstMax else maxChars,
            ).filter { speakableContentRegex.containsMatchIn(it) }

            parts.forEachIndexed { index, chunkText ->
                val pause = if (index == parts.lastIndex) {
                    PARAGRAPH_PAUSE_MS
                } else {
                    CONTINUATION_PAUSE_MS
                }
                result.add(NarrationChunk(text = chunkText, pauseAfterMs = pause))
                hasEmittedBodyChunk = true
            }
        }

        return result
    }

    private fun mergeShortConsecutiveParagraphs(blocks: List<String>, maxChars: Int): List<String> {
        val merged = mutableListOf<String>()
        val buffer = StringBuilder()

        fun flush() {
            if (buffer.isNotEmpty()) {
                merged.add(buffer.toString())
                buffer.clear()
            }
        }

        for (block in blocks) {
            if (block == BookTextCleaner.SCENE_BREAK_MARKER) {
                flush()
                merged.add(block)
                continue
            }

            val normalized = block.replace(Regex("""\s+"""), " ").trim()
            if (normalized.isEmpty()) continue

            if (buffer.isEmpty()) {
                if (normalized.length <= SHORT_PARAGRAPH_MERGE_THRESHOLD) {
                    buffer.append(normalized)
                } else {
                    merged.add(normalized)
                }
            } else if (normalized.length <= SHORT_PARAGRAPH_MERGE_THRESHOLD &&
                buffer.length + 1 + normalized.length <= maxChars
            ) {
                buffer.append(' ').append(normalized)
            } else {
                flush()
                if (normalized.length <= SHORT_PARAGRAPH_MERGE_THRESHOLD) {
                    buffer.append(normalized)
                } else {
                    merged.add(normalized)
                }
            }
        }

        flush()
        return merged
    }

    private fun splitParagraph(
        paragraph: String,
        maxChars: Int,
        firstPartMaxChars: Int = maxChars,
    ): List<String> {
        val normalized = paragraph.replace(Regex("""\s+"""), " ").trim()
        if (normalized.length <= firstPartMaxChars) return listOf(normalized)

        val sentences = sentenceSplitRegex.split(normalized)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        fun activeLimit(): Int = if (chunks.isEmpty()) firstPartMaxChars else maxChars

        for (sentence in sentences) {
            val limit = activeLimit()
            if (sentence.length > limit) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString())
                    current.clear()
                }
                val splitLimit = activeLimit()
                if (sentence.length > splitLimit) {
                    chunks.addAll(splitOversizedSentence(sentence, splitLimit))
                } else {
                    current.append(sentence)
                }
            } else if (current.isEmpty()) {
                current.append(sentence)
            } else if (current.length + 1 + sentence.length <= limit) {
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
