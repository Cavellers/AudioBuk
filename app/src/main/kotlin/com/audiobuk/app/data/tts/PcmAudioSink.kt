package com.audiobuk.app.data.tts

import java.io.Closeable

interface PcmAudioSink : Closeable {
    fun writeSamples(samples: FloatArray)
    fun writeSilence(durationMs: Long)
    fun finish(): Long
}
