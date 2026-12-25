package com.audiobuk.app.data.tts

import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationProcessorTest {
    @Test
    fun appliesEnabledRulesIncludingPossessivesAndLongestMatchFirst() {
        val rules = listOf(
            PronunciationRuleEntity(bookId = 1L, term = "Kael'Vor", replacement = "Kay-el Vor"),
            PronunciationRuleEntity(bookId = 1L, term = "Sera Talen", replacement = "Say-rah Tah-len"),
            PronunciationRuleEntity(bookId = 1L, term = "Vaelor", replacement = "Vay-lore", enabled = false),
        )

        val input = "The Sera Talen awaited Kael'Vor's return to Vaelor."
        val output = PronunciationProcessor.apply(input, rules)

        assertEquals("The Say-rah Tah-len awaited Kay-el Vor's return to Vaelor.", output)
    }

    @Test
    fun normalizesRomanNumeralChaptersAndUnmappedApostropheNames() {
        val input = "Chapter IV: The valleys of Kor'Dahl awaited."
        val output = PronunciationProcessor.apply(input, emptyList())

        assertEquals("Chapter 4: The valleys of Kor Dahl awaited.", output)
    }

    @Test
    fun mapsChunksOneToOneWhilePreservingMetadata() {
        val displayChunks = listOf(
            NarrationChunk(text = "Chapter IV", pauseAfterMs = 550L, isTitle = true),
            NarrationChunk(text = "Kael'Vor reached the gate.", pauseAfterMs = 850L, hasSceneBreakAfter = true),
        )
        val rules = listOf(
            PronunciationRuleEntity(bookId = 1L, term = "Kael'Vor", replacement = "Kay-el Vor"),
        )

        val spoken = PronunciationProcessor.applyToChunks(displayChunks, rules)

        assertEquals(2, spoken.size)
        assertEquals("Chapter 4", spoken[0].text)
        assertEquals(true, spoken[0].isTitle)
        assertEquals("Kay-el Vor reached the gate.", spoken[1].text)
        assertEquals(true, spoken[1].hasSceneBreakAfter)
    }
}
