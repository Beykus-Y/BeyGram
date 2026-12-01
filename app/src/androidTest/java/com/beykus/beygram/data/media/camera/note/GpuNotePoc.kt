package com.beykus.beygram.data.media.camera.note

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.sin

/**
 * Headless encoder proof. Invoked by synthetic instrumentation only; owns no camera, microphone,
 * chat state or production entry point. Pixels reach the AVC input Surface through EGL.
 */
internal object GpuNotePoc {
    const val SIDE = 480
    const val FPS = 30
    private const val VIDEO_BITRATE = 1_400_000
    private const val AUDIO_BITRATE = 96_000
    private const val SAMPLE_RATE = 48_000
    private const val SAMPLES_PER_FRAME = SAMPLE_RATE / FPS
    private const val AAC_FRAME_SAMPLES = 1024
    private const val CODEC_TIMEOUT_MS = 5000L

    fun recordSyntheticClip(output: File, frameCount: Int) {
        require(frameCount in FPS..(FPS * 59 + 15))
        require(!output.exists())
        var complete = false
        try {
            encode(output, frameCount)
            complete = true
        } finally {
            if (!complete) output.delete()
        }
    }

    private fun encode(output: File, frameCount: Int) {
        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, SIDE, SIDE).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
        }
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val videoName = checkNotNull(codecs.findEncoderForFormat(videoFormat)) { "No square AVC surface encoder" }
        val audioName = checkNotNull(codecs.findEncoderForFormat(audioFormat)) { "No AAC-LC encoder" }
        val video = MediaCodec.createByCodecName(videoName)
        try {
            video.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = video.createInputSurface()
            try {
                video.start()
                val audio = MediaCodec.createByCodecName(audioName)
                try {
                    audio.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    audio.start()
                    PocMp4Writer(output, video, audio).use { mux ->
                        PocMaskedSurface(input, SIDE).use { gl ->
                            gl.initialize()
                            renderTake(gl, mux, video, audio, frameCount)
                        }
                    }
                } finally {
                    audio.release()
                }
            } finally {
                input.release()
            }
        } finally {
            video.release()
        }
    }

    private fun renderTake(
        gl: PocMaskedSurface,
        mux: PocMp4Writer,
        video: MediaCodec,
        audio: MediaCodec,
        frameCount: Int
    ) {
        var nextAudioSample = 0
        for (frame in 0 until frameCount) {
            mux.drain()
            gl.draw(frame, frame.toLong() * 1_000_000_000L / FPS)
            val audioEnd = (frame + 1) * SAMPLES_PER_FRAME
            while (nextAudioSample < audioEnd) {
                val count = min(AAC_FRAME_SAMPLES, audioEnd - nextAudioSample)
                queuePcm(audio, mux, nextAudioSample, count)
                nextAudioSample += count
            }
        }
        video.signalEndOfInputStream()
        queuePcm(audio, mux, nextAudioSample, 0)
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (!mux.finished) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out draining AVC/AAC EOS" }
            mux.drain(waitUs = 5000)
        }
        mux.finish()
    }

    private fun queuePcm(audio: MediaCodec, mux: PocMp4Writer, firstSample: Int, count: Int) {
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (true) {
            val index = audio.dequeueInputBuffer(5000)
            if (index >= 0) {
                val buffer = checkNotNull(audio.getInputBuffer(index)).order(ByteOrder.LITTLE_ENDIAN)
                buffer.clear()
                val samples = min(count, buffer.remaining() / Short.SIZE_BYTES)
                check(samples == count) { "AAC input buffer too small for synthetic packet" }
                repeat(samples) { offset ->
                    val n = firstSample + offset
                    // A short tone begins on the same origin as the first video frame.
                    val value = if (n % SAMPLE_RATE < SAMPLE_RATE / 10) {
                        (sin(n * 2.0 * Math.PI * 880 / SAMPLE_RATE) * 8000).toInt().toShort()
                    } else 0.toShort()
                    buffer.putShort(value)
                }
                val timeUs = firstSample.toLong() * 1_000_000L / SAMPLE_RATE
                audio.queueInputBuffer(
                    index, 0, samples * Short.SIZE_BYTES, timeUs,
                    if (count == 0) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                )
                return
            }
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for an AAC input buffer" }
            mux.drain()
        }
    }
}

private class PocMp4Writer(output: File, video: MediaCodec, audio: MediaCodec) : AutoCloseable {
    private val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val tracks = listOf(Track(video), Track(audio))
    private val staged = ArrayDeque<Sample>()
    private var stagedBytes = 0
    private var started = false

    val finished: Boolean
        get() = tracks.all { it.eos }

    fun drain(waitUs: Long = 0) {
        tracks.forEach { track ->
            if (!track.eos) drain(track, waitUs)
        }
    }

    private fun drain(track: Track, waitUs: Long) {
        val info = MediaCodec.BufferInfo()
        var timeoutUs = waitUs
        while (!track.eos) {
            val index = track.codec.dequeueOutputBuffer(info, timeoutUs)
            timeoutUs = 0
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> addTrack(track)
                index >= 0 -> {
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val buffer = checkNotNull(track.codec.getOutputBuffer(index))
                            write(track, buffer, info)
                        }
                        track.eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    } finally {
                        track.codec.releaseOutputBuffer(index, false)
                    }
                }
            }
        }
    }

    private fun addTrack(track: Track) {
        check(track.index < 0 && !started) { "Codec output format changed more than once" }
        track.index = muxer.addTrack(track.codec.outputFormat)
        if (tracks.all { it.index >= 0 }) {
            muxer.start()
            started = true
            while (staged.isNotEmpty()) {
                val sample = staged.removeFirst()
                muxer.writeSampleData(sample.track.index, sample.buffer, sample.info)
            }
            stagedBytes = 0
        }
    }

    private fun write(track: Track, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (started) {
            muxer.writeSampleData(track.index, buffer, info)
        } else {
            check(info.size <= MAX_STAGED_BYTES - stagedBytes) { "Codec formats did not arrive within staging budget" }
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            val copy = ByteBuffer.allocateDirect(info.size)
            copy.put(buffer)
            copy.flip()
            val sampleInfo = MediaCodec.BufferInfo().apply {
                set(0, info.size, info.presentationTimeUs, info.flags)
            }
            staged += Sample(track, copy, sampleInfo)
            stagedBytes += info.size
        }
    }

    fun finish() {
        check(started && finished) { "Incomplete MP4" }
        muxer.stop()
    }

    override fun close() {
        muxer.release()
    }

    private class Track(val codec: MediaCodec, var index: Int = -1, var eos: Boolean = false)
    private class Sample(val track: Track, val buffer: ByteBuffer, val info: MediaCodec.BufferInfo)

    private companion object {
        const val MAX_STAGED_BYTES = 4 * 1024 * 1024
    }
}
