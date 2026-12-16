package com.beykus.beygram.data.media.camera.note

import android.app.Instrumentation
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import kotlin.math.min
import kotlin.math.sin

/**
 * Headless instrumentation-only encoder. Both synthetic and real sources use the same masked
 * AVC surface encoder, AAC encoder and MP4 writer.
 */
internal object GpuNotePoc {
    const val SIDE = 480
    const val FPS = 30
    private const val VIDEO_BITRATE = 1_400_000
    private const val AUDIO_BITRATE = 96_000
    private const val SAMPLE_RATE = POC_SAMPLE_RATE
    private const val SAMPLES_PER_FRAME = SAMPLE_RATE / FPS
    private const val AAC_FRAME_SAMPLES = 1024
    private const val CODEC_TIMEOUT_MS = 5000L

    fun recordSyntheticClip(output: File, frameCount: Int, cancelled: () -> Boolean = { false }) {
        require(frameCount in FPS..(FPS * 59 + 15))
        withEncoders(output) { gl, mux, video, audio ->
            renderTake(mux, video, audio, frameCount, cancelled, gl::draw)
        }
    }

    fun recordOesFixture(output: File) {
        withEncoders(output) { gl, mux, video, audio ->
            gl.cameraInput().use { input ->
                input.texture.setDefaultBufferSize(640, 480)
                val geometry = PocCameraGeometry(Size(640, 480), Rect(0, 0, 640, 480),
                    rotation = 90, mirror = true, sensorRotation = 0, producerMirrors = false,
                    hasCameraTransform = false)
                val brush = Paint()
                renderTake(mux, video, audio, FPS, { false }) { _, pts ->
                    val canvas = input.surface.lockCanvas(null)
                    try {
                        canvas.drawColor(Color.MAGENTA)
                        brush.color = Color.RED
                        canvas.drawRect(80f, 0f, 320f, 240f, brush)
                        brush.color = Color.GREEN
                        canvas.drawRect(320f, 0f, 560f, 240f, brush)
                        brush.color = Color.BLUE
                        canvas.drawRect(80f, 240f, 320f, 480f, brush)
                        brush.color = Color.YELLOW
                        canvas.drawRect(320f, 240f, 560f, 480f, brush)
                    } finally {
                        input.surface.unlockCanvasAndPost(canvas)
                    }
                    val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
                    while (input.nextTimestamp() == null) {
                        check(SystemClock.elapsedRealtime() < deadline) { "OES fixture didn't arrive" }
                        Thread.sleep(2)
                    }
                    gl.drawCamera(input, geometry, pts)
                }
            }
        }
    }

    fun recordCameraClip(
        output: File,
        instrumentation: Instrumentation,
        facing: Int,
        durationMs: Long,
        cancelled: () -> Boolean = { false }
    ): PocCaptureTiming {
        require(durationMs in 1000..59_500)
        return withEncoders(output) { gl, mux, video, audio ->
            gl.cameraInput().use { input ->
                PocPreviewSource(instrumentation, input, facing, Surface.ROTATION_0).use { preview ->
                    preview.open()
                    awaitPreview(input, preview, cancelled)
                    PocMicrophone().use { mic ->
                        val origin = SystemClock.elapsedRealtimeNanos()
                        mic.start()
                        capture(gl, input, preview, mic, mux, video, audio, origin, durationMs, cancelled)
                    }
                }
            }
        }
    }

    private fun awaitPreview(input: PocCameraTexture, preview: PocPreviewSource, cancelled: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (true) {
            checkCancellation(cancelled)
            preview.observedProducerLoss()?.let { throw it }
            if (preview.geometry.get() != null && input.nextTimestamp() != null) return
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for a real preview frame" }
            Thread.sleep(2)
        }
    }

    private fun <T> withEncoders(
        output: File,
        block: (PocMaskedSurface, PocMp4Writer, MediaCodec, MediaCodec) -> T
    ): T {
        require(!output.exists())
        var complete = false
        try {
            val result = encode(output, block)
            complete = true
            return result
        } finally {
            if (!complete) output.delete()
        }
    }

