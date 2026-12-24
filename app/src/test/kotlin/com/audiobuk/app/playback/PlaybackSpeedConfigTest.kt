package com.audiobuk.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedConfigTest {
    @Test
    fun clampsBelowMinimumAndAboveMaximum() {
        assertEquals(0.5f, PlaybackSpeedConfig.normalize(0.1f), 0.001f)
        assertEquals(3.0f, PlaybackSpeedConfig.normalize(4.5f), 0.001f)
    }

    @Test
    fun roundsToNearestFiveHundredthsStep() {
        assertEquals(1.25f, PlaybackSpeedConfig.normalize(1.24f), 0.001f)
        assertEquals(1.50f, PlaybackSpeedConfig.normalize(1.52f), 0.001f)
        assertEquals(1.00f, PlaybackSpeedConfig.normalize(1.00f), 0.001f)
    }
}
