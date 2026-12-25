package com.audiobuk.app.data.tts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnusualTermScannerTest {
    @Test
    fun detectsUnusualProperNounsAndApostropheNames() {
        val sampleBook = listOf(
            """
            The young traveler Vaelor walked through the stone halls of Kharzhul with his mother.
            The scholars called him Kael'Vor, and spoke of the Tzevon treaty in quiet tones.
            Council envoy Vaelor watched Kharzhul from afar while Kael'Vor waited near the harbor.
            Northern banners flew above the ridge while Kael'Vor spoke to the wardens of Kharzhul.
            """.trimIndent(),
        )

        val detected = UnusualTermScanner.scan(sampleBook)
        val terms = detected.map { it.term }

        assertTrue("Expected Kael'Vor in $terms", "Kael'Vor" in terms)
        assertTrue("Expected Vaelor in $terms", "Vaelor" in terms)
        assertTrue("Expected Kharzhul in $terms", "Kharzhul" in terms)
        assertFalse("Common word should be excluded", terms.any { it.equals("mother", ignoreCase = true) })
    }

    @Test
    fun skipsAlreadyConfiguredTerms() {
        val text = listOf("They spoke of Kael'Vor twice, and Kael'Vor answered.")
        val detected = UnusualTermScanner.scan(text, existingTerms = setOf("Kael'Vor"))
        assertFalse(detected.any { it.term.equals("Kael'Vor", ignoreCase = true) })
    }
}
