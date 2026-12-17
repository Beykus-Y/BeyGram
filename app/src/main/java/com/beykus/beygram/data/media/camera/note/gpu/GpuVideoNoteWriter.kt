package com.beykus.beygram.data.media.camera.note.gpu

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.VisibleForTesting
import androidx.camera.core.CameraSelector
import androidx.lifecycle.LifecycleOwner
import com.beykus.beygram.data.media.GpuVideoNoteFormat
import com.beykus.beygram.data.media.VIDEO_NOTE_SEGMENT_MS
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import kotlin.math.min

/** Same payload target as legacy export; 500ms for mux sample tails before TDLib's 60s cap. */
internal const val GPU_VIDEO_NOTE_MAX_CAPTURE_MS = VIDEO_NOTE_SEGMENT_MS

/**
 * Single-take AVC/AAC writer. Camera frames are masked before they reach the encoder surface;
 * no unmasked camera source is written to disk.
 */
internal object GpuVideoNoteWriter {
    private const val SIDE = GpuVideoNoteFormat.SIDE
    private const val FPS = GpuVideoNoteFormat.FPS
    private const val VIDEO_BITRATE = GpuVideoNoteFormat.VIDEO_BITRATE
    private const val AUDIO_BITRATE = GpuVideoNoteFormat.AUDIO_BITRATE
    private const val SAMPLE_RATE = GpuVideoNoteFormat.AUDIO_SAMPLE_RATE
    private const val AAC_FRAME_SAMPLES = 1024
    private const val CODEC_TIMEOUT_MS = 5000L

