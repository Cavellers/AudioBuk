package com.audiobuk.app.data.tts

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToInt

class WavStreamWriter(
    file: File,
    private val sampleRate: Int,
) : PcmAudioSink {
    private val raf = RandomAccessFile(file, "rw")
    private var totalSamples: Long = 0L
    private var closed = false

    init {
        raf.setLength(0L)
        raf.write(ByteArray(WAV_HEADER_SIZE))
    }

    override fun writeSamples(samples: FloatArray) {
        if (samples.isEmpty()) return
        val pcmBytes = ByteArray(samples.size * BYTES_PER_SAMPLE)
        for (i in samples.indices) {
            val clamped = samples[i].coerceIn(-1.0f, 1.0f)
            val pcm = (clamped * Short.MAX_VALUE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcmBytes[i * 2] = (pcm and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((pcm shr 8) and 0xFF).toByte()
        }
        raf.write(pcmBytes)
        totalSamples += samples.size
    }

    override fun writeSilence(durationMs: Long) {
        if (durationMs <= 0L) return
        val sampleCount = ((sampleRate.toLong() * durationMs) / 1000L).toInt()
        if (sampleCount <= 0) return
        raf.write(ByteArray(sampleCount * BYTES_PER_SAMPLE))
        totalSamples += sampleCount
    }

    override fun finish(): Long {
        if (!closed) {
            val dataSize = totalSamples * BYTES_PER_SAMPLE
            writeHeader(dataSize)
            close()
        }
        return (totalSamples * 1000L) / sampleRate.toLong()
    }

    override fun close() {
        if (!closed) {
            closed = true
            raf.close()
        }
    }

    private fun writeHeader(dataSize: Long) {
        val byteRate = sampleRate * CHANNELS * BYTES_PER_SAMPLE
        val blockAlign = CHANNELS * BYTES_PER_SAMPLE
        val riffChunkSize = 36L + dataSize

        val header = ByteArray(WAV_HEADER_SIZE)
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, riffChunkSize.toInt())
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16)
        writeShortLE(header, 20, 1)
        writeShortLE(header, 22, CHANNELS)
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, byteRate)
        writeShortLE(header, 32, blockAlign)
        writeShortLE(header, 34, 16)
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, dataSize.toInt())

        raf.seek(0L)
        raf.write(header)
    }

    private fun writeIntLE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    companion object {
        private const val WAV_HEADER_SIZE = 44
        private const val CHANNELS = 1
        private const val BYTES_PER_SAMPLE = 2
    }
}
