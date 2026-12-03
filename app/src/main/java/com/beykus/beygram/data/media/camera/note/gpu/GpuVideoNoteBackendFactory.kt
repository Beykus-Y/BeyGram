package com.beykus.beygram.data.media.camera.note.gpu

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.Looper
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.beykus.beygram.data.media.GpuVideoNoteAvailability
import com.beykus.beygram.data.media.GpuVideoNoteCodecSurvey
import com.beykus.beygram.data.media.VideoNoteBackendFactory
import com.beykus.beygram.data.media.VideoNoteBackendKind
import com.beykus.beygram.data.media.VideoNoteBackendSession
import com.beykus.beygram.data.media.VideoNoteCaptureRequest
import com.beykus.beygram.data.media.VideoNoteCaptureResult
import com.beykus.beygram.data.media.VideoQualityPreset
import com.beykus.beygram.data.media.VideoNoteProcessor
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Camera/permission/codec preflight for the only production tuple currently implemented. */
internal class GpuVideoNoteBackendFactory(
    context: Context,
    private val lifecycleOwner: LifecycleOwner
) : VideoNoteBackendFactory {
    private val appContext = context.applicationContext

    fun availability(request: VideoNoteCaptureRequest): GpuVideoNoteAvailability {
        check(Looper.myLooper() != Looper.getMainLooper()) { "GPU capability inspection must run off the main thread" }
        return runCatching {
            preflight(request, configureMediaStack = false)
        }.fold(
            onSuccess = { GpuVideoNoteAvailability(true) },
            onFailure = { GpuVideoNoteAvailability(false, it.message ?: it.javaClass.simpleName) }
        )
    }

    override fun prepare(request: VideoNoteCaptureRequest): VideoNoteBackendSession {
        check(Looper.myLooper() != Looper.getMainLooper()) { "GPU session preparation must run off the main thread" }
        val camera = preflight(request, configureMediaStack = true)
        // Do not let the dispatcher commit GPU until CameraX has bound and one masked frame has
        // reached the AVC surface. Failure returns through dispatcher preparation to legacy.
        GpuVideoNoteWriter.preflightCamera(appContext, lifecycleOwner, camera)
        val parent = checkNotNull(request.output.parentFile)
        check(parent.canonicalPath.startsWith(appContext.noBackupFilesDir.canonicalPath + File.separator)) {
            "GPU source clips must stay in app-private no-backup storage"
        }
        check(parent.mkdirs() || parent.isDirectory) { "Cannot create private GPU recording directory" }
        return GpuVideoNoteCaptureSession(appContext, lifecycleOwner, request.output, camera, MAX_CAPTURE_MS)
    }

    /** Codec support alone is insufficient: include permissions, exact profile, camera and timebase. */
    private fun preflight(request: VideoNoteCaptureRequest, configureMediaStack: Boolean): Int {
        check(request.settings.gpuVideoNotesEnabled) { "GPU video note opt-in is off" }
        check(request.settings.preset == VideoQualityPreset.High) { "GPU recording currently supports the High 480 profile only" }
        check(!request.settings.longRecordingEnabled) { "GPU long recording is not enabled yet" }
        check(ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            "Camera permission is required for the GPU experiment"
        }
        check(ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            "Microphone permission is required for AVC/AAC GPU notes"
        }
        val encoder = GpuVideoNoteCodecSurvey.encoderCapability()
        check(encoder.tupleSupported) { encoder.reason ?: "AVC/AAC encoder tuple is unsupported" }
        if (configureMediaStack) GpuVideoNoteWriter.preflight()

        val provider = ProcessCameraProvider.getInstance(appContext).get(CAMERA_PROVIDER_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        val front = CameraSelector.DEFAULT_FRONT_CAMERA
        val back = CameraSelector.DEFAULT_BACK_CAMERA
        val selector = when {
            provider.hasCamera(front) -> front
            provider.hasCamera(back) -> back
            else -> error("No front or rear camera is available")
        }
        val cameraInfo = provider.getCameraInfo(selector)
        val timestampSource = Camera2CameraInfo.from(cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
        check(timestampSource == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME) {
            "Camera timestamp source is not comparable to the audio BOOTTIME clock"
        }
        return if (selector == front) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
    }

    private companion object {
        const val MAX_CAPTURE_MS = 15_000L
        const val CAMERA_PROVIDER_TIMEOUT_SECONDS = 10L
    }
}

/**
 * All CameraX/AudioRecord/GL/codec/muxer work runs on one private worker. Call stop/cancel from
 * an IO coroutine because they wait for the bounded codec EOS drain.
 */
private class GpuVideoNoteCaptureSession(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val output: File,
    private val facing: Int,
    private val maxDurationMs: Long
) : VideoNoteBackendSession {
    override val kind = VideoNoteBackendKind.GpuSinglePass
    private val stopRequested = AtomicBoolean()
    private val cancelled = AtomicBoolean()
    private val worker = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "gpu-video-note").apply { isDaemon = true } }
    private var capture: Future<VideoNoteCaptureResult>? = null
    private var terminal = false

    @Synchronized
    override fun start() {
        check(capture == null && !terminal) { "GPU note session can start only once" }
        capture = worker.submit<VideoNoteCaptureResult> {
            GpuVideoNoteWriter.record(output, context, lifecycleOwner, facing, maxDurationMs,
                cancelled = { cancelled.get() }, stopRequested = { stopRequested.get() })
            runBlocking { VideoNoteProcessor(context).inspectGpuOutput(output) }
        }
    }

    @Synchronized
    override fun stop(): VideoNoteCaptureResult {
        check(Looper.myLooper() != Looper.getMainLooper()) { "GPU finalize must run off the main thread" }
        check(!terminal) { "GPU note session is already terminal" }
        val running = checkNotNull(capture) { "GPU note session has not started" }
        stopRequested.set(true)
        var completed = false
        return try {
            val result =
            running.get(FINALIZE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            completed = true
            result
        } catch (failure: ExecutionException) {
            cancelled.set(true)
            running.cancel(true)
            output.delete()
            throw (failure.cause ?: failure)
        } catch (failure: Exception) {
            cancelled.set(true)
            running.cancel(true)
            output.delete()
            throw failure
        } finally {
            terminal = true
            if (completed) worker.shutdown() else worker.shutdownNow()
        }
    }

    @Synchronized
    override fun cancel() {
        check(Looper.myLooper() != Looper.getMainLooper()) { "GPU cancellation must run off the main thread" }
        if (terminal) return
        terminal = true
        cancelled.set(true)
        stopRequested.set(true)
        capture?.let { running ->
            try { running.get(FINALIZE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            catch (_: Exception) { output.delete() }
        }
        output.delete()
        worker.shutdownNow()
    }

    override fun close() {
        synchronized(this) {
            if (terminal) return
            terminal = true
            cancelled.set(true)
            stopRequested.set(true)
            capture?.cancel(true)
            worker.shutdownNow()
        }
    }

    private companion object {
        const val FINALIZE_TIMEOUT_SECONDS = 40L
    }
}
