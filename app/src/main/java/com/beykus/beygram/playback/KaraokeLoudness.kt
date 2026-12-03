package com.beykus.beygram.playback

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A small loudness proxy for the two mixes of one track: the mean power of the first [MAX_FRAMES] decoded samples.
 * Both the original and the karaoke file share the timeline, so comparing the same prefix gives the gain that makes
 * the instrumental sit at the level of the song instead of applying a blind constant. Details:
 * - decode stops after about 40 seconds of audio or 6 seconds of wall time, whichever comes first;
 * - PCM16 and float output are supported; a decoder that reports neither returns null;
 * - a failure returns null, and the caller then leaves the gain at 0 dB rather than guessing.
 */
internal object KaraokeLoudness {
    private const val MAX_FRAMES = 40L * 48_000L
    private const val MAX_WALL_NANOS = 6_000_000_000L
    private const val TIMEOUT_US = 10_000L

    /** RMS level in dBFS of the measured prefix, or null when the file cannot be decoded. */
    fun rmsDb(path: String): Double? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val deadline = System.nanoTime() + MAX_WALL_NANOS
            var inputDone = false
            var outputDone = false
            var floatPcm = false
            var sum = 0.0
            var frames = 0L
            while (!outputDone && frames < MAX_FRAMES && System.nanoTime() < deadline) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index)
                        val size = if (buffer == null) -1 else extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                when (val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        floatPcm = codec.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    }
                    in 0..Int.MAX_VALUE -> {
                        val buffer = codec.getOutputBuffer(index)
                        if (buffer != null && info.size > 0) {
                            val measured = measure(buffer, info.offset, info.size, floatPcm)
                            sum += measured.first
                            frames += measured.second
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (frames <= 0L || sum <= 0.0) return null
            10.0 * kotlin.math.log10(sum / frames)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Sum of squares and sample count of one decoded buffer. */
    private fun measure(buffer: ByteBuffer, offset: Int, size: Int, floatPcm: Boolean): Pair<Double, Long> {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(offset)
        buffer.limit(offset + size)
        var sum = 0.0
        var count = 0L
        if (floatPcm) {
            val floats = buffer.asFloatBuffer()
            while (floats.hasRemaining() && count < MAX_FRAMES) {
                val value = floats.get().toDouble()
                sum += value * value
                count++
            }
            return sum to count
        }
        val shorts = buffer.asShortBuffer()
        while (shorts.hasRemaining() && count < MAX_FRAMES) {
            val value = shorts.get() / 32768.0
            sum += value * value
            count++
        }
        return sum to count
    }
}