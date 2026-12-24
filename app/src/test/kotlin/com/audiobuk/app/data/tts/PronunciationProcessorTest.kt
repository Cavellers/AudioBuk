package com.audiobuk.app.data.tts

import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationProcessorTest {
    @Test
    fun appliesEnabledRulesIncludingPossessivesAndLongestMatchFirst() {
        val rules = listOf(
            PronunciationRuleEntity(bookId = 1L, term = "Muad'Dib", replacement = "Mwah-deeb"),
            PronunciationRuleEntity(bookId = 1L, term = "Bene Gesserit", replacement = "Ben-eh Jess-er-it"),
            PronunciationRuleEntity(bookId = 1L, term = "Arrakis", replacement = "Uh-rack-iss", enabled = false),
        )

        val input = "The Bene Gesserit feared Muad'Dib's rise on Arrakis."
        val output = PronunciationProcessor.apply(input, rules)

        assertEquals("The Ben-eh Jess-er-it feared Mwah-deeb's rise on Arrakis.", output)
    }

    @Test
    fun normalizesRomanNumeralChaptersAndUnmappedApostropheNames() {
        val input = "Chapter IV: The desert of Shai'Hulud awaited."
        val output = PronunciationProcessor.apply(input, emptyList())

        assertEquals("Chapter 4: The desert of Shai Hulud awaited.", output)
    }
}
