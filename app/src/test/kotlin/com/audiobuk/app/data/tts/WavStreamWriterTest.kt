package com.audiobuk.app.data.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavStreamWriterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writesValidPcm16MonoWavHeaderAndDuration() {
        val outFile = tempFolder.newFile("sample.wav")
        val sampleRate = 22_050

        val writer = WavStreamWriter(outFile, sampleRate)
        writer.writeSamples(FloatArray(sampleRate) { 0.25f })
        writer.writeSilence(500L)
        val durationMs = writer.finish()

        assertEquals(1500L, durationMs)
        val bytes = outFile.readBytes()
        assertTrue(bytes.size > 44)
        assertEquals("RIFF", String(bytes.copyOfRange(0, 4)))
        assertEquals("WAVE", String(bytes.copyOfRange(8, 12)))
        assertEquals("fmt ", String(bytes.copyOfRange(12, 16)))
        assertEquals("data", String(bytes.copyOfRange(36, 40)))

        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(bytes.size - 8, header.getInt(4))
        assertEquals(sampleRate, header.getInt(24))
        assertEquals(bytes.size - 44, header.getInt(40))
    }
}
