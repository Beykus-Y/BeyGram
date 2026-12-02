package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.camera.core.SessionConfig
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionSessionConfig
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.beykus.beygram.R
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.data.media.CameraTakeOutcome
import com.beykus.beygram.data.media.cameraCaptureFileName
import com.beykus.beygram.data.media.cameraRemainingSeconds
import com.beykus.beygram.data.media.cameraVideoLimitSeconds
import com.beykus.beygram.data.media.cameraZoomTarget
import com.beykus.beygram.data.media.camera.CAMERA_VIDEO_FREE_RESERVE_BYTES
import com.beykus.beygram.data.media.camera.CameraCapabilities
import com.beykus.beygram.data.media.camera.CameraVideoBudget
import com.beykus.beygram.data.media.camera.cameraRecordedVideoOutcome
import com.beykus.beygram.data.media.camera.estimateCameraVideoBudget
import com.beykus.beygram.data.media.camera.CameraSessionOwner
import com.beykus.beygram.data.media.camera.CameraSessionSupport
import com.beykus.beygram.data.media.camera.CameraUseArbiter
import com.beykus.beygram.data.media.camera.CameraVideoTake
import com.beykus.beygram.data.media.camera.CameraVideoTakeSlot
import com.beykus.beygram.data.media.camera.cameraUseArbiter
import com.beykus.beygram.data.media.camera.selectCameraSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * CameraX owner for regular photo/video capture in the composer.
 *
 * Unlike [VideoNoteRecorder] this never records a square note and never processes the result:
 * it hands a plain cache file to the attachment pipeline, which re-encodes photos and compresses
 * videos through the same path as picked media. Photo and video use cases are bound one at a
 * time because Preview + ImageCapture + VideoCapture is not guaranteed on LIMITED hardware.
 */
