package com.audiobuk.app.data.tts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnusualTermScannerTest {
    @Test
    fun detectsSciFiProperNounsAndApostropheNames() {
        val sampleBook = listOf(
            """
            The young Paul Atreides walked through the halls of Arrakis with his mother.
            The Fremen called him Muad'Dib, and spoke of the Kwisatz Haderach in quiet tones.
            House Harkonnen watched Arrakis from afar while Muad'Dib waited in the Sietch.
            Atreides banners flew above the desert while Muad'Dib spoke to the Fremen in the Sietch.
            """.trimIndent(),
        )

        val detected = UnusualTermScanner.scan(sampleBook)
        val terms = detected.map { it.term }

        assertTrue("Expected Muad'Dib in $terms", "Muad'Dib" in terms)
        assertTrue("Expected Atreides in $terms", "Atreides" in terms)
        assertTrue("Expected Sietch in $terms", "Sietch" in terms)
        assertFalse("Common word should be excluded", terms.any { it.equals("mother", ignoreCase = true) })
    }

    @Test
    fun skipsAlreadyConfiguredTerms() {
        val text = listOf("They spoke of Muad'Dib twice, and Muad'Dib answered.")
        val detected = UnusualTermScanner.scan(text, existingTerms = setOf("Muad'Dib"))
        assertFalse(detected.any { it.term.equals("Muad'Dib", ignoreCase = true) })
    }
}
