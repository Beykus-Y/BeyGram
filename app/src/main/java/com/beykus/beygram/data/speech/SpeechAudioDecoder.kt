package com.beykus.beygram.data.speech

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/** Decode the selected local audio track, including Ogg/Opus voice notes and MP4 video notes. */
internal suspend fun decodeSpeechAudio(path: String): SpeechPcm {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(path)
        val track = (0 until extractor.trackCount).firstOrNull { index ->
            extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw SpeechException(SpeechError.InvalidAudio)
        val format = extractor.getTrackFormat(track)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: throw SpeechException(SpeechError.InvalidAudio)
        if (format.containsKey(MediaFormat.KEY_DURATION) &&
            format.getLong(MediaFormat.KEY_DURATION) > SpeechService.maxFileSamples * 1_000_000L / SpeechService.sampleRate
        ) throw SpeechException(SpeechError.AudioTooLong)
        extractor.selectTrack(track)
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            return decodeTrack(extractor, codec)
        } finally {
            codec.release()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: SpeechException) {
        throw failure
    } catch (failure: Exception) {
        throw SpeechException(SpeechError.InvalidAudio, failure)
    } finally {
        extractor.release()
    }
}

private suspend fun decodeTrack(extractor: MediaExtractor, codec: MediaCodec): SpeechPcm {
    val info = MediaCodec.BufferInfo()
    val pcm = SpeechPcmAccumulator()
    var inputDone = false
    var lastActivity = SystemClock.elapsedRealtime()

    while (true) {
        coroutineContext.ensureActive()
        if (!inputDone) {
            val input = codec.dequeueInputBuffer(5_000)
            if (input >= 0) {
                val buffer = requireNotNull(codec.getInputBuffer(input))
                buffer.clear()
                val count = extractor.readSampleData(buffer, 0)
                if (count < 0) {
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(input, 0, count, extractor.sampleTime, 0)
                    extractor.advance()
                }
                lastActivity = SystemClock.elapsedRealtime()
            }
        }

        when (val output = codec.dequeueOutputBuffer(info, 5_000)) {
            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> lastActivity = SystemClock.elapsedRealtime()
            MediaCodec.INFO_TRY_AGAIN_LATER -> {
                if (SystemClock.elapsedRealtime() - lastActivity > 10_000) {
                    throw SpeechException(SpeechError.InvalidAudio)
                }
            }
            else -> if (output >= 0) {
                try {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val buffer = requireNotNull(codec.getOutputBuffer(output)).duplicate().order(ByteOrder.nativeOrder())
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        pcm.append(buffer, codec.getOutputFormat(output), info.presentationTimeUs)
                    }
                } finally {
                    codec.releaseOutputBuffer(output, false)
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return pcm.finish()
                lastActivity = SystemClock.elapsedRealtime()
            }
        }
    }
}

private class SpeechPcmAccumulator {
    private var data = FloatArray(SpeechService.sampleRate * 4)
    private var count = 0
    private var remaining = 0
    private var weightedSum = 0f
    private var sampleRate = 0

    fun append(buffer: ByteBuffer, format: MediaFormat, ptsUs: Long) {
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        if (rate !in 8_000..192_000 || channels !in 1..8 ||
            (encoding != AudioFormat.ENCODING_PCM_16BIT && encoding != AudioFormat.ENCODING_PCM_FLOAT)
        ) throw SpeechException(SpeechError.InvalidAudio)
        val sampleBytes = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
        val frameBytes = channels * sampleBytes
        if (buffer.remaining() % frameBytes != 0) throw SpeechException(SpeechError.InvalidAudio)

        val targetPosition = (ptsUs.coerceAtLeast(0) / 1000) * SpeechService.sampleRate / 1000
        if (targetPosition > count + SpeechService.sampleRate / 20) {
            if (targetPosition > SpeechService.maxFileSamples) throw SpeechException(SpeechError.AudioTooLong)
            while (count < targetPosition) emit(0f)
            remaining = 0
            weightedSum = 0f
        }
        if (sampleRate != rate) {
            remaining = 0
            weightedSum = 0f
            sampleRate = rate
        }
        while (buffer.remaining() >= frameBytes) {
            var sample = 0f
            repeat(channels) {
                sample += if (sampleBytes == 4) buffer.float else buffer.short / 32768f
            }
            sample /= channels
            if (!sample.isFinite()) throw SpeechException(SpeechError.InvalidAudio)
            var weight = SpeechService.sampleRate
            while (weight > 0) {
                val part = minOf(weight, sampleRate - remaining)
                weightedSum += sample * part
                remaining += part
                weight -= part
                if (remaining == sampleRate) {
                    emit((weightedSum / sampleRate).coerceIn(-1f, 1f))
                    weightedSum = 0f
                    remaining = 0
                }
            }
        }
    }

    private fun emit(sample: Float) {
        if (count == SpeechService.maxFileSamples) throw SpeechException(SpeechError.AudioTooLong)
        if (count == data.size) data = data.copyOf((data.size * 2).coerceAtMost(SpeechService.maxFileSamples))
        data[count++] = sample
    }

    fun finish(): SpeechPcm {
        if (count == 0) throw SpeechException(SpeechError.InvalidAudio)
        return SpeechPcm(data, count)
    }
}
