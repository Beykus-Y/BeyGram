package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.view.Choreographer
import android.view.Surface
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.camera.core.SessionConfig
import androidx.camera.core.featuregroup.GroupableFeature
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.CameraInfo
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
import androidx.camera.video.GroupableFeatures
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.ExperimentalPersistentRecording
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
import androidx.compose.ui.geometry.Offset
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
import com.beykus.beygram.data.media.cameraZoomShortcuts
import com.beykus.beygram.data.media.cameraZoomTarget
import com.beykus.beygram.data.media.camera.CAMERA_VIDEO_FREE_RESERVE_BYTES
import com.beykus.beygram.data.media.camera.CameraCapabilities
import com.beykus.beygram.data.media.camera.CameraPreviewWatchdog
import com.beykus.beygram.data.media.camera.CameraVideoBudget
import com.beykus.beygram.data.media.camera.CameraVideoSwitchRecovery
import com.beykus.beygram.data.media.camera.cameraRecordedVideoOutcome
import com.beykus.beygram.data.media.camera.cameraVideoSwitchMayStart
import com.beykus.beygram.data.media.camera.cameraVideoSwitchRecovery
import com.beykus.beygram.data.media.camera.cameraVideoSwitchUsesSameCapture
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
import java.util.concurrent.CancellationException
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
    private val previewWatchdog = CameraPreviewWatchdog(scope)

    var ready by mutableStateOf(false)
        private set
    var previewFailed by mutableStateOf(false)
        private set
    var mode by mutableStateOf(CameraCaptureMode.Photo)
        private set
    var frontCamera by mutableStateOf(false)
        private set
    var canSwitchCamera by mutableStateOf(false)
        private set
    var canSwitchDuringRecording by mutableStateOf(false)
        private set
    var cameraSwitchInProgress by mutableStateOf(false)
        private set
    var flashAvailable by mutableStateOf(false)
        private set
    var flashEnabled by mutableStateOf(false)
        private set
    var photoFlash by mutableStateOf(CameraPhotoFlash.Off)
        private set
    var photoFlashModes by mutableStateOf(listOf(CameraPhotoFlash.Off))
        private set
    private var flashOverlay: ImageCapture.ScreenFlash? = null
    private var activeFlashOverlay: ImageCapture.ScreenFlash? = null
    private var flashOwner: Any? = null

    var zoomRatio by mutableFloatStateOf(1f)
        private set
    var zoomShortcuts by mutableStateOf(emptyList<Float>())
        private set
    var lenses by mutableStateOf(emptyList<Lens>())
        private set
    var selectedLens by mutableStateOf<Lens?>(null)
        private set

    data class Lens(val info: CameraInfo, val number: Int)

    private var requestedLens: Lens? = null
    private val rejectedLenses = mutableSetOf<Pair<CameraCaptureMode, Lens>>()
    private var zoomAnimation: Job? = null
    private var zoomFramePending = false
    private var zoomWrite = 0L
    private val zoomFrame = Choreographer.FrameCallback {
        zoomFramePending = false
        camera?.let(::applyQueuedZoom)
    }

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

    var focusIndicator by mutableStateOf<CameraFocusIndicator?>(null)
        private set
    var exposure by mutableStateOf<CameraExposure?>(null)
        private set
    private var focusRequest = 0L
    private var exposureRequest = 0L
    private var focusTimeout: Job? = null

    private val executor = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null
    private var extensionsRequested = false
    private val extensionModes = mutableMapOf<Any, List<CameraPhotoMode>>()
    private val rejectedPhotoModes = mutableSetOf<Pair<Any, CameraPhotoMode>>()
    private var boundPhotoInfo: CameraInfo? = null

    private fun photoCameraKey(info: CameraInfo): Any = info.cameraIdentifier ?: info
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
    private var recordingUsesPersistentBinding = false
    private var persistentSwitchCandidate: Candidate? = null
    var boundVideoProfile by mutableStateOf<VideoProfile?>(null)
        private set
    var compactVideo by mutableStateOf(false)
        private set
    private val videoTakes = CameraVideoTakeSlot()
    private val activeTake get() = videoTakes.active
    private var takeStartedAt = 0L
    private var boundMode: CameraCaptureMode? = null
    private var boundCandidate: Candidate? = null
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
            val cameraProvider = try {
                future.get()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                val reportedFailure = failure.cause ?: failure
                Log.e("BGCamera", "camera_provider_init_failed type=${reportedFailure.javaClass.simpleName}")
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
            photoFlash = CameraPhotoFlash.Off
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
        val info = boundPhotoInfo ?: return
        val key = photoCameraKey(info)
        val available = buildList {
            add(CameraPhotoMode.Standard)
            add(CameraPhotoMode.Detail)
            if (supportsZsl && photoFlash == CameraPhotoFlash.Off) add(CameraPhotoMode.Instant)
            addAll(extensionModes[key].orEmpty())
        }
        photoModes = available.filter { (key to it) !in rejectedPhotoModes }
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
        val info = boundPhotoInfo ?: return
        extensionModes.getOrPut(photoCameraKey(info)) {
            val selector = info.cameraSelector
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

    fun selectCompactVideo(compact: Boolean) {
        if (mode != CameraCaptureMode.Video || activeTake != null || compact == compactVideo) return
        compactVideo = compact
        camcorderTorchOff()
        flashEnabled = false
        boundMode = null
        bindCurrentMode()
    }

    fun toggleFlash() {
        if (!ready || mode != CameraCaptureMode.Video || photoBusy) return
        if (!flashAvailable) {
            onError(context.getString(R.string.camera_flash_unavailable))
            return
        }
        flashEnabled = !flashEnabled
        runCatching { camera?.cameraControl?.enableTorch(flashEnabled) }
            .onFailure { onError(context.getString(R.string.camera_flash_failed)) }
    }

    fun useFlashOverlay(overlay: ImageCapture.ScreenFlash?) {
        if (flashOverlay === overlay) return
        clearScreenFlash()
        flashOverlay = overlay
        refreshPhotoFlash()
    }

    fun cyclePhotoFlash() {
        if (!ready || mode != CameraCaptureMode.Photo || photoBusy || countdown > 0) return
        if (photoFlashModes.size <= 1) return
        val index = photoFlashModes.indexOf(photoFlash)
        photoFlash = photoFlashModes[(index + 1) % photoFlashModes.size]
        if (photoFlash != CameraPhotoFlash.Off && photoMode == CameraPhotoMode.Instant) {
            photoMode = CameraPhotoMode.Standard
            boundMode = null
            bindCurrentMode()
        } else {
            refreshPhotoFlash()
        }
    }

    private fun refreshPhotoFlash() {
        val capture = imageCapture
        photoFlashModes = if (capture != null) {
            cameraPhotoFlashModes(frontCamera, flashAvailable, flashOverlay != null)
        } else listOf(CameraPhotoFlash.Off)
        if (photoFlash !in photoFlashModes) photoFlash = CameraPhotoFlash.Off
        if (capture == null) return

        val overlay = flashOverlay
        if (photoFlash == CameraPhotoFlash.Screen && overlay != null) {
            capture.setScreenFlash(guardedScreenFlash(capture, overlay))
            capture.flashMode = ImageCapture.FLASH_MODE_SCREEN
        } else {
            capture.flashMode = photoFlash.value
        }
        refreshPhotoModes()
    }

    private fun guardedScreenFlash(
        capture: ImageCapture,
        overlay: ImageCapture.ScreenFlash
    ): ImageCapture.ScreenFlash = object : ImageCapture.ScreenFlash {
        private val owner = Any()

        override fun apply(expirationTimeMillis: Long, listener: ImageCapture.ScreenFlashListener) {
            if (closing || disposed || imageCapture !== capture || flashOverlay !== overlay ||
                photoFlash != CameraPhotoFlash.Screen) {
                listener.onCompleted()
                return
            }
            clearScreenFlash()
            flashOwner = owner
            activeFlashOverlay = overlay
            overlay.apply(expirationTimeMillis, listener)
        }

        override fun clear() {
            if (flashOwner === owner) clearScreenFlash()
        }
    }

    private fun clearScreenFlash() {
        val overlay = activeFlashOverlay
        activeFlashOverlay = null
        flashOwner = null
        overlay?.clear()
    }

    fun switchCamera() {
        if (recording || startingRecording) {
            switchCameraDuringRecording()
            return
        }
        if (countdown > 0 || photoBusy || !canSwitchCamera || cameraSwitchInProgress) return
        camcorderTorchOff()
        frontCamera = !frontCamera
        requestedLens = null
        photoMode = CameraPhotoMode.Standard
        flashEnabled = false
        photoFlash = CameraPhotoFlash.Off
        // Force a rebind: the mode is unchanged, so the cached bound mode would skip it.
        boundMode = null
        bindCurrentMode()
    }

    private fun switchCameraDuringRecording() {
        if (!cameraVideoSwitchMayStart(
                recordingStarted = recording,
                persistentRecording = recordingUsesPersistentBinding,
                targetSessionSupport = if (persistentSwitchCandidate != null) {
                    CameraSessionSupport.Supported
                } else {
                    CameraSessionSupport.Unknown
                },
                switchInProgress = cameraSwitchInProgress
            )
        ) return

        val cameraProvider = provider ?: return
        val currentCandidate = boundCandidate ?: return
        val targetCandidate = persistentSwitchCandidate ?: return
        if (camera == null) return
        val capture = videoCapture ?: return
        val currentCapture = currentCandidate.video ?: return
        val targetCapture = targetCandidate.video ?: return
        if (!cameraVideoSwitchUsesSameCapture(capture, currentCapture) ||
            !cameraVideoSwitchUsesSameCapture(capture, targetCapture)
        ) return

        cameraSwitchInProgress = true
        canSwitchDuringRecording = false
        camcorderTorchOff()
        var previousWasUnbound = false
        try {
            val targetSupport = cameraVideoSessionSupport(
                query = {
                    cameraProvider.getCameraInfo(targetCandidate.selector)
                        .isSessionConfigSupported(targetCandidate.config)
                },
                onRecoverableFailure = ::logVideoSessionFailure
            )
            if (targetSupport != CameraSessionSupport.Supported) {
                persistentSwitchCandidate = null
                onError(context.getString(R.string.camera_error_open))
                return
            }

            val previousSupport = cameraVideoSessionSupport(
                query = {
                    cameraProvider.getCameraInfo(currentCandidate.selector)
                        .isSessionConfigSupported(currentCandidate.config)
                },
                onRecoverableFailure = ::logVideoSessionFailure
            )
            if (previousSupport != CameraSessionSupport.Supported) {
                persistentSwitchCandidate = null
                onError(context.getString(R.string.camera_error_open))
                return
            }

            // SessionOwner unbinds the old binding before opening the target.
            previousWasUnbound = true
            ready = false
            session.bind(
                unbind = { cameraProvider.unbind(currentCandidate.config) },
                open = { cameraProvider.bindToLifecycle(lifecycleOwner, targetCandidate.selector, targetCandidate.config) }
            ).also { bound ->
                camera = bound
                frontCamera = targetCandidate.front
                requestedLens = null
                boundCandidate = targetCandidate
                previewView = targetCandidate.view
                selectedLens = null
                clearFocusControls()
                stopZoomUpdates()
                flashAvailable = bound.cameraInfo.hasFlashUnit()
                val zoom = bound.cameraInfo.zoomState.value
                zoomRatio = zoom?.zoomRatio ?: 1f
                zoomShortcuts = zoom?.let { cameraZoomShortcuts(it.minZoomRatio, it.maxZoomRatio) }.orEmpty()
                lenses = cameraProvider.availableCameraInfos
                    .filter { it.lensFacing == if (frontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK }
                    .filter { it.cameraIdentifier != null }
                    .distinctBy { it.cameraIdentifier }
                    .mapIndexed { index, info -> Lens(info, index + 1) }
                selectedLens = lenses.firstOrNull { it.info.cameraIdentifier == bound.cameraInfo.cameraIdentifier }
                watchPreview(targetCandidate.view, SystemClock.elapsedRealtimeNanos())
                persistentSwitchCandidate = currentCandidate
                Log.i("BGCamera", "video_camera_switched front=$frontCamera persistent=true")
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            if (!failure.isRecoverableCameraVideoFailure()) throw failure
            Log.w("BGCamera", "video_camera_switch_failed type=${failure.javaClass.simpleName}")
            val restored = if (previousWasUnbound) {
                try {
                    session.bind(
                        unbind = { cameraProvider.unbind(currentCandidate.config) },
                        open = { cameraProvider.bindToLifecycle(lifecycleOwner, currentCandidate.selector, currentCandidate.config) }
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (restoreFailure: Exception) {
                    if (!restoreFailure.isRecoverableCameraVideoFailure()) throw restoreFailure
                    Log.w("BGCamera", "video_camera_switch_restore_failed type=${restoreFailure.javaClass.simpleName}")
                    null
                }
            } else null
            when (cameraVideoSwitchRecovery(previousWasUnbound, restored != null)) {
                CameraVideoSwitchRecovery.KeepCurrent -> {
                    persistentSwitchCandidate = null
                    onError(context.getString(R.string.camera_error_open))
                }
                CameraVideoSwitchRecovery.RestorePrevious -> {
                    val restoredCamera = checkNotNull(restored)
                    camera = restoredCamera
                    frontCamera = currentCandidate.front
                    boundCandidate = currentCandidate
                    previewView = currentCandidate.view
                    persistentSwitchCandidate = null
                    watchPreview(currentCandidate.view, SystemClock.elapsedRealtimeNanos())
                    onError(context.getString(R.string.camera_error_open))
                }
                CameraVideoSwitchRecovery.SaveRecording -> {
                    persistentSwitchCandidate = null
                    camera = null
                    boundCandidate = null
                    ready = false
                    stopRecording()
                    onError(context.getString(R.string.camera_error_open))
                }
            }
        } finally {
            canSwitchDuringRecording = activeTake != null && recording && camera != null &&
                persistentSwitchCandidate?.video === capture
            cameraSwitchInProgress = false
        }
    }

    fun focusAt(position: Offset) {
        val bound = camera ?: return
        if (!ready || closing || disposed) return
        val view = previewView
        if (position.x !in 0f..<view.width.toFloat() || position.y !in 0f..<view.height.toFloat()) return

        val point = view.meteringPointFactory.createPoint(position.x, position.y)
        val info = bound.cameraInfo
        val autofocus = info.isFocusMeteringSupported(
            FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).build()
        )
        val flags = if (autofocus) FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
            else FocusMeteringAction.FLAG_AE
        val action = FocusMeteringAction.Builder(point, flags).build()
        if (!info.isFocusMeteringSupported(action)) {
            if (exposure != null) {
                focusIndicator = CameraFocusIndicator(position, ++focusRequest, CameraFocusStatus.Unfocused)
                scheduleFocusDismissal()
            }
            return
        }

        val request = ++focusRequest
        focusIndicator = CameraFocusIndicator(position, request, CameraFocusStatus.Pending)
        scheduleFocusDismissal()
        val future = bound.cameraControl.startFocusAndMetering(action)
        future.addListener({
            val indicator = focusIndicator
            if (camera === bound && indicator?.request == request) {
                val status = runCatching { future.get() }.fold(
                    onSuccess = {
                        when {
                            !autofocus -> CameraFocusStatus.Metered
                            it.isFocusSuccessful -> CameraFocusStatus.Focused
                            else -> CameraFocusStatus.Unfocused
                        }
                    },
                    onFailure = { CameraFocusStatus.Unfocused }
                )
                focusIndicator = indicator.copy(status = status)
            }
        }, executor)
    }

    fun adjustExposure(value: Int) {
        val bound = camera ?: return
        val config = exposure ?: return
        if (!ready || closing || disposed) return
        scheduleFocusDismissal()
        val index = value.coerceIn(config.range)
        if (index == config.index) return
        val request = ++exposureRequest
        exposure = config.copy(index = index)
        val future = bound.cameraControl.setExposureCompensationIndex(index)
        future.addListener({
            if (camera === bound && exposureRequest == request) {
                val applied = runCatching { future.get() }
                    .getOrElse { bound.cameraInfo.exposureState.exposureCompensationIndex }
                exposure = config.copy(index = applied.coerceIn(config.range))
            }
        }, executor)
    }

    private fun scheduleFocusDismissal() {
        focusTimeout?.cancel()
        focusTimeout = scope.launch {
            delay(4_000)
            focusIndicator = null
        }
    }

    private fun clearFocusControls() {
        focusTimeout?.cancel()
        focusTimeout = null
        focusIndicator = null
        exposure = null
        exposureRequest++
    }

    fun selectLens(lens: Lens) {
        if (!ready || activeTake != null || countdown > 0 || photoBusy ||
            lens !in lenses || lens == selectedLens) return
        camcorderTorchOff()
        flashEnabled = false
        photoFlash = CameraPhotoFlash.Off
        requestedLens = lens
        photoMode = CameraPhotoMode.Standard
        boundMode = null
        bindCurrentMode()
    }

    fun zoomBy(scale: Float) {
        if (!ready || scale == 1f) return
        zoomAnimation?.cancel()
        queueZoom(zoomRatio, scale)
    }

    fun animateZoomTo(ratio: Float, spec: AnimationSpec<Float>) {
        if (!ready || ratio !in zoomShortcuts) return
        zoomAnimation?.cancel()
        zoomAnimation = scope.launch {
            animate(zoomRatio, ratio, animationSpec = spec) { value, _ -> queueZoom(value) }
        }
    }

    private fun queueZoom(ratio: Float, scale: Float = 1f) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        val target = cameraZoomTarget(ratio, scale, state.minZoomRatio, state.maxZoomRatio)
        if (target == zoomRatio) return
        zoomRatio = target
        if (!zoomFramePending) {
            zoomFramePending = true
            Choreographer.getInstance().postFrameCallback(zoomFrame)
        }
    }

    private fun applyQueuedZoom(bound: Camera) {
        if (!ready) return
        val request = ++zoomWrite
        val target = zoomRatio
        val future = bound.cameraControl.setZoomRatio(target)
        future.addListener({
            if (camera === bound && !zoomFramePending && zoomWrite == request && zoomRatio == target &&
                runCatching { future.get() }.isFailure) {
                bound.cameraInfo.zoomState.value?.let { zoomRatio = it.zoomRatio }
            }
        }, executor)
    }

    private fun stopZoomUpdates() {
        zoomAnimation?.cancel()
        zoomAnimation = null
        if (zoomFramePending) Choreographer.getInstance().removeFrameCallback(zoomFrame)
        zoomFramePending = false
        zoomWrite++
        zoomShortcuts = emptyList()
        lenses = emptyList()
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
        previewWatchdog.cancel()
        previewObserver?.let { previewView.previewStreamState.removeObserver(it) }
        previewObserver = null
    }

    private fun closeBinding() {
        ready = false
        photoBusy = false
        canSwitchDuringRecording = false
        recordingUsesPersistentBinding = false
        persistentSwitchCandidate = null
        boundMode = null
        clearFocusControls()
        stopZoomUpdates()
        forgetPreviewObserver()
        camera = null
        boundCandidate = null
        boundPhotoInfo = null
        clearScreenFlash()
        imageCapture = null
        videoCapture = null
        boundVideoProfile = null
        videoBudget = null
        refreshPhotoFlash()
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

    fun retryPreview() {
        if (previewFailed) bindCurrentMode()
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
        clearFocusControls()
        stopZoomUpdates()
        clearScreenFlash()
        forgetPreviewObserver()
        previewFailed = false
        val rotation = previewView.display?.rotation ?: Surface.ROTATION_0
        val requestAt = requestedAtNs.takeIf { it > 0 } ?: SystemClock.elapsedRealtimeNanos()
        requestedAtNs = 0
        try {
            val preferredLens = requestedLens
            val activePreferredLens = preferredLens?.takeIf { (mode to it) !in rejectedLenses }
            val requestedPhoto = photoMode.takeIf { mode == CameraCaptureMode.Photo }
            val requestedSelector = activePreferredLens?.info?.cameraSelector ?: cameraSelector(frontCamera)
            val requestedPhotoInfo = if (requestedPhoto != null) {
                runCatching { cameraProvider.getCameraInfo(requestedSelector) }.getOrNull()
            } else null
            fun candidatesFor(
                front: Boolean,
                selector: CameraSelector,
                lens: Lens? = null,
                useRequestedPhoto: Boolean = false
            ): Sequence<Candidate> = when (mode) {
                CameraCaptureMode.Photo -> sequence {
                    val requested = requestedPhoto?.takeIf {
                        useRequestedPhoto && it != CameraPhotoMode.Standard && it in photoModes &&
                            requestedPhotoInfo != null && (photoCameraKey(requestedPhotoInfo) to it) !in rejectedPhotoModes
                    }
                    if (requested != null) yield(createCandidate(front, rotation, null, selector, lens, requested))
                    yield(createCandidate(front, rotation, null, selector, lens))
                }
                CameraCaptureMode.Video -> {
                    val profiles = if (compactVideo) sequenceOf(VideoProfile.Compact) else {
                        val qualities = try {
                            val info = cameraProvider.getCameraInfo(selector)
                            Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (failure: Exception) {
                            if (!failure.isRecoverableCameraVideoFailure()) throw failure
                            logVideoSessionFailure(CameraVideoAttemptStage.SessionSupport, failure)
                            emptyList()
                        }
                        VideoProfile.entries.asSequence().filter { profile ->
                            profile == VideoProfile.Compact || profile.quality in qualities
                        }
                    }
                    profiles.flatMap { profile ->
                        cameraVideoCandidatesForProfile(
                            profile = profile,
                            create = { attemptProfile, stabilize ->
                                createCandidate(front, rotation, attemptProfile, selector, lens, stabilizationEnabled = stabilize)
                            },
                            onRecoverableFailure = ::logVideoConfigurationFailure
                        )
                    }
                }
            }
            val candidates = sequence {
                if (activePreferredLens != null) {
                    yieldAll(candidatesFor(frontCamera, activePreferredLens.info.cameraSelector, activePreferredLens, true))
                }
                yieldAll(candidatesFor(frontCamera, cameraSelector(frontCamera), useRequestedPhoto = activePreferredLens == null))
                yieldAll(candidatesFor(!frontCamera, cameraSelector(!frontCamera)))
            }
            val pairing = selectCameraSession(
                candidates = candidates,
                supported = { candidate ->
                    if (candidate.profile != null) {
                        val support = cameraVideoSessionSupport(
                            query = {
                                cameraProvider.getCameraInfo(candidate.selector)
                                    .isSessionConfigSupported(candidate.config)
                            },
                            onRecoverableFailure = ::logVideoSessionFailure
                        )
                        if (support != CameraSessionSupport.Supported) {
                            Log.i(
                                "BGCamera",
                                "video_session_rejected support=$support profile=${candidate.profile} stabilization=${candidate.stabilizationEnabled}"
                            )
                        }
                        support
                    } else {
                        CameraCapabilities.sessionSupport(candidate.config) {
                            cameraProvider.getCameraInfo(candidate.selector)
                        }
                    }
                },
                allowUnknown = { candidate ->
                    (candidate.profile != null && CameraVideoStabilizationPolicy.allowsUnknown(
                            isCompactProfile = candidate.profile == VideoProfile.Compact,
                            stabilizationEnabled = candidate.stabilizationEnabled
                        )) ||
                        (candidate.profile == null && candidate.photoMode in
                            listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail))
                },
            ) { candidate, support ->
                if (candidate.profile != null) {
                    cameraVideoBindCandidate(
                        stabilizationEnabled = candidate.stabilizationEnabled,
                        bind = { bindCandidate(cameraProvider, candidate, support) },
                        onRecoverableFailure = ::logVideoSessionFailure
                    )?.let { candidate to it }
                } else {
                    try {
                        val bound = bindCandidate(cameraProvider, candidate, support)
                        candidate to bound
                    } catch (_: IllegalArgumentException) {
                        null
                    } catch (_: IllegalStateException) {
                        null
                    }
                }
            } ?: run {
                if (mode == CameraCaptureMode.Video) Log.e("BGCamera", "video_session_selection_failed")
                error("No compatible camera session")
            }
            val (candidate, bound) = pairing
            if (candidate.profile != null) {
                Log.i(
                    "BGCamera",
                    "video_session_selected profile=${candidate.profile} stabilization=${candidate.stabilizationEnabled}"
                )
            }
            if (preferredLens != null && candidate.lens != preferredLens) {
                rejectedLenses.add(mode to preferredLens)
            }
            if (requestedPhoto != null && requestedPhoto != candidate.photoMode) {
                if (requestedPhotoInfo != null) rejectedPhotoModes.add(photoCameraKey(requestedPhotoInfo) to requestedPhoto)
                onError(context.getString(R.string.camera_photo_mode_unavailable))
            }
            frontCamera = candidate.front
            requestedLens = candidate.lens
            if (mode == CameraCaptureMode.Photo) photoMode = candidate.photoMode
            imageCapture = candidate.photo
            videoCapture = candidate.video
            boundVideoProfile = candidate.profile
            boundCandidate = candidate
            refreshVideoBudget()
            boundMode = mode
            camera = bound
            val exposureState = bound.cameraInfo.exposureState
            val range = exposureState.exposureCompensationRange
            exposure = if (exposureState.isExposureCompensationSupported && range.lower < range.upper) {
                CameraExposure(range.lower..range.upper, exposureState.exposureCompensationIndex)
            } else null
            boundPhotoInfo = if (mode == CameraCaptureMode.Photo) {
                runCatching { cameraProvider.getCameraInfo(candidate.selector) }.getOrDefault(bound.cameraInfo)
            } else null
            supportsZsl = mode == CameraCaptureMode.Photo && bound.cameraInfo.isZslSupported
            flashAvailable = bound.cameraInfo.hasFlashUnit()
            refreshPhotoFlash()
            val zoom = bound.cameraInfo.zoomState.value
            zoomRatio = zoom?.zoomRatio ?: 1f
            zoomShortcuts = zoom?.let { cameraZoomShortcuts(it.minZoomRatio, it.maxZoomRatio) }.orEmpty()
            val facing = if (frontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
            lenses = cameraProvider.availableCameraInfos
                .filter { it.lensFacing == facing && it.cameraIdentifier != null }
                .distinctBy { it.cameraIdentifier }
                .mapIndexed { index, info -> Lens(info, index + 1) }
                .filter { (mode to it) !in rejectedLenses }
            selectedLens = lenses.firstOrNull {
                it.info.cameraIdentifier == bound.cameraInfo.cameraIdentifier
            }
            watchPreview(candidate.view, requestAt)
        } catch (cancellation: CancellationException) {
            closeBinding()
            throw cancellation
        } catch (failure: Exception) {
            closeBinding()
            if (mode == CameraCaptureMode.Video && !failure.isRecoverableCameraVideoFailure()) throw failure
            if (mode == CameraCaptureMode.Video) {
                Log.e("BGCamera", "video_camera_open_failed type=${failure.javaClass.simpleName}")
            }
            previewFailed = true
            onError(context.getString(R.string.camera_error_open))
        }
    }

    private fun logVideoConfigurationFailure(
        stabilizationEnabled: Boolean,
        stage: CameraVideoAttemptStage,
        failure: Exception
    ) {
        Log.w("BGCamera", "video_session_attempt_failed stage=$stage stabilization=$stabilizationEnabled type=${failure.javaClass.simpleName}")
    }

    private fun logVideoSessionFailure(stage: CameraVideoAttemptStage, failure: Exception) {
        Log.w("BGCamera", "video_session_attempt_failed stage=$stage type=${failure.javaClass.simpleName}")
    }

    private class Candidate(
        val front: Boolean,
        val selector: CameraSelector,
        val view: PreviewView,
        val preview: Preview,
        val photo: ImageCapture?,
        val video: VideoCapture<Recorder>?,
        val profile: VideoProfile?,
        val lens: Lens?,
        val photoMode: CameraPhotoMode,
        val extensions: ExtensionsManager?,
        val stabilizationEnabled: Boolean
    ) {
        val output = photo ?: checkNotNull(video)
        val config = photoMode.extension?.let { extension ->
            ExtensionSessionConfig(extension, checkNotNull(extensions), preview, output)
        } ?: SessionConfig.Builder(preview, output)
            .apply {
                profile?.frameRate?.let { setFrameRateRange(it) }
                if (stabilizationEnabled) {
                    setRequiredFeatureGroup(
                        GroupableFeature.PREVIEW_STABILIZATION,
                        GroupableFeatures.VIDEO_STABILIZATION
                    )
                }
            }
            .build()
    }

    private fun newPreviewView() = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    enum class VideoProfile(val quality: Quality, val bitrate: Int, val frameRate: Range<Int>?) {
        FullHd(Quality.FHD, 10_000_000, Range(30, 30)),
        Hd(Quality.HD, 5_000_000, Range(30, 30)),
        Compact(Quality.HD, 2_500_000, null)
    }

    private fun cameraSelector(front: Boolean) =
        if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

    private fun createCandidate(
        front: Boolean,
        rotation: Int,
        profile: VideoProfile?,
        selector: CameraSelector = cameraSelector(front),
        lens: Lens? = null,
        photoMode: CameraPhotoMode = CameraPhotoMode.Standard,
        stabilizationEnabled: Boolean = false
    ): Candidate {
        val stabilize = mode == CameraCaptureMode.Video && stabilizationEnabled
        val view = newPreviewView()
        val preview = Preview.Builder()
            .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
            .setTargetRotation(rotation)
            .setPreviewStabilizationEnabled(stabilize)
            .build().also { it.setSurfaceProvider(view.surfaceProvider) }
        val photo = if (mode == CameraCaptureMode.Photo) {
            ImageCapture.Builder().setCaptureMode(photoMode.captureMode)
                .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                .setTargetRotation(rotation).build()
        } else null
        val video = profile?.let {
            val quality = if (profile == VideoProfile.Compact) {
                QualitySelector.from(profile.quality, FallbackStrategy.lowerQualityOrHigherThan(profile.quality))
            } else {
                QualitySelector.from(profile.quality)
            }
            val recorder = Recorder.Builder()
                .setQualitySelector(quality)
                .setTargetVideoEncodingBitRate(profile.bitrate)
                .setRequiredFreeStorageBytes(CAMERA_VIDEO_FREE_RESERVE_BYTES)
                .build()
            VideoCapture.Builder(recorder).setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
                .setTargetRotation(rotation)
                .setVideoStabilizationEnabled(stabilize)
                .build()
        }
        return Candidate(front, selector, view, preview, photo, video, profile, lens, photoMode, extensions, stabilize)
    }

    private fun createPersistentSwitchCandidate(
        front: Boolean,
        capture: VideoCapture<Recorder>,
        profile: VideoProfile,
        stabilizationEnabled: Boolean,
        rotation: Int
    ): Candidate {
        val view = newPreviewView()
        val stabilize = stabilizationEnabled
        val preview = Preview.Builder()
            .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
            .setTargetRotation(rotation)
            .setPreviewStabilizationEnabled(stabilize)
            .build()
            .also { it.setSurfaceProvider(view.surfaceProvider) }
        return Candidate(
            front = front,
            selector = cameraSelector(front),
            view = view,
            preview = preview,
            photo = null,
            video = capture,
            profile = profile,
            lens = null,
            photoMode = CameraPhotoMode.Standard,
            extensions = null,
            stabilizationEnabled = stabilize
        )
    }

    private fun preflightPersistentSwitchCandidate(capture: VideoCapture<Recorder>): Candidate? {
        val cameraProvider = provider ?: return null
        val current = boundCandidate ?: return null
        val profile = current.profile ?: return null
        if (current.video !== capture) return null
        val targetFront = !current.front
        val selector = cameraSelector(targetFront)
        val currentSupport = cameraVideoSessionSupport(
            query = { cameraProvider.getCameraInfo(current.selector).isSessionConfigSupported(current.config) },
            onRecoverableFailure = ::logVideoSessionFailure
        )
        if (currentSupport != CameraSessionSupport.Supported) return null
        val hasTarget = try {
            cameraProvider.hasCamera(selector)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            if (!failure.isRecoverableCameraVideoFailure()) throw failure
            Log.w("BGCamera", "video_switch_preflight_failed stage=target_camera type=${failure.javaClass.simpleName}")
            false
        }
        if (!hasTarget) return null
        val candidate = try {
            createPersistentSwitchCandidate(
                front = targetFront,
                capture = capture,
                profile = profile,
                stabilizationEnabled = current.stabilizationEnabled,
                rotation = previewView.display?.rotation ?: Surface.ROTATION_0
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            if (!failure.isRecoverableCameraVideoFailure()) throw failure
            Log.w("BGCamera", "video_switch_preflight_failed stage=candidate type=${failure.javaClass.simpleName}")
            return null
        }
        val targetSupport = cameraVideoSessionSupport(
            query = { cameraProvider.getCameraInfo(candidate.selector).isSessionConfigSupported(candidate.config) },
            onRecoverableFailure = ::logVideoSessionFailure
        )
        return candidate.takeIf { targetSupport == CameraSessionSupport.Supported }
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
            if (ready) {
                previewWatchdog.cancel()
                if (!measured) {
                    measured = true
                    val elapsed = (SystemClock.elapsedRealtimeNanos() - requestAtNs) / 1_000_000L
                    Log.i("BGCamera", "attachment_first_frame_ms=$elapsed mode=$mode front=$frontCamera")
                    discoverPhotoModes()
                }
            } else {
                watchForPreviewGap()
            }
        }
        previewObserver = observer
        watchForPreviewGap()
        view.previewStreamState.observe(lifecycleOwner, observer)
    }

    private fun watchForPreviewGap() {
        if (ready || closing || previewObserver == null || activeTake != null || photoBusy) return
        val generation = session.generation
        previewWatchdog.arm {
            if (generation == session.generation && !ready && !closing && activeTake == null && !photoBusy) {
                if (mode == CameraCaptureMode.Video) Log.e("BGCamera", "video_preview_timeout")
                cancelCountdown()
                closeBinding()
                previewFailed = true
                onError(context.getString(R.string.camera_preview_timeout))
            }
        }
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
        if (!ready || photoBusy || disposed) return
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
                clearScreenFlash()
                if (file.isFile && file.length() > 0L) onPhoto(file)
                else {
                    file.delete()
                    watchForPreviewGap()
                    onError(context.getString(R.string.camera_error_capture))
                }
            }

            override fun onError(exception: ImageCaptureException) {
                file.delete()
                if (disposed || session.generation != generation) return
                photoBusy = false
                clearScreenFlash()
                watchForPreviewGap()
                onError(context.getString(R.string.camera_error_capture))
            }
        })
    }

    fun refreshVideoBudget(hasAudio: Boolean = granted(Manifest.permission.RECORD_AUDIO)) {
        if (activeTake != null) return
        videoBudget = boundVideoProfile?.let { profile ->
            estimateCameraVideoBudget(videoLimitSeconds, profile.bitrate, hasAudio, context.cacheDir.usableSpace)
        }
    }

    @OptIn(ExperimentalPersistentRecording::class)
    private fun startRecording() {
        if (activeTake != null || disposed || closing || !ready) return
        val capture = videoCapture ?: return
        canSwitchDuringRecording = false
        recordingUsesPersistentBinding = false
        persistentSwitchCandidate = null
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
            val basePending = capture.output.prepareRecording(context, options)
            val ordinaryPending = if (take.hasAudio) basePending.withAudioEnabled() else basePending
            var pending = ordinaryPending
            val switchCandidate = preflightPersistentSwitchCandidate(capture)
            if (switchCandidate != null) {
                try {
                    val persistentPending = basePending.asPersistentRecording()
                    pending = if (take.hasAudio) persistentPending.withAudioEnabled() else persistentPending
                    recordingUsesPersistentBinding = true
                    persistentSwitchCandidate = switchCandidate
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    if (!failure.isRecoverableCameraVideoFailure()) throw failure
                    Log.i("BGCamera", "video_persistent_unavailable type=${failure.javaClass.simpleName}")
                }
            }
            activeRecording = try {
                pending.start(executor) { event -> onVideoEvent(take, event) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                if (!recordingUsesPersistentBinding || !failure.isRecoverableCameraVideoFailure()) throw failure
                Log.i("BGCamera", "video_persistent_start_fallback type=${failure.javaClass.simpleName}")
                recordingUsesPersistentBinding = false
                persistentSwitchCandidate = null
                ordinaryPending.start(executor) { event -> onVideoEvent(take, event) }
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            startingRecording = false
            recordingUsesPersistentBinding = false
            persistentSwitchCandidate = null
            canSwitchDuringRecording = false
            videoTakes.finish(take)
            take.file.delete()
            if (!failure.isRecoverableCameraVideoFailure()) throw failure
            onError(context.getString(R.string.camera_error_record))
        }
    }

    private fun stopRecording(discard: Boolean = false) {
        val take = activeTake ?: return
        if (!take.requestStop(discard)) return
        canSwitchDuringRecording = false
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
                canSwitchDuringRecording = recordingUsesPersistentBinding && persistentSwitchCandidate != null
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
        recordingUsesPersistentBinding = false
        persistentSwitchCandidate = null
        canSwitchDuringRecording = false
        elapsedMs = 0L
        val file = take.file
        if (take.discarded || closing) {
            file.delete()
            if (camera == null) releaseIfSafe()
            if (!closing) bindCurrentMode()
            return
        }
        watchForPreviewGap()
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
        private const val CAPTURE_DIRECTORY = "media-capture"
        /** Leave room for CameraX finalization and the importer's ceil(duration) before the hard cap. */
        private const val AUTO_STOP_HEADROOM_MS = 1_000L
    }
}
