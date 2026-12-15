package com.beykus.beygram.data.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.coroutines.coroutineContext

internal const val VOICE_NOTE_PCM_RATE = 48_000
internal const val VOICE_NOTE_PCM_CHANNELS = 1
internal const val VOICE_NOTE_MIME_TYPE = "audio/ogg"
private const val captureRate = VOICE_NOTE_PCM_RATE
private const val framesPerBlock = 4_800
private const val maxCaptureFrames = captureRate * 120

/**
 * Bounded, non-blocking observer for PCM owned by the voice-note capture. If TinyASR falls behind, the caller can
 * close this tap and recognize from the already-written PCM file; microphone I/O never waits for inference.
 */
internal class BoundedSpeechPcmTap(capacity: Int = 50) {
    private val channel = Channel<SpeechPcm>(capacity)
    val flow: Flow<SpeechPcm> = channel.receiveAsFlow()

    fun offer(block: SpeechPcm): Boolean = channel.trySend(block).isSuccess

    fun close() = channel.close()
}

internal class DictationCaptureRejected : Exception("Dictation capture owner is no longer eligible")

internal inline fun <T> withDictationCaptureAllowed(mayStart: () -> Boolean, action: () -> T): T {
    if (!mayStart()) throw DictationCaptureRejected()
    return action()
}

/** A single microphone feeds both the private voice-note data and the speech stream. */
@SuppressLint("MissingPermission")
internal suspend fun captureDictation(
    file: File,
    paused: () -> Boolean,
    finished: () -> Boolean,
    mayStartMicrophone: () -> Boolean = { true },
    onPcm: (SpeechPcm, elapsedMillis: Long) -> Unit,
): Int {
    val channels = AudioFormat.CHANNEL_IN_MONO
    val encoding = AudioFormat.ENCODING_PCM_16BIT
    val minimum = AudioRecord.getMinBufferSize(captureRate, channels, encoding)
    if (minimum <= 0) throw SpeechException(SpeechError.InvalidAudio)
    val recorder = withDictationCaptureAllowed(mayStartMicrophone) {
        AudioRecord(MediaRecorder.AudioSource.MIC, captureRate, channels, encoding, maxOf(minimum, 4 * framesPerBlock))
    }
    try {
        if (recorder.state != AudioRecord.STATE_INITIALIZED) throw SpeechException(SpeechError.InvalidAudio)
        val samples = ShortArray(framesPerBlock)
        val bytes = ByteArray(framesPerBlock * 2)
        val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val resampler = DictationResampler()
        var recorded = 0
        file.outputStream().buffered().use { output ->
            while (!finished() && recorded < maxCaptureFrames) {
                coroutineContext.ensureActive()
                if (paused()) {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
                    delay(30)
                    continue
                }
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    withDictationCaptureAllowed(mayStartMicrophone) { recorder.startRecording() }
                }
                val count = recorder.read(samples, 0, minOf(samples.size, maxCaptureFrames - recorded), AudioRecord.READ_BLOCKING)
                if (count < 0) throw SpeechException(SpeechError.InvalidAudio)
                if (count == 0) {
                    delay(10)
                    continue
                }
                shorts.clear()
                shorts.put(samples, 0, count)
                output.write(bytes, 0, count * 2)
                recorded += count
                val speech = resampler.convert(samples, count)
                if (speech.count > 0) onPcm(speech, recorded * 1_000L / captureRate)
            }
        }
        return recorded
    } finally {
        if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) runCatching { recorder.stop() }
        recorder.release()
    }
}

internal fun readDictationPcm(file: File): SpeechPcm {
    val length = file.length()
    if (length !in 2..maxCaptureFrames * 2L || length % 2 != 0L) throw SpeechException(SpeechError.InvalidAudio)
    val output = FloatArray((length / 6).toInt())
    val buffer = ByteArray(framesPerBlock * 2)
    val shorts = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    val samples = ShortArray(framesPerBlock)
    val resampler = DictationResampler()
    var offset = 0
    file.inputStream().use { input ->
        while (true) {
            val read = input.readBlock(buffer, buffer.size)
            if (read == 0) break
            if (read % 2 != 0) throw SpeechException(SpeechError.InvalidAudio)
            shorts.clear()
            shorts.get(samples, 0, read / 2)
            val converted = resampler.convert(samples, read / 2)
            converted.samples.copyInto(output, offset, endIndex = converted.count)
            offset += converted.count
        }
    }
    return SpeechPcm(output, offset)
}

/** Average each three-sample interval, retaining the incomplete interval across recorder reads. */
private class DictationResampler {
    private var sum = 0
    private var samples = 0

    fun convert(input: ShortArray, count: Int): SpeechPcm {
        val output = FloatArray((count + samples) / 3)
        var written = 0
        for (index in 0 until count) {
            sum += input[index]
            samples++
            if (samples == 3) {
                output[written++] = sum / (3 * 32768f)
                samples = 0
                sum = 0
            }
        }
        return SpeechPcm(output, written)
    }
}

internal suspend fun encodeDictationVoice(raw: File, target: File) {
    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, captureRate, VOICE_NOTE_PCM_CHANNELS).apply {
        setInteger(MediaFormat.KEY_BIT_RATE, 48_000)
    }
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
    try {
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
        try {
            raw.inputStream().buffered().use { input ->
                val data = ByteArray(framesPerBlock * 2)
                val info = MediaCodec.BufferInfo()
                var position = 0L
                var inputDone = false
                var track = -1
                var lastActivity = SystemClock.elapsedRealtime()
                while (true) {
                    coroutineContext.ensureActive()
                    if (!inputDone) {
                        val index = codec.dequeueInputBuffer(5_000)
                        if (index >= 0) {
                            val buffer = requireNotNull(codec.getInputBuffer(index)).apply { clear() }
                            val capacity = minOf(data.size, buffer.remaining() and -2)
                            if (capacity <= 0) throw SpeechException(SpeechError.InvalidAudio)
                            val count = input.readBlock(data, capacity)
                            inputDone = count == 0
                            buffer.put(data, 0, count)
                            codec.queueInputBuffer(index, 0, count, position * 1_000_000L / captureRate,
                                if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                            position += count / 2
                            lastActivity = SystemClock.elapsedRealtime()
                        }
                    }
                    val output = codec.dequeueOutputBuffer(info, 5_000)
                    if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        lastActivity = SystemClock.elapsedRealtime()
                    } else if (output >= 0) {
                        val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        try {
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                muxer.writeSampleData(track, requireNotNull(codec.getOutputBuffer(output)), info)
                            }
                        } finally {
                            codec.releaseOutputBuffer(output, false)
                        }
                        if (end) break
                        lastActivity = SystemClock.elapsedRealtime()
                    } else if (SystemClock.elapsedRealtime() - lastActivity > 10_000) {
                        throw SpeechException(SpeechError.Recognition)
                    }
                }
                if (track < 0) throw SpeechException(SpeechError.InvalidAudio)
                muxer.stop()
            }
        } finally {
            muxer.release()
        }
    } finally {
        codec.release()
    }
}

private fun InputStream.readBlock(buffer: ByteArray, limit: Int): Int {
    var count = 0
    while (count < limit) {
        val read = read(buffer, count, limit - count)
        if (read < 0) break
        count += read
    }
    return count
}
