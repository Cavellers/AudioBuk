package com.audiobuk.app.data.tts

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import kotlin.math.roundToInt

class M4aStreamEncoder(
    outputFile: File,
    private val sampleRate: Int,
    bitRate: Int = DEFAULT_BIT_RATE,
) : PcmAudioSink {
    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()

    private var trackIndex = -1
    private var muxerStarted = false
    private var totalSamples = 0L
    private var finished = false
    private var closed = false

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, CHANNELS).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_BYTES)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    override fun writeSamples(samples: FloatArray) {
        if (samples.isEmpty()) return
        val pcmBytes = ByteArray(samples.size * BYTES_PER_SAMPLE)
        for (i in samples.indices) {
            val clamped = samples[i].coerceIn(-1.0f, 1.0f)
            val pcm = (clamped * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcmBytes[i * 2] = (pcm and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((pcm shr 8) and 0xFF).toByte()
        }
        queuePcmBytes(pcmBytes)
    }

    override fun writeSilence(durationMs: Long) {
        if (durationMs <= 0L) return
        val sampleCount = ((sampleRate.toLong() * durationMs) / 1000L).toInt()
        if (sampleCount <= 0) return
        queuePcmBytes(ByteArray(sampleCount * BYTES_PER_SAMPLE))
    }

    override fun finish(): Long {
        if (!finished) {
            finished = true
            signalEndOfInputStream()
            drainEncoder(endOfStream = true)
            close()
        }
        return (totalSamples * 1000L) / sampleRate.toLong()
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
        if (muxerStarted) {
            runCatching { muxer.stop() }
        }
        runCatching { muxer.release() }
    }

    private fun queuePcmBytes(pcmBytes: ByteArray) {
        var offset = 0
        while (offset < pcmBytes.size) {
            val inputBufferIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            if (inputBufferIndex >= 0) {
                val inputBuffer = codec.getInputBuffer(inputBufferIndex) ?: continue
                inputBuffer.clear()
                val chunkBytes = minOf(inputBuffer.remaining(), pcmBytes.size - offset)
                val alignedBytes = chunkBytes - (chunkBytes % BYTES_PER_SAMPLE)
                if (alignedBytes > 0) {
                    inputBuffer.put(pcmBytes, offset, alignedBytes)
                    val ptsUs = (totalSamples * 1_000_000L) / sampleRate.toLong()
                    codec.queueInputBuffer(inputBufferIndex, 0, alignedBytes, ptsUs, 0)
                    totalSamples += alignedBytes / BYTES_PER_SAMPLE
                    offset += alignedBytes
                }
            }
            drainEncoder(endOfStream = false)
        }
    }

    private fun signalEndOfInputStream() {
        while (true) {
            val inputBufferIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            if (inputBufferIndex >= 0) {
                val ptsUs = (totalSamples * 1_000_000L) / sampleRate.toLong()
                codec.queueInputBuffer(
                    inputBufferIndex,
                    0,
                    0,
                    ptsUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
                return
            }
            drainEncoder(endOfStream = false)
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        while (true) {
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) TIMEOUT_US else 0L)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                }

                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }

                outputIndex >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outputIndex)
                    if (encodedData != null && bufferInfo.size > 0 &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        muxerStarted
                    ) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return
                    }
                }
            }
        }
    }

    companion object {
        private const val CHANNELS = 1
        private const val BYTES_PER_SAMPLE = 2
        private const val DEFAULT_BIT_RATE = 64_000
        private const val MAX_INPUT_BYTES = 16 * 1024
        private const val TIMEOUT_US = 10_000L
    }
}
