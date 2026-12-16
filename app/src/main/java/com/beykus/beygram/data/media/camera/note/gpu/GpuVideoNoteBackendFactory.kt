package com.beykus.beygram.data.media.camera.note.gpu

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.Looper
import android.view.Surface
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Camera/permission/codec preflight for the only production tuple currently implemented. */
internal class GpuVideoNoteBackendFactory(
    context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val lifecycleRegistration: GpuVideoNoteLifecycleRegistration? = null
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
        val parent = checkNotNull(request.output.parentFile)
        check(parent.canonicalPath.startsWith(appContext.noBackupFilesDir.canonicalPath + File.separator)) {
            "GPU source clips must stay in app-private no-backup storage"
        }
        check(parent.mkdirs() || parent.isDirectory) { "Cannot create private GPU recording directory" }
        val registration = checkNotNull(lifecycleRegistration) { "GPU lifecycle registration is required" }
        val session = GpuVideoNoteCaptureSession(appContext, lifecycleOwner, registration, request.output, camera, GPU_VIDEO_NOTE_MAX_CAPTURE_MS)
        // Refuse to start another GPU take while the previous one has not proven that CameraX, GL
        // and codec resources are gone. The process-wide camera lease also stays held in that case.
        // The fence keeps the session's release latch only, never the session itself.
        if (!gpuTakeAdmissionFence.track(session.resourcesReleased)) {
            session.close()
            throw IllegalStateException("A previous GPU take has not released its camera resources")
        }
        try {
            registration.attach(session)
            // Keep CameraX and its GL context on the session's capture worker. The dispatcher
            // commits GPU only after this call completes with a transferable ready lease.
            session.prepareCamera()
            return session
        } catch (failure: Exception) {
            session.close()
            throw failure
        }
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
    private val lifecycleRegistration: GpuVideoNoteLifecycleRegistration,
    private val output: File,
    private val facing: Int,
    private val maxDurationMs: Long
) : VideoNoteBackendSession, GpuVideoNotePreviewOutput, GpuCaptureTimingSource {
    override val kind = VideoNoteBackendKind.GpuSinglePass
    private val stopRequested = AtomicBoolean()
    private val cancelled = AtomicBoolean()
    private val worker = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "gpu-video-note").apply { isDaemon = true } }
    private var preparedCamera: GpuCameraPreflightResult.Ready? = null
    private var preparation: Future<*>? = null
    private var capture: Future<VideoNoteCaptureResult>? = null
    private var latestPreviewGeneration = Long.MIN_VALUE
    private var previewAttached = false
    private var terminal = false
    private val captureTaskStarted = AtomicBoolean()
    /** Guarded by this session's monitor together with [preparation]. */
    private var preparationTaskStarted = false
    /** The fence retains only this plain JDK latch, never the capture session. */
    private val resourceRelease = GpuResourceReleaseSignal()
    val resourcesReleased: CountDownLatch get() = resourceRelease.latch
    @Volatile private var completedCaptureTiming: GpuCaptureTiming? = null
    override val captureTiming: GpuCaptureTiming? get() = completedCaptureTiming
    override val captureTerminated: Boolean get() = synchronized(this) { capture?.isDone == true }
    @Volatile override var captureOriginNs: Long? = null
        private set
    @Volatile override var captureFailedBeforeOrigin: Boolean = false
        private set

    fun prepareCamera() {
        // Publish the Future while holding the same monitor the worker must acquire before
        // entering preflight. close()/cancel() can therefore never observe a started task
        // with a null preparation handle.
        val ready = GpuPreparationTaskPublisher.submit(
            executor = worker,
            monitor = this,
            beforeSubmit = { check(!terminal) { "GPU note session was cancelled during preparation" } },
            task = {
                val mayPrepare = synchronized(this) {
                    if (terminal) false else {
                        preparationTaskStarted = true
                        true
                    }
                }
                if (!mayPrepare) {
                    resourceRelease.confirmNoResources()
                    return@submit
                }
                try {
                    val lease = GpuVideoNoteWriter.preflightCamera(
                        context, lifecycleOwner, facing,
                        onNoResources = resourceRelease::confirmNoResources
                    )
                    val closeLease = synchronized(this) {
                        if (terminal) true else {
                            preparedCamera = lease
                            false
                        }
                    }
                    if (closeLease) resourceRelease.closeAndConfirm { lease.close() }
                } finally {
                    // For a successful preparation the lease is now stored in preparedCamera;
                    // for a terminal one it was closed above. Exceptions leave the release
                    // latch fail-closed, even though this completed Future can be discarded.
                    synchronized(this) { preparation = null }
                }
            },
            publish = { preparation = it }
        )
        try {
            ready.get(PREFLIGHT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            synchronized(this) {
                preparation = null
                check(!terminal && preparedCamera != null) { "GPU note session was cancelled during preparation" }
            }
        } catch (failure: Exception) {
            val (lease, preparationHadStarted) = synchronized(this) {
                preparation = null
                terminal = true
                preparedCamera.also { preparedCamera = null } to preparationTaskStarted
            }
            ready.cancel(true)
            if (!preparationHadStarted) resourceRelease.confirmNoResources()
            if (lease != null) {
                runCatching {
                    worker.submit { resourceRelease.closeAndConfirm { lease.close() } }
                        .get(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                }
            }
            if (!runCatching { resourcesReleased.await(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.getOrDefault(false)) {
                lifecycleRegistration.release(this)
                worker.shutdownNow()
                throw GpuResourceReleaseTimeoutException(failure)
            }
            lifecycleRegistration.release(this)
            worker.shutdownNow()
            val cause = (failure as? ExecutionException)?.cause ?: failure
            if (cause is InterruptedException) Thread.currentThread().interrupt()
            throw cause
        }
    }

    override fun start() {
        synchronized(this) {
            check(capture == null && !terminal) { "GPU note session can start only once" }
            val lease = checkNotNull(preparedCamera) { "GPU camera preflight is not ready" }
            preparedCamera = null
            val camera = checkNotNull(lease.transferSource() as? GpuCameraVideoPreflightSource) {
                "GPU preflight returned an incompatible camera source"
            }
            capture = worker.submit<VideoNoteCaptureResult> {
                captureTaskStarted.set(true)
                try {
                    completedCaptureTiming = GpuVideoNoteWriter.recordPrepared(output, camera, maxDurationMs,
                        cancelled = { cancelled.get() }, stopRequested = { stopRequested.get() },
                        onCaptureOrigin = { captureOriginNs = it })
                    resourceRelease.closeAndConfirm { camera.close() }
                    if (completedCaptureTiming?.cameraInterrupted == true) {
                        verifyGpuInterruptedTrackSpans(output)
                    }
                    runBlocking { VideoNoteProcessor(context).inspectGpuOutput(output) }
                } catch (failure: Exception) {
                    if (captureOriginNs == null) captureFailedBeforeOrigin = true
                    output.delete()
                    throw failure
                } finally {
                    resourceRelease.closeAndConfirm { camera.close() }
                }
            }
        }
    }

    override fun attachPreviewSurface(
        surface: Surface,
        width: Int,
        height: Int,
        generation: Long
    ): Future<Boolean>? = synchronized(this) {
        if (terminal || generation <= latestPreviewGeneration) return null
        if (capture != null) {
            cancelForPreviewLifecycleChangeLocked()
            return null
        }
        val camera = preparedCamera?.sourceForPreview() as? GpuCameraVideoPreflightSource
            ?: return null
        val task = runCatching { worker.submit<Boolean> { camera.attachPreviewSurface(surface, width, height, generation) } }
            .getOrNull() ?: return null
        latestPreviewGeneration = generation
        previewAttached = true
        task
    }

    override fun releasePreviewSurface(generation: Long): Future<Boolean>? = synchronized(this) {
        if (terminal) return CaptureCleanupFuture(resourcesReleased)
        if (!previewAttached || generation != latestPreviewGeneration) return null
        previewAttached = false
        val running = capture
        if (running != null) {
            // The UI output is being destroyed while the GL worker may be drawing it. Cancel the
            // session on that worker so it closes the preview and encoder surfaces in one owner.
            cancelForPreviewLifecycleChangeLocked()
            return CaptureCleanupFuture(resourcesReleased)
        }
        val camera = preparedCamera?.sourceForPreview() as? GpuCameraVideoPreflightSource
            ?: return null
        runCatching { worker.submit<Boolean> { camera.releasePreviewSurface(generation) } }.getOrNull()
    }

    private fun cancelForPreviewLifecycleChangeLocked() {
        terminal = true
        cancelled.set(true)
        stopRequested.set(true)
        if (captureTaskStarted.get()) {
            capture?.cancel(true)
            worker.shutdownNow()
        } else {
            // Do not cancel a queued capture Future: it owns the transferred lease and must run
            // its early cancellation check and finally block to release the prepared camera.
            worker.shutdown()
        }
        output.delete()
        lifecycleRegistration.release(this)
    }

    override fun stop(): VideoNoteCaptureResult {
        check(Looper.myLooper() != Looper.getMainLooper()) { "GPU finalize must run off the main thread" }
        val (activeTake, preparationState) = synchronized(this) {
            check(!terminal) { "GPU note session is already terminal" }
            stopRequested.set(true)
            val activeCapture = capture
            if (activeCapture == null) {
                terminal = true
                cancelled.set(true)
                val pendingLease = preparedCamera
                preparedCamera = null
                (null to pendingLease) to (preparation to preparationTaskStarted)
            } else (activeCapture to null) to (null to false)
        }
        val (running, lease) = activeTake
        val (pendingPreparation, preparationHadStarted) = preparationState
        if (running == null) {
            output.delete()
            if (lease != null) {
                runCatching {
                    worker.submit { resourceRelease.closeAndConfirm { lease.close() } }
                        .get(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                }
            } else if (preparationHadStarted) {
                pendingPreparation?.cancel(true)
            } else {
                resourceRelease.confirmNoResources()
            }
            if (!runCatching { resourcesReleased.await(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.getOrDefault(false)) {
                worker.shutdownNow()
                throw GpuResourceReleaseTimeoutException()
            }
            lifecycleRegistration.release(this)
            worker.shutdownNow()
            error("GPU note was stopped before capture started")
        }
        var completed = false
        return try {
            val result = running.get(FINALIZE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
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
            synchronized(this) { terminal = true }
            lifecycleRegistration.release(this)
            if (completed) worker.shutdown() else {
                worker.shutdownNow()
                runCatching { resourcesReleased.await(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            }
        }
    }

    override fun cancel() {
        check(Looper.myLooper() != Looper.getMainLooper()) { "GPU cancellation must run off the main thread" }
        val state = synchronized(this) {
            if (terminal) return@synchronized null
            terminal = true
            cancelled.set(true)
            stopRequested.set(true)
            val pendingLease = preparedCamera
            preparedCamera = null
            Triple(capture, pendingLease, preparation to preparationTaskStarted)
        }
        if (state == null) {
            if (!resourcesReleased.await(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) throw GpuResourceReleaseTimeoutException()
            output.delete()
            return
        }
        val (running, lease, preparationState) = state
        val (pendingPreparation, preparationHadStarted) = preparationState
        if (lease != null) {
            runCatching {
                worker.submit { resourceRelease.closeAndConfirm { lease.close() } }
                    .get(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
        }
        if (running != null) runCatching { running.get(FINALIZE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        else if (lease == null && preparationHadStarted) pendingPreparation?.cancel(true)
        else if (lease == null) resourceRelease.confirmNoResources()
        if (!runCatching { resourcesReleased.await(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.getOrDefault(false)) {
            throw GpuResourceReleaseTimeoutException()
        }
        output.delete()
        lifecycleRegistration.release(this)
        worker.shutdownNow()
    }

    override fun close() {
        synchronized(this) {
            if (terminal) return
            terminal = true
            cancelled.set(true)
            stopRequested.set(true)
            // A completed/cleared Future does not prove that a started preflight released its
            // CameraX resources; only the release signal or a never-started task does.
            val wasPreparing = preparationTaskStarted
            preparation?.cancel(true)
            preparation = null
            val lease = preparedCamera
            preparedCamera = null
            val running = capture
            if (lease != null && running == null) {
                worker.execute {
                    try { resourceRelease.closeAndConfirm { lease.close() } } finally { worker.shutdown() }
                }
                worker.shutdown()
            } else {
                if (running != null && captureTaskStarted.get()) {
                    running.cancel(true)
                    worker.shutdownNow()
                } else {
                    // If cancellation races the queued capture task, let it run its early cancel
                    // check and finally-close the already-transferred camera lease.
                    worker.shutdown()
                }
                if (running == null && lease == null && !wasPreparing) resourceRelease.confirmNoResources()
            }
        }
        output.delete()
        lifecycleRegistration.release(this)
    }

    private companion object {
        const val PREFLIGHT_TIMEOUT_SECONDS = 15L
        const val CLOSE_TIMEOUT_SECONDS = 10L
        const val FINALIZE_TIMEOUT_SECONDS = 40L
    }
}

internal class GpuResourceReleaseTimeoutException(cause: Throwable? = null) :
    IllegalStateException("GPU resources did not release; legacy fallback is unsafe", cause)

/** Wait handle for UI-owned SurfaceTexture cleanup without blocking its lifecycle callback. */
private class CaptureCleanupFuture(private val released: CountDownLatch) : Future<Boolean> {
    override fun cancel(mayInterruptIfRunning: Boolean) = false
    override fun isCancelled() = false
    override fun isDone() = released.count == 0L
    override fun get(): Boolean {
        released.await()
        return true
    }
    override fun get(timeout: Long, unit: TimeUnit): Boolean {
        if (!released.await(timeout, unit)) throw TimeoutException("GPU capture resources were not released in time")
        return true
    }
}