    private fun <T> encode(
        output: File,
        block: (PocMaskedSurface, PocMp4Writer, MediaCodec, MediaCodec) -> T
    ): T {
        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, SIDE, SIDE).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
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
                    return PocMp4Writer(output, video, audio).use { mux ->
                        PocMaskedSurface(input, SIDE).use { gl ->
                            gl.initialize()
                            block(gl, mux, video, audio)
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
        mux: PocMp4Writer,
        video: MediaCodec,
        audio: MediaCodec,
        frameCount: Int,
        cancelled: () -> Boolean,
        draw: (Int, Long) -> Unit
    ) {
        var nextAudioSample = 0
        for (frame in 0 until frameCount) {
            checkCancellation(cancelled)
            mux.drain()
            draw(frame, frame.toLong() * 1_000_000_000L / FPS)
            val audioEnd = (frame + 1) * SAMPLES_PER_FRAME
            while (nextAudioSample < audioEnd) {
                val count = min(AAC_FRAME_SAMPLES, audioEnd - nextAudioSample)
                val first = nextAudioSample
                queuePcm(audio, mux, first.toLong() * 1_000_000L / SAMPLE_RATE, count, cancelled) { offset ->
                    val n = first + offset
                    if (n % SAMPLE_RATE < SAMPLE_RATE / 10) {
                        (sin(n * 2.0 * Math.PI * 880 / SAMPLE_RATE) * 8000).toInt().toShort()
                    } else 0.toShort()
                }
                nextAudioSample += count
            }
        }
        finish(mux, video, audio, nextAudioSample.toLong() * 1_000_000L / SAMPLE_RATE, cancelled)
    }

    private fun capture(
        gl: PocMaskedSurface,
        input: PocCameraTexture,
        preview: PocPreviewSource,
        mic: PocMicrophone,
        mux: PocMp4Writer,
        video: MediaCodec,
        audio: MediaCodec,
        origin: Long,
        durationMs: Long,
        cancelled: () -> Boolean
    ): PocCaptureTiming {
        val end = origin + durationMs * 1_000_000L
        // At most 250ms of raw PCM while AudioRecord acquires a timestamp.
        val pcm = ShortArray(SAMPLE_RATE / 4)
        var pending = 0
        var position = 0L
        var audioFirst = -1L
        var audioEnd = 0L
        var videoFirst = -1L
        var videoLast = -1L
        var frames = 0
        var dropped = 0
        // Bounded grace lets already captured buffers drain through the producer after cutoff.
        while (SystemClock.elapsedRealtimeNanos() < end + 100_000_000L) {
            checkCancellation(cancelled)
            preview.observedProducerLoss()?.let { throw it }
            mux.drain()
            val now = SystemClock.elapsedRealtimeNanos()
            val timestamp = input.nextTimestamp()
            val geometry = preview.geometry.get()
            if (timestamp != null && geometry != null) {
                check(timestamp in (now - 750_000_000L)..(now + 50_000_000L)) {
                    "Unexpected SurfaceTexture timestamp domain"
                }
                val time = timestamp - origin
                // Keep sensor PTS. A half-rate source must not appear to be a 30 FPS clip.
                // Tolerance permits nominal 30 FPS jitter and rejects alternate 60 FPS frames.
                if (time >= 0 && timestamp < end && (videoLast < 0 || time - videoLast >= 26_000_000L)) {
                    gl.drawCamera(input, geometry, time)
                    if (videoFirst < 0) videoFirst = time
                    videoLast = time
                    frames++
                } else {
                    dropped++
                }
            }

            val anchored = mic.updateClock()
            if (!anchored) check(pending < pcm.size) { "AudioRecord timestamp missed the PCM staging window" }
            if (pending < pcm.size) {
                pending += mic.read(pcm, pending, min(AAC_FRAME_SAMPLES, pcm.size - pending))
            }
            if (anchored && pending > 0) {
                var offset = 0
                while (offset < pending) {
                    val time = mic.timeNs(position + offset)
                    if (time >= end) break
                    if (time < origin) {
                        offset++
                        continue
                    }
                    val framesUntilEnd = ((end - time) * SAMPLE_RATE / 1_000_000_000L).toInt()
                    val count = minOf(AAC_FRAME_SAMPLES, pending - offset, framesUntilEnd)
                    if (count <= 0) break
                    val pts = time - origin
                    queuePcm(audio, mux, pts / 1000L, count, cancelled) { pcm[offset + it] }
                    if (audioFirst < 0) audioFirst = pts
                    audioEnd = mic.timeNs(position + offset + count) - origin
                    offset += count
                }
                position += pending
                pending = 0
            }
            Thread.sleep(2)
        }
        check(videoFirst >= 0 && audioFirst >= 0) { "Preview or microphone produced no timestamped data" }
        finish(mux, video, audio, audioEnd / 1000L, cancelled)
        return PocCaptureTiming(frames, dropped, audioFirst - videoFirst, mic.clockDriftNs,
            audioEnd - videoLast - 1_000_000_000L / FPS)
    }

    private fun finish(
        mux: PocMp4Writer, video: MediaCodec, audio: MediaCodec, audioEndUs: Long,
        cancelled: () -> Boolean
    ) {
        checkCancellation(cancelled)
        video.signalEndOfInputStream()
        queuePcm(audio, mux, audioEndUs, 0, cancelled) { error("EOS has no samples") }
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (!mux.finished) {
            checkCancellation(cancelled)
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out draining AVC/AAC EOS" }
            mux.drain(waitUs = 5000)
        }
        mux.finish()
    }

    private fun queuePcm(
        audio: MediaCodec,
        mux: PocMp4Writer,
        timeUs: Long,
        count: Int,
        cancelled: () -> Boolean,
        sample: (Int) -> Short
    ) {
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (true) {
            checkCancellation(cancelled)
            val index = audio.dequeueInputBuffer(5000)
            if (index >= 0) {
                val buffer = checkNotNull(audio.getInputBuffer(index)).order(ByteOrder.LITTLE_ENDIAN)
                buffer.clear()
                check(count <= buffer.remaining() / Short.SIZE_BYTES) { "AAC input buffer too small" }
                repeat(count) { buffer.putShort(sample(it)) }
                audio.queueInputBuffer(index, 0, count * Short.SIZE_BYTES, timeUs,
                    if (count == 0) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                return
            }
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for an AAC input buffer" }
            mux.drain()
        }
    }

    private fun checkCancellation(cancelled: () -> Boolean) {
        if (cancelled()) throw CancellationException("Synthetic or camera take cancelled")
    }

}

internal data class PocCaptureTiming(
    val videoFrames: Int,
    val discardedFrames: Int,
    val audioStartOffsetNs: Long,
    val audioClockDriftNs: Long,
    val audioEndOffsetNs: Long
)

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