    /** Exercise codec/GL initialization only; microphone capture is deferred to an active take. */
    fun preflight() {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val videoName = checkNotNull(codecs.findEncoderForFormat(videoFormat())) { "No square AVC surface encoder" }
        val audioName = checkNotNull(codecs.findEncoderForFormat(audioFormat())) { "No AAC-LC encoder" }
        val video = MediaCodec.createByCodecName(videoName)
        try {
            video.configure(videoFormat(), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = video.createInputSurface()
            try { GpuMaskedSurface(surface, SIDE).use { it.initialize() } }
            finally { surface.release() }
        } finally { video.release() }
        val audio = MediaCodec.createByCodecName(audioName)
        try { audio.configure(audioFormat(), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
        finally { audio.release() }
        // Do not create AudioRecord during preflight. The microphone starts only after the
        // selected session begins a user-authorized take and its own camera has a usable frame.
    }

    /** Camera bind + masked first-frame proof happens before the backend dispatcher selects GPU. */
    fun preflightCamera(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        facing: Int,
        onNoResources: () -> Unit = {}
    ): GpuCameraPreflightResult.Ready {
        val clock = object : GpuPreflightClock {
            override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
            override fun pause(durationMs: Long) { Thread.sleep(durationMs) }
        }
        when (val result = GpuCameraPreflightOwner(clock).prepare {
            GpuCameraVideoPreflightSource(context, lifecycleOwner, facing)
        }) {
            is GpuCameraPreflightResult.Ready -> return result
            is GpuCameraPreflightResult.LegacyFallback -> {
                onNoResources()
                error(result.reason)
            }
            is GpuCameraPreflightResult.Cancelled -> {
                onNoResources()
                throw CancellationException(result.reason)
            }
        }
    }

    fun record(
        output: File,
        context: Context,
        lifecycleOwner: LifecycleOwner,
        facing: Int,
        durationMs: Long,
        cancelled: () -> Boolean = { false },
        stopRequested: () -> Boolean = { false }
    ): GpuCaptureTiming {
        require(facing == CameraSelector.LENS_FACING_FRONT || facing == CameraSelector.LENS_FACING_BACK)
        require(durationMs in 1_000L..GPU_VIDEO_NOTE_MAX_CAPTURE_MS)
        return withEncoders(output) { gl, mux, video, audio ->
            gl.cameraInput().use { input ->
                GpuCameraPreviewSource(context, lifecycleOwner, input, facing, Surface.ROTATION_0).use { preview ->
                    preview.open()
                    awaitPreview(input, preview, cancelled)
                    GpuMicrophone().use { mic ->
                        val origin = SystemClock.elapsedRealtimeNanos()
                        mic.start()
                        capture(gl, input, preview, mic, mux, video, audio, origin, durationMs, cancelled, stopRequested)
                    }
                }
            }
        }
    }

    /** Consume the preflight lease on its owning worker; CameraX and GLES are not rebound. */
    fun recordPrepared(
        output: File,
        camera: GpuCameraVideoPreflightSource,
        durationMs: Long,
        cancelled: () -> Boolean = { false },
        stopRequested: () -> Boolean = { false },
        onCaptureOrigin: (Long) -> Unit = {}
    ): GpuCaptureTiming {
        require(!output.exists())
        require(durationMs in 1_000L..GPU_VIDEO_NOTE_MAX_CAPTURE_MS)
        checkCancellation(cancelled)
        check(!stopRequested()) { "GPU video note was cancelled before encoder startup" }
        val videoFormat = videoFormat()
        val audioFormat = audioFormat()
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val videoName = checkNotNull(codecs.findEncoderForFormat(videoFormat)) { "No square AVC surface encoder" }
        val audioName = checkNotNull(codecs.findEncoderForFormat(audioFormat)) { "No AAC-LC encoder" }
        val video = MediaCodec.createByCodecName(videoName)
        var audio: MediaCodec? = null
        var encoderSurface: Surface? = null
        var complete = false
        try {
            video.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoderSurface = video.createInputSurface()
            video.start()
            camera.attachEncoderSurface(checkNotNull(encoderSurface))

            val audioCodec = MediaCodec.createByCodecName(audioName)
            audio = audioCodec
            audioCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioCodec.start()

            var timing: GpuCaptureTiming? = null
            GpuMp4Writer(output, video, audioCodec).use { mux ->
                val preview = checkNotNull(camera.preview)
                val input = checkNotNull(camera.input)
                val gl = checkNotNull(camera.maskedSurface)
                check(preview.observedProducerLoss() == null) { "CameraX Surface was lost before the take started" }
                check(!stopRequested()) { "GPU video note was cancelled before microphone start" }
                val firstFrameNs = awaitPreparedFrame(input, preview, cancelled)
                check(!stopRequested()) { "GPU video note was cancelled before microphone start" }
                GpuMicrophone().use { mic ->
                    check(!stopRequested()) { "GPU video note was cancelled before microphone start" }
                    mic.start()
                    gl.drawCamera(input, checkNotNull(preview.geometry.get()), 1L)
                    onCaptureOrigin(firstFrameNs)
                    timing = capture(gl, input, preview, mic, mux, video, audioCodec, firstFrameNs,
                        durationMs, cancelled, stopRequested)
                }
            }
            complete = true
            return checkNotNull(timing)
        } catch (failure: Exception) {
            output.delete()
            throw failure
        } finally {
            runCatching { audio?.release() }
            runCatching { encoderSurface?.release() }
            runCatching { video.release() }
            if (!complete) output.delete()
        }
    }

    private fun awaitPreparedFrame(
        input: GpuCameraTexture,
        preview: GpuCameraPreviewSource,
        cancelled: () -> Boolean
    ): Long {
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (true) {
            checkCancellation(cancelled)
            preview.observedProducerLoss()?.let { throw it }
            if (preview.geometry.get() != null) {
                input.nextTimestamp()?.let { timestamp ->
                    check(timestamp > 0) { "Prepared CameraX Surface returned an invalid frame timestamp" }
                    return timestamp
                }
            }
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out resuming the prepared GPU camera" }
            Thread.sleep(2)
        }
    }

    private fun awaitPreview(input: GpuCameraTexture, preview: GpuCameraPreviewSource, cancelled: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + CODEC_TIMEOUT_MS
        while (true) {
            checkCancellation(cancelled)
            preview.observedProducerLoss()?.let { throw it }
            if (preview.geometry.get() != null && input.nextTimestamp() != null) return
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for a real preview frame" }
            Thread.sleep(2)
        }
    }

    /** Instrumentation supplies only pixels/PCM, while the production shader, codecs and muxer run unchanged. */
    @VisibleForTesting
    internal fun encodeTestPattern(
        output: File,
        durationMs: Long,
        audioSample: (Int) -> Short,
        simulateCameraLossAfterFrames: Int? = null,
        cancelled: () -> Boolean = { false }
    ): Boolean {
        require(durationMs in 1_000L..GPU_VIDEO_NOTE_MAX_CAPTURE_MS)
        val frameCount = (durationMs * FPS / 1_000L).toInt()
        require(simulateCameraLossAfterFrames == null || simulateCameraLossAfterFrames in 1 until frameCount)
        return withEncoders(output) { gl, mux, video, audio ->
            var nextSample = 0
            val framesToWrite = simulateCameraLossAfterFrames ?: frameCount
            repeat(framesToWrite) { frame ->
                checkCancellation(cancelled)
                mux.drain()
                gl.draw(frame, frame.toLong() * 1_000_000_000L / FPS)
                val frameEnd = ((frame + 1L) * SAMPLE_RATE / FPS).toInt()
                while (nextSample < frameEnd) {
                    val first = nextSample
                    val count = minOf(AAC_FRAME_SAMPLES, frameEnd - first)
                    queuePcm(audio, mux, first.toLong() * 1_000_000L / SAMPLE_RATE, count, cancelled) {
                        audioSample(first + it)
                    }
                    nextSample += count
                }
            }
            finishCapturedGpuNote(
                hasTimestampedVideo = framesToWrite > 0,
                hasTimestampedAudio = nextSample > 0,
                cameraLoss = if (simulateCameraLossAfterFrames != null) {
                    IllegalStateException("Synthetic CameraX interruption")
                } else null,
                cancelled = cancelled,
            ) { finish(mux, video, audio, nextSample.toLong() * 1_000_000L / SAMPLE_RATE, cancelled) }
        }
    }

    private fun <T> withEncoders(
        output: File,
        block: (GpuMaskedSurface, GpuMp4Writer, MediaCodec, MediaCodec) -> T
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
        block: (GpuMaskedSurface, GpuMp4Writer, MediaCodec, MediaCodec) -> T
    ): T {
        val videoFormat = videoFormat()
        val audioFormat = audioFormat()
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
                    return GpuMp4Writer(output, video, audio).use { mux ->
                        GpuMaskedSurface(input, SIDE).use { gl ->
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

    private fun videoFormat() = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, SIDE, SIDE).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }

    private fun audioFormat() = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
        }

    private fun capture(
        gl: GpuMaskedSurface,
        input: GpuCameraTexture,
        preview: GpuCameraPreviewSource,
        mic: GpuMicrophone,
        mux: GpuMp4Writer,
        video: MediaCodec,
        audio: MediaCodec,
        origin: Long,
        durationMs: Long,
        cancelled: () -> Boolean,
        stopRequested: () -> Boolean
    ): GpuCaptureTiming {
        val end = origin + durationMs * 1_000_000L
        var stoppedAt = Long.MAX_VALUE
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
        var cameraLoss: Exception? = null
        // Bounded grace lets already captured buffers drain through the producer after cutoff.
        while (true) {
            checkCancellation(cancelled)
            val now = SystemClock.elapsedRealtimeNanos()
            if (stopRequested() && stoppedAt == Long.MAX_VALUE) stoppedAt = now
            val captureEnd = minOf(end, stoppedAt)
            val failure = preview.observedProducerLoss()
            if (failure != null) {
                // Stored AVC frames have already been masked; stop taking new frames/PCM,
                // then try the same bounded EOS/mux validation on the data already queued.
                cameraLoss = failure
                break
            }
            if (now >= captureEnd + 100_000_000L) break
            mux.drain()
            val timestamp = input.nextTimestamp()
            val geometry = preview.geometry.get()
            if (timestamp != null && geometry != null) {
                check(timestamp in (now - 750_000_000L)..(now + 50_000_000L)) {
                    "Unexpected SurfaceTexture timestamp domain"
                }
                val time = timestamp - origin
                // Keep sensor PTS. A half-rate source must not appear to be a 30 FPS clip.
                // Tolerance permits nominal 30 FPS jitter and rejects alternate 60 FPS frames.
                if (time >= 0 && timestamp < captureEnd && (videoLast < 0 || time - videoLast >= 26_000_000L)) {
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
                    if (time >= captureEnd) break
                    if (time < origin) {
                        offset++
                        continue
                    }
                    val framesUntilEnd = ((captureEnd - time) * SAMPLE_RATE / 1_000_000_000L).toInt()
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
        val cameraInterrupted = finishCapturedGpuNote(
            hasTimestampedVideo = videoFirst >= 0,
            hasTimestampedAudio = audioFirst >= 0 && audioEnd > audioFirst,
            cameraLoss = cameraLoss,
            cancelled = cancelled,
            // Capture loss recorded during bounded EOS and atomically fence the subsequent
            // CameraX unbind/normal return before finalization can be treated as ordinary send.
            sealCameraProducer = preview::beginIntentionalClose,
        ) { finish(mux, video, audio, audioEnd / 1000L, cancelled) }
        return GpuCaptureTiming(frames, dropped, audioFirst - videoFirst, mic.clockDriftNs,
            audioEnd - videoLast - 1_000_000_000L / FPS, cameraInterrupted)
    }

    private fun finish(
        mux: GpuMp4Writer, video: MediaCodec, audio: MediaCodec, audioEndUs: Long,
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
        mux: GpuMp4Writer,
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
        if (cancelled()) throw CancellationException("GPU video note take cancelled")
    }

}

internal data class GpuCaptureTiming(
    val videoFrames: Int,
    val discardedFrames: Int,
    val audioStartOffsetNs: Long,
    val audioClockDriftNs: Long,
    val audioEndOffsetNs: Long,
    val cameraInterrupted: Boolean = false,
)

/**
 * Explicit CameraX loss may preserve already captured AVC/AAC, but it never skips EOS, mask or
 * minimum-duration validation. User/lifecycle cancellation wins; codec/mux errors are not recoverable.
 */
internal fun finishCapturedGpuNote(
    hasTimestampedVideo: Boolean,
    hasTimestampedAudio: Boolean,
    cameraLoss: Exception?,
    cancelled: () -> Boolean,
    sealCameraProducer: () -> Exception? = { null },
    finalize: () -> Unit,
): Boolean {
    if (cancelled()) throw CancellationException("GPU video note take cancelled")
    if (!hasTimestampedVideo || !hasTimestampedAudio) {
        throw cameraLoss ?: IllegalStateException("Preview or microphone produced no timestamped data")
    }
    finalize()
    val sealedLoss = sealCameraProducer()
    if (cancelled()) throw CancellationException("GPU video note take cancelled")
    return cameraLoss != null || sealedLoss != null
}

private class GpuMp4Writer(output: File, video: MediaCodec, audio: MediaCodec) : AutoCloseable {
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
