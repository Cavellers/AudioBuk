package com.audiobuk.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormattersTest {
    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("00:00", formatPlaybackTime(0L))
        assertEquals("00:09", formatPlaybackTime(9_000L))
        assertEquals("04:35", formatPlaybackTime(275_000L))
    }

    @Test
    fun formatsHoursMinutesAndSeconds() {
        assertEquals("1:00:00", formatPlaybackTime(3_600_000L))
        assertEquals("2:05:09", formatPlaybackTime(7_509_000L))
    }

    @Test
    fun clampsNegativeDurationsToZero() {
        assertEquals("00:00", formatPlaybackTime(-5_000L))
    }
}
