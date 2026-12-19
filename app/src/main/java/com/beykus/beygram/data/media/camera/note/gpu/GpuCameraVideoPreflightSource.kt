package com.beykus.beygram.data.media.camera.note.gpu

import android.content.Context
import android.os.SystemClock
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.lifecycle.LifecycleOwner
import com.beykus.beygram.data.media.GpuVideoNoteFormat

/** CameraX + OES + masked pbuffer probe held as a lease for the eventual recording session. */
internal class GpuCameraVideoPreflightSource(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val facing: Int
) : GpuCameraPreflightSource {
    internal var maskedSurface: GpuMaskedSurface? = null
        private set
    internal var input: GpuCameraTexture? = null
        private set
    internal var preview: GpuCameraPreviewSource? = null
        private set
    private var closed = false

    override fun bind(deadlineElapsedRealtimeMs: Long, onUsableFrame: () -> Unit, onSurfaceLost: () -> Unit) {
        check(facing == CameraSelector.LENS_FACING_FRONT || facing == CameraSelector.LENS_FACING_BACK)
        checkBeforeDeadline(deadlineElapsedRealtimeMs)
        maskedSurface = GpuMaskedSurface(null, GpuVideoNoteFormat.SIDE).also { it.initialize() }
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
        preview?.observedProducerLoss()?.let { throw it }
        val geometry = preview?.geometry?.get() ?: return false
        val timestampNs = input?.nextTimestamp() ?: return false
        val nowNs = SystemClock.elapsedRealtimeNanos()
        check(timestampNs in (nowNs - 1_000_000_000L)..(nowNs + 50_000_000L)) {
            "First CameraX frame has an invalid timestamp"
        }
        checkBeforeDeadline(deadlineElapsedRealtimeMs)
        checkNotNull(maskedSurface).drawCamera(checkNotNull(input), geometry, timestampNs)
        preview?.observedProducerLoss()?.let { throw it }
        return true
    }

    internal fun attachEncoderSurface(surface: Surface) {
        check(!closed) { "Prepared GPU camera lease is already closed" }
        checkNotNull(maskedSurface).attachEncoderSurface(surface)
    }

    internal fun attachPreviewSurface(surface: Surface, width: Int, height: Int, generation: Long): Boolean {
        check(!closed) { "Prepared GPU camera lease is already closed" }
        return checkNotNull(maskedSurface).attachPreviewSurface(surface, width, height, generation)
    }

    internal fun releasePreviewSurface(generation: Long): Boolean {
        if (closed) return false
        return checkNotNull(maskedSurface).releasePreviewSurface(generation)
    }

    override fun close() {
        if (closed) return
        closed = true
        var restoreInterrupt = Thread.interrupted()
        var failure: Throwable? = null
        fun release(action: () -> Unit) {
            try { action() } catch (problem: Throwable) {
                if (problem is InterruptedException) restoreInterrupt = true
                if (failure == null) failure = problem
            }
        }
        try {
            release { preview?.close() }
            preview = null
            release { input?.close() }
            input = null
            release { maskedSurface?.close() }
            maskedSurface = null
            failure?.let { throw IllegalStateException("Could not release GPU camera preflight resources", it) }
        } finally {
            restoreInterrupt = Thread.interrupted() || restoreInterrupt
            if (restoreInterrupt) Thread.currentThread().interrupt()
        }
    }

    private fun checkBeforeDeadline(deadlineElapsedRealtimeMs: Long) {
        check(SystemClock.elapsedRealtime() < deadlineElapsedRealtimeMs) {
            "Timed out binding or waiting for the first usable GPU camera frame"
        }
    }
}
