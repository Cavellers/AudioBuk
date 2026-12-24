package com.audiobuk.app.data

import com.audiobuk.app.data.local.AudioBukConverters
import com.audiobuk.app.data.model.BookFormat
import com.audiobuk.app.data.model.ChapterCacheStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioBukConvertersTest {
    private val converters = AudioBukConverters()

    @Test
    fun bookFormatRoundTrip() {
        BookFormat.entries.forEach { format ->
            val serialized = converters.fromBookFormat(format)
            assertEquals(format, converters.toBookFormat(serialized))
        }
    }

    @Test
    fun chapterCacheStatusRoundTrip() {
        ChapterCacheStatus.entries.forEach { status ->
            val serialized = converters.fromChapterCacheStatus(status)
            assertEquals(status, converters.toChapterCacheStatus(serialized))
        }
    }
}
