package com.beykus.beygram.data.media.camera.note.gpu

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecList
import android.os.SystemClock
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.lifecycle.LifecycleOwner
import com.beykus.beygram.data.media.GpuVideoNoteFormat

/** CameraX + OES + masked encoder probe used before the dispatcher can select the GPU backend. */
internal class GpuCameraVideoPreflightSource(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val facing: Int
) : GpuCameraPreflightSource {
    private var encoder: MediaCodec? = null
    private var encoderSurface: Surface? = null
    private var maskedSurface: GpuMaskedSurface? = null
    private var input: GpuCameraTexture? = null
    private var preview: GpuCameraPreviewSource? = null
    private var closed = false

    override fun bind(deadlineElapsedRealtimeMs: Long, onUsableFrame: () -> Unit, onSurfaceLost: () -> Unit) {
        check(facing == CameraSelector.LENS_FACING_FRONT || facing == CameraSelector.LENS_FACING_BACK)
        checkBeforeDeadline(deadlineElapsedRealtimeMs)
        val format = GpuVideoNoteFormat.videoFormat()
        val codecName = checkNotNull(MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format)) {
            "No square AVC surface encoder"
        }
        encoder = MediaCodec.createByCodecName(codecName)
        checkNotNull(encoder).let { codec ->
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoderSurface = codec.createInputSurface()
            codec.start()
        }
        maskedSurface = GpuMaskedSurface(checkNotNull(encoderSurface), GpuVideoNoteFormat.SIDE).also { it.initialize() }
        input = checkNotNull(maskedSurface).cameraInput()
        preview = GpuCameraPreviewSource(
            context,
            lifecycleOwner,
            checkNotNull(input),
            facing,
            Surface.ROTATION_0,
            deadlineElapsedRealtimeMs,
            onSurfaceLost
        )
        checkNotNull(preview).open()
        checkBeforeDeadline(deadlineElapsedRealtimeMs)
    }

    override fun hasUsableFrame(deadlineElapsedRealtimeMs: Long): Boolean {
        checkBeforeDeadline(deadlineElapsedRealtimeMs)
        preview?.failure?.get()?.let { throw it }
        val geometry = preview?.geometry?.get() ?: return false
        val timestampNs = input?.nextTimestamp() ?: return false
        val nowNs = SystemClock.elapsedRealtimeNanos()
        check(timestampNs in (nowNs - 1_000_000_000L)..(nowNs + 50_000_000L)) {
            "First CameraX frame has an invalid timestamp"
        }
        checkBeforeDeadline(deadlineElapsedRealtimeMs)
        checkNotNull(maskedSurface).drawCamera(checkNotNull(input), geometry, timestampNs)
        preview?.failure?.get()?.let { throw it }
        return true
    }

    override fun close() {
        if (closed) return
        closed = true
        var failure: Throwable? = null
        fun release(action: () -> Unit) {
            try { action() } catch (problem: Throwable) { if (failure == null) failure = problem }
        }
        release { preview?.close() }
        preview = null
        release { input?.close() }
        input = null
        release { maskedSurface?.close() }
        maskedSurface = null
        release { encoderSurface?.release() }
        encoderSurface = null
        release {
            encoder?.let { codec ->
                runCatching { codec.stop() }
                codec.release()
            }
        }
        encoder = null
        failure?.let { throw IllegalStateException("Could not release GPU camera preflight resources", it) }
    }

    private fun checkBeforeDeadline(deadlineElapsedRealtimeMs: Long) {
        check(SystemClock.elapsedRealtime() < deadlineElapsedRealtimeMs) {
            "Timed out binding or waiting for the first usable GPU camera frame"
        }
    }
}