@androidx.annotation.OptIn(ExperimentalZeroShutterLag::class)
internal class CameraCaptureController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val scope: CoroutineScope,
    private val onPhoto: (File) -> Unit,
    private val onVideo: (file: File, hasAudio: Boolean) -> Unit,
    private val onError: (String) -> Unit
) : DefaultLifecycleObserver {
    var previewView by mutableStateOf(newPreviewView())
        private set
    private var previewObserver: Observer<PreviewView.StreamState>? = null
    private var requestedAtNs = 0L

    var ready by mutableStateOf(false)
        private set
    var mode by mutableStateOf(CameraCaptureMode.Photo)
        private set
    var frontCamera by mutableStateOf(false)
        private set
    var canSwitchCamera by mutableStateOf(false)
        private set
    var flashAvailable by mutableStateOf(false)
        private set
    var flashEnabled by mutableStateOf(false)
        private set
    var zoomRatio by mutableFloatStateOf(1f)
        private set
    var timerSeconds by mutableIntStateOf(0)
        private set
    var videoLimitSeconds by mutableIntStateOf(60)
        private set
    var videoBudget by mutableStateOf<CameraVideoBudget?>(null)
        private set
    /** Countdown before a photo; 0 while idle. */
    var countdown by mutableIntStateOf(0)
        private set
    var recording by mutableStateOf(false)
        private set
    var startingRecording by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set

    private val executor = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null
    private var extensionsRequested = false
    private val extensionModes = mutableMapOf<Boolean, List<CameraPhotoMode>>()
    private val rejectedPhotoModes = mutableSetOf<Pair<Boolean, CameraPhotoMode>>()
    private var supportsZsl = false
    var photoModes by mutableStateOf(listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail))
        private set
    var photoMode by mutableStateOf(CameraPhotoMode.Standard)
        private set

    private val session = CameraSessionOwner()
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var started = false
    private var disposed = false
    private var closing = false
    private var lease: CameraUseArbiter.Lease? = null
    var photoBusy by mutableStateOf(false)
        private set
    private var clockJob: Job? = null
    private var countdownJob: Job? = null
    private var activeRecording: Recording? = null
    private val videoTakes = CameraVideoTakeSlot()
    private val activeTake get() = videoTakes.active
    private var takeStartedAt = 0L
    private var boundMode: CameraCaptureMode? = null
    private val lifecycleObserver = this

    init {
        cleanupStaleCaptures()
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
    }

    fun start() {
        if (started || disposed) return
        started = true
        requestedAtNs = SystemClock.elapsedRealtimeNanos()
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            val cameraProvider = runCatching { future.get() }.getOrElse {
                ready = false
                onError(context.getString(R.string.camera_error_open))
                return@addListener
            }
            provider = cameraProvider
            canSwitchCamera = runCatching {
                cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) &&
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
            }.getOrDefault(false)
            // The PreviewView needs one layout pass before its display rotation is known.
            previewView.post { if (!disposed) bindCurrentMode() }
        }, executor)
    }

    fun selectMode(value: CameraCaptureMode) {
        if (recording || startingRecording || countdown > 0 || photoBusy || value == mode) return
        if (value != mode) {
            camcorderTorchOff()
            flashEnabled = false
        }
        mode = value
        if (started) bindCurrentMode()
    }

    fun selectPhotoMode(value: CameraPhotoMode) {
        if (mode != CameraCaptureMode.Photo || !ready || photoBusy ||
            countdown > 0 || value !in photoModes || value == photoMode) return
        photoMode = value
        boundMode = null
        bindCurrentMode()
    }

    fun cancelPhoto() {
        if (mode != CameraCaptureMode.Photo || !photoBusy || disposed || closing) return
        // Discard the callback and its cache file using the existing session generation.
        boundMode = null
        bindCurrentMode()
    }

    private fun refreshPhotoModes() {
        if (mode != CameraCaptureMode.Photo || disposed || closing) return
        val available = buildList {
            add(CameraPhotoMode.Standard)
            add(CameraPhotoMode.Detail)
            if (supportsZsl && !flashEnabled) add(CameraPhotoMode.Instant)
            addAll(extensionModes[frontCamera].orEmpty())
        }
        photoModes = available.filter { (frontCamera to it) !in rejectedPhotoModes }
    }

    private fun discoverPhotoModes() {
        if (mode != CameraCaptureMode.Photo || disposed || closing) return
        val cameraProvider = provider ?: return
        val manager = extensions
        if (manager == null) {
            if (extensionsRequested) return
            extensionsRequested = true
            val future = runCatching { ExtensionsManager.getInstanceAsync(context.applicationContext, cameraProvider) }
                .getOrNull() ?: return
            future.addListener({
                if (disposed || closing) return@addListener
                extensions = runCatching { future.get() }.getOrNull()
                if (extensions != null) discoverPhotoModes()
            }, executor)
            return
        }
        extensionModes.getOrPut(frontCamera) {
            val selector = if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            CameraPhotoMode.entries.filter { option ->
                option.extension?.let { extension ->
                    runCatching { manager.isExtensionAvailable(selector, extension) }.getOrDefault(false)
                } == true
            }
        }
        refreshPhotoModes()
    }

    fun nextTimer() {
        timerSeconds = when (timerSeconds) {
            0 -> 3
            3 -> 10
            else -> 0
        }
    }

    fun setVideoLimit(seconds: Int) {
        if (recording || startingRecording) return
        videoLimitSeconds = cameraVideoLimitSeconds(seconds)
    }

    fun toggleFlash() {
        if (photoBusy) return
        if (!flashAvailable) {
            onError(context.getString(R.string.camera_flash_unavailable))
            return
        }
        flashEnabled = !flashEnabled
        if (mode == CameraCaptureMode.Photo) {
            if (flashEnabled && photoMode == CameraPhotoMode.Instant) {
                photoMode = CameraPhotoMode.Standard
                boundMode = null
                bindCurrentMode()
            } else {
                imageCapture?.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                refreshPhotoModes()
            }
        } else {
            runCatching { camera?.cameraControl?.enableTorch(flashEnabled) }
                .onFailure { onError(context.getString(R.string.camera_flash_failed)) }
        }
    }

    fun switchCamera() {
        if (recording || startingRecording || countdown > 0 || photoBusy || !canSwitchCamera) return
        camcorderTorchOff()
        frontCamera = !frontCamera
        photoMode = CameraPhotoMode.Standard
        flashEnabled = false
        // Force a rebind: the mode is unchanged, so the cached bound mode would skip it.
        boundMode = null
        bindCurrentMode()
    }

    fun zoomBy(scale: Float) {
        val bound = camera ?: return
        val state = bound.cameraInfo.zoomState.value
        val target = cameraZoomTarget(zoomRatio, scale, state?.minZoomRatio, state?.maxZoomRatio)
        zoomRatio = target
        bound.cameraControl.setZoomRatio(target)
    }

    /** Shutter in photo mode: starts a countdown or cancels a running one. */
    fun shutter() {
        if (mode == CameraCaptureMode.Video) {
            if (recording || startingRecording) stopRecording() else startRecording()
            return
        }
        if (countdown > 0) {
            cancelCountdown()
            return
        }
        if (photoBusy || !ready) return
        if (timerSeconds > 0) startCountdown() else takePhoto()
    }

    fun close() {
        closing = true
        suspendCapture()
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        close()
        lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
    }

    override fun onPause(owner: LifecycleOwner) = suspendCapture()

    override fun onResume(owner: LifecycleOwner) {
        if (started) bindCurrentMode()
    }

    private fun suspendCapture() {
        cancelCountdown()
        stopRecording(discard = true)
        camcorderTorchOff()
        if (mode == CameraCaptureMode.Video) flashEnabled = false
        closeBinding()
    }

    private fun forgetPreviewObserver() {
        previewObserver?.let { previewView.previewStreamState.removeObserver(it) }
        previewObserver = null
    }

    private fun closeBinding() {
        ready = false
        photoBusy = false
        boundMode = null
        forgetPreviewObserver()
        camera = null
        imageCapture = null
        videoCapture = null
        val detached = runCatching { session.close() }.isSuccess
        if (!detached) Log.w("BGCamera", "attachment_unbind_failed")
        releaseIfSafe()
    }

    private fun releaseIfSafe() {
        if (activeTake != null) return
        val held = lease ?: return
        if (!session.hasBinding) {
            lease = null
            held.release()
        } else if (closing) {
            held.retainUntilClean { session.close() }
        }
    }

    private fun bindCurrentMode() {
        if (closing || disposed || activeTake != null ||
            !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val cameraProvider = provider ?: return
        if (!granted(Manifest.permission.CAMERA)) {
            closeBinding()
            onError(context.getString(R.string.camera_permission_denied))
            return
        }
        if (boundMode == mode && camera != null) return
        if (lease == null) {
            lease = cameraUseArbiter.tryAcquire()
            if (lease == null) {
                onError(context.getString(R.string.camera_error_open))
                return
            }
        }
        ready = false
        photoBusy = false
        forgetPreviewObserver()
        val rotation = previewView.display?.rotation ?: Surface.ROTATION_0
        val requestAt = requestedAtNs.takeIf { it > 0 } ?: SystemClock.elapsedRealtimeNanos()
        requestedAtNs = 0
        try {
            val requestedPhoto = photoMode.takeIf { mode == CameraCaptureMode.Photo }
            val candidates = sequence {
                if (requestedPhoto != null && requestedPhoto != CameraPhotoMode.Standard &&
                    requestedPhoto in photoModes && (frontCamera to requestedPhoto) !in rejectedPhotoModes) {
                    yield(createCandidate(frontCamera, rotation, requestedPhoto))
                }
                yield(createCandidate(frontCamera, rotation))
                yield(createCandidate(!frontCamera, rotation))
            }
            val pairing = selectCameraSession(
                candidates = candidates,
                supported = { candidate ->
                    CameraCapabilities.sessionSupport(candidate.config) {
                        cameraProvider.getCameraInfo(candidate.selector)
                    }
                },
                allowUnknown = { candidate -> candidate.photoMode in listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail) },
            ) { candidate, support ->
                try {
                    val bound = bindCandidate(cameraProvider, candidate, support)
                    candidate to bound
                } catch (_: IllegalArgumentException) {
                    null
                }
            } ?: error("No compatible camera session")
            val (candidate, bound) = pairing
            if (requestedPhoto != null && requestedPhoto != candidate.photoMode) {
                rejectedPhotoModes.add(frontCamera to requestedPhoto)
                onError(context.getString(R.string.camera_photo_mode_unavailable))
            }
            frontCamera = candidate.front
            if (mode == CameraCaptureMode.Photo) photoMode = candidate.photoMode
            imageCapture = candidate.photo
            videoCapture = candidate.video
            boundMode = mode
            camera = bound
            supportsZsl = mode == CameraCaptureMode.Photo && bound.cameraInfo.isZslSupported
            refreshPhotoModes()
            flashAvailable = bound.cameraInfo.hasFlashUnit()
            zoomRatio = 1f
            runCatching { bound.cameraControl.setZoomRatio(1f) }
            watchPreview(candidate.view, requestAt)
        } catch (_: Exception) {
            closeBinding()
            onError(context.getString(R.string.camera_error_open))
        }
    }

    private class Candidate(
        val front: Boolean,
        val selector: CameraSelector,
        val view: PreviewView,
        val preview: Preview,
        val photo: ImageCapture?,
        val video: VideoCapture<Recorder>?,
        val photoMode: CameraPhotoMode,
        val extensions: ExtensionsManager?
    ) {
        val output = photo ?: checkNotNull(video)
        val config = photoMode.extension?.let { extension ->
            ExtensionSessionConfig(extension, checkNotNull(extensions), preview, output)
        } ?: SessionConfig(preview, output)
    }

    private fun newPreviewView() = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    private fun createCandidate(front: Boolean, rotation: Int, photoMode: CameraPhotoMode = CameraPhotoMode.Standard): Candidate {
        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val view = newPreviewView()
        val preview = Preview.Builder()
            .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
            .setTargetRotation(rotation)
            .build().also { it.setSurfaceProvider(view.surfaceProvider) }
        val photo = if (mode == CameraCaptureMode.Photo) {
            ImageCapture.Builder().setCaptureMode(photoMode.captureMode)
                .setFlashMode(if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                .setTargetRotation(rotation).build()
        } else null
        val video = if (mode == CameraCaptureMode.Video) {
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)))
                .setTargetVideoEncodingBitRate(VIDEO_BITRATE)
                .setRequiredFreeStorageBytes(CAMERA_VIDEO_FREE_RESERVE_BYTES)
                .build()
            VideoCapture.Builder(recorder).setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
                .setTargetRotation(rotation).build()
        } else null
        return Candidate(front, selector, view, preview, photo, video, photoMode, extensions)
    }

    private fun bindCandidate(
        provider: ProcessCameraProvider, candidate: Candidate, support: CameraSessionSupport
    ): Camera = if (support == CameraSessionSupport.Supported) {
        session.bind(unbind = { provider.unbind(candidate.config) }) {
            provider.bindToLifecycle(lifecycleOwner, candidate.selector, candidate.config)
        }
    } else {
        session.bind(unbind = { provider.unbind(candidate.preview, candidate.output) }) {
            provider.bindToLifecycle(lifecycleOwner, candidate.selector, candidate.preview, candidate.output)
        }
    }

    private fun watchPreview(view: PreviewView, requestAtNs: Long) {
        previewView = view
        val generation = session.generation
        var measured = false
        val observer = Observer<PreviewView.StreamState> { state ->
            if (closing || generation != session.generation || previewView !== view) return@Observer
            ready = state == PreviewView.StreamState.STREAMING
            if (ready && !measured) {
                measured = true
                val elapsed = (SystemClock.elapsedRealtimeNanos() - requestAtNs) / 1_000_000L
                Log.i("BGCamera", "attachment_first_frame_ms=$elapsed mode=$mode front=$frontCamera")
                discoverPhotoModes()
            }
        }
        previewObserver = observer
        view.previewStreamState.observe(lifecycleOwner, observer)
    }

    private fun startCountdown() {
        countdown = timerSeconds
        countdownJob?.cancel()
        countdownJob = scope.launch {
            while (countdown > 0) {
                delay(1_000)
                countdown -= 1
            }
            if (!disposed && countdown == 0) takePhoto()
        }
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        countdown = 0
    }

    private fun takePhoto() {
        if (photoBusy || disposed) return
        val capture = imageCapture ?: return
        val file = newCaptureFile(CameraCaptureMode.Photo)
        val generation = session.generation
        photoBusy = true
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, executor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                if (disposed || session.generation != generation) {
                    file.delete()
                    return
                }
                photoBusy = false
                if (file.isFile && file.length() > 0L) onPhoto(file)
                else {
                    file.delete()
                    onError(context.getString(R.string.camera_error_capture))
                }
            }

            override fun onError(exception: ImageCaptureException) {
                file.delete()
                if (disposed || session.generation != generation) return
                photoBusy = false
                onError(context.getString(R.string.camera_error_capture))
            }
        })
    }

    fun refreshVideoBudget(hasAudio: Boolean = granted(Manifest.permission.RECORD_AUDIO)) {
        if (mode == CameraCaptureMode.Video && activeTake == null) {
            videoBudget = estimateCameraVideoBudget(videoLimitSeconds, VIDEO_BITRATE, hasAudio, context.cacheDir.usableSpace)
        }
    }

    private fun startRecording() {
        if (activeTake != null || disposed || closing || !ready) return
        val capture = videoCapture ?: return
        val previous = videoBudget
        val hasAudio = granted(Manifest.permission.RECORD_AUDIO)
        refreshVideoBudget(hasAudio)
        val budget = checkNotNull(videoBudget)
        if (!budget.canStart) {
            onError(context.getString(R.string.camera_video_storage_low))
            return
        }
        // Give the preview a chance to show a lower estimate after the disk state changes.
        if (budget.estimatedSeconds < (previous?.estimatedSeconds ?: videoLimitSeconds)) return
        val take = CameraVideoTake(newCaptureFile(CameraCaptureMode.Video), hasAudio)
        check(videoTakes.start(take))
        startingRecording = true
        elapsedMs = 0L
        try {
            val options = FileOutputOptions.Builder(take.file)
                .setFileSizeLimit(budget.fileSizeLimitBytes)
                .setDurationLimitMillis(videoLimitSeconds * 1000L - AUTO_STOP_HEADROOM_MS)
                .build()
            var pending = capture.output.prepareRecording(context, options)
            if (take.hasAudio) pending = pending.withAudioEnabled()
            activeRecording = pending.start(executor) { event -> onVideoEvent(take, event) }
        } catch (_: Exception) {
            startingRecording = false
            videoTakes.finish(take)
            take.file.delete()
            onError(context.getString(R.string.camera_error_record))
        }
    }

    private fun stopRecording(discard: Boolean = false) {
        val take = activeTake ?: return
        if (!take.requestStop(discard)) return
        clockJob?.cancel()
        clockJob = null
        runCatching { activeRecording?.stop() }.onFailure {
            if (!closing) onError(context.getString(R.string.camera_error_record))
        }
    }

    private fun onVideoEvent(take: CameraVideoTake, event: VideoRecordEvent) {
        if (activeTake !== take) return
        when (event) {
            is VideoRecordEvent.Start -> if (take.markStarted()) {
                startingRecording = false
                recording = true
                takeStartedAt = SystemClock.elapsedRealtime()
                startClock()
            }
            is VideoRecordEvent.Finalize -> finishVideo(take, event)
            else -> Unit
        }
    }

    private fun startClock() {
        clockJob?.cancel()
        clockJob = scope.launch {
            while (recording) {
                elapsedMs = SystemClock.elapsedRealtime() - takeStartedAt
                // Stop with headroom: CameraX finalization adds samples, and the import pipeline
                // rounds up to whole seconds. An auto-stopped 60-minute take must stay <= 60:00.
                if (elapsedMs >= videoLimitSeconds * 1000L - AUTO_STOP_HEADROOM_MS) {
                    stopRecording()
                    break
                }
                delay(100)
            }
        }
    }

    private fun finishVideo(take: CameraVideoTake, event: VideoRecordEvent.Finalize) {
        if (!videoTakes.finish(take)) return
        val durationMs = event.recordingStats.recordedDurationNanos / 1_000_000L
        clockJob?.cancel()
        clockJob = null
        activeRecording = null
        recording = false
        startingRecording = false
        elapsedMs = 0L
        val file = take.file
        if (take.discarded || closing) {
            file.delete()
            if (camera == null) releaseIfSafe()
            if (!closing) bindCurrentMode()
            return
        }
        val atOutputLimit = event.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED ||
            event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
        when (cameraRecordedVideoOutcome(event.error, atOutputLimit, durationMs, take.stopping, file.length())) {
            CameraTakeOutcome.Send -> onVideo(file, take.hasAudio)
            CameraTakeOutcome.Discarded -> file.delete()
            CameraTakeOutcome.TooShort -> {
                file.delete()
                onError(context.getString(R.string.camera_error_too_short))
            }
            CameraTakeOutcome.Failed -> {
                file.delete()
                onError(context.getString(R.string.camera_error_record))
            }
        }
    }

    fun remainingSeconds(): Int = cameraRemainingSeconds(videoLimitSeconds, elapsedMs)

    private fun newCaptureFile(captureMode: CameraCaptureMode): File {
        val directory = File(context.cacheDir, CAPTURE_DIRECTORY).apply { mkdirs() }
        return directory.resolve(cameraCaptureFileName(captureMode, UUID.randomUUID().toString()))
    }

    private fun cleanupStaleCaptures() {
        val directory = File(context.cacheDir, CAPTURE_DIRECTORY)
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1_000L
        runCatching {
            directory.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        }
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun camcorderTorchOff() {
        if (flashEnabled) runCatching { camera?.cameraControl?.enableTorch(false) }
    }

    companion object {
        private const val VIDEO_BITRATE = 2_500_000
        private const val CAPTURE_DIRECTORY = "media-capture"
        /** Leave room for CameraX finalization and the importer's ceil(duration) before the hard cap. */
        private const val AUTO_STOP_HEADROOM_MS = 1_000L
    }
}
