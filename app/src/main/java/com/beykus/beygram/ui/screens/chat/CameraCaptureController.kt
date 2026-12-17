package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.view.Choreographer
import android.view.Surface
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.camera.camera2.interop.Camera2CameraInfo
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
import com.beykus.beygram.data.media.CameraExposurePreference
import com.beykus.beygram.data.media.CameraTakeOutcome
import com.beykus.beygram.data.media.cameraCaptureFileName
import com.beykus.beygram.data.media.cameraExposureIndexForBinding
import com.beykus.beygram.data.media.cameraFocusOperationOrNull
import com.beykus.beygram.data.media.cameraRemainingSeconds
import com.beykus.beygram.data.media.cameraVideoLimitSeconds
import com.beykus.beygram.data.media.CameraZoomRange
import com.beykus.beygram.data.media.cameraZoomRange
import com.beykus.beygram.data.media.cameraZoomRebindAllowed
import com.beykus.beygram.data.media.cameraZoomCanJoin
import com.beykus.beygram.data.media.cameraZoomAlternateIndex
import com.beykus.beygram.data.media.cameraZoomShortcuts
import com.beykus.beygram.data.media.cameraZoomTarget
import com.beykus.beygram.data.media.RearCameraBaseCandidate
import com.beykus.beygram.data.media.cameraRearBaseSelectors
import com.beykus.beygram.data.media.camera.CAMERA_VIDEO_FREE_RESERVE_BYTES
import com.beykus.beygram.data.media.camera.cameraSwitchControlEnabled
import com.beykus.beygram.data.media.camera.CameraCapabilities
import com.beykus.beygram.data.media.camera.CameraPreviewWatchdog
import com.beykus.beygram.data.media.camera.CameraVideoBudget
import com.beykus.beygram.data.media.camera.cameraRecordedVideoOutcome
import com.beykus.beygram.data.media.camera.estimateCameraVideoBudget
import com.beykus.beygram.data.media.camera.CameraSessionOwner
import com.beykus.beygram.data.media.camera.CameraSessionSupport
import com.beykus.beygram.data.media.camera.CameraUseArbiter
import com.beykus.beygram.data.media.camera.CameraVideoTake
import com.beykus.beygram.data.media.camera.CameraVideoTakeSlot
import com.beykus.beygram.data.media.camera.CameraVideoShutterState
import com.beykus.beygram.data.media.camera.cameraVideoShutterState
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
    private val hostView: View,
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
    private val previewRecovery = CameraPreviewRecovery()
    val previewFailed: Boolean get() = previewRecovery.failed
    var mode by mutableStateOf(CameraCaptureMode.Photo)
        private set
    var frontCamera by mutableStateOf(false)
        private set
    var canSwitchCamera by mutableStateOf(false)
        private set
    val cameraSwitchEnabled: Boolean
        get() = cameraSwitchControlEnabled(
            targetCameraAvailable = canSwitchCamera,
            recording = recording,
            startingRecording = startingRecording,
            countdownActive = countdown > 0,
            photoCaptureBusy = photoBusy
        )
    val cameraSwitchBlockedByRecording: Boolean
        get() = recording || startingRecording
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
    private var boundZoom by mutableStateOf<CameraZoomRange?>(null)
    private var defaultZoom by mutableStateOf<CameraZoomRange?>(null)
    private var alternateZooms by mutableStateOf(emptyList<CameraChoice>())
    private var pendingRebindZoom: Float? = null
    private var handoffZoomRange by mutableStateOf<ClosedFloatingPointRange<Float>?>(null)

    /** A CameraX entry selected internally, never a lens label in the viewfinder. */
    private data class CameraChoice(val info: CameraInfo, val zoom: CameraZoomRange)
    private var requestedCamera: CameraChoice? = null
    private val rejectedCameras = mutableSetOf<Pair<CameraCaptureMode, CameraChoice>>()
    private val rejectedLogicalPreviewModes = mutableSetOf<CameraCaptureMode>()
    private var boundPreferredLogical = false

    private val mayRebindForZoom: Boolean
        get() = cameraZoomRebindAllowed(
            mode = mode,
            front = frontCamera,
            ready = ready,
            // A take blocks a separate CameraX binding from preparation through finalization.
            captureBusy = recording || startingRecording || activeTake != null || countdown != 0 || photoBusy,
            standardPhotoMode = photoMode == CameraPhotoMode.Standard,
        )

    val zoomRange: ClosedFloatingPointRange<Float>?
        get() {
            if (!ready) return handoffZoomRange
            val local = boundZoom?.global ?: return null
            if (!mayRebindForZoom || alternateZooms.isEmpty()) return local
            val base = defaultZoom?.global ?: return local
            return minOf(base.start, local.start, alternateZooms.minOf { it.zoom.global.start })..
                maxOf(base.endInclusive, local.endInclusive, alternateZooms.maxOf { it.zoom.global.endInclusive })
        }

    val zoomShortcuts: List<Float>
        get() = zoomRange?.let { range ->
            val availableAlternates = if (mayRebindForZoom) alternateZooms.map { it.zoom } else emptyList()
            cameraZoomShortcuts(range.start, range.endInclusive, availableAlternates)
        }.orEmpty()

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
    private var pendingExposureCamera: Camera? = null

    private val executor = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null
    private var extensionsRequested = false
    private val extensionModes = mutableMapOf<Any, List<CameraPhotoMode>>()
    private val rejectedPhotoModes = mutableSetOf<Pair<Any, CameraPhotoMode>>()
    private var boundPhotoInfo: CameraInfo? = null

    private val exposurePreference = CameraExposurePreference()

    private fun cameraKey(info: CameraInfo): Any = info.cameraIdentifier ?: info
    private var supportsZsl = false
    var photoModes by mutableStateOf(listOf(CameraPhotoMode.Standard, CameraPhotoMode.Detail))
        private set
    var photoMode by mutableStateOf(CameraPhotoMode.Standard)
        private set

    private val session = CameraSessionOwner()
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private val providerStartup = CameraProviderStartup(
        request = ::requestCameraProvider,
        onReady = ::onCameraProviderReady,
        onFailure = ::onCameraProviderFailure,
    )
    private var disposed = false
    private var closing = false
    private var lease: CameraUseArbiter.Lease? = null
    var photoBusy by mutableStateOf(false)
        private set
    private var clockJob: Job? = null
    private var countdownJob: Job? = null
    private var activeRecording: Recording? = null
    var boundVideoProfile by mutableStateOf<VideoProfile?>(null)
        private set
    var compactVideo by mutableStateOf(false)
        private set
    var manualVideoProfile by mutableStateOf<VideoProfile?>(null)
        private set
    var manualVideoProfiles by mutableStateOf<List<VideoProfile>>(emptyList())
        private set
    private var boundVideoSelector: CameraSelector? = null
    private val videoPreviewFailures = CameraVideoPreviewFailures()
    private val manualVideoPreferences = CameraManualVideoPreferences()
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
        // A permission that was granted after the provider was already cached must still bind.
        val cameraProvider = provider
        if (cameraProvider != null) {
            previewView.post { if (!closing && !disposed && provider === cameraProvider) bindCurrentMode() }
            return
        }
        providerStartup.start()
    }

    private fun requestCameraProvider(complete: (Result<ProcessCameraProvider>) -> Unit) {
        previewRecovery.failed = false
        requestedAtNs = SystemClock.elapsedRealtimeNanos()
        val future = try {
            ProcessCameraProvider.getInstance(context)
        } catch (failure: Exception) {
            complete(Result.failure(failure))
            return
        }
        future.addListener({
            val result: Result<ProcessCameraProvider> = try {
                Result.success(future.get())
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            complete(result)
        }, executor)
    }

    private fun onCameraProviderReady(cameraProvider: ProcessCameraProvider) {
        provider = cameraProvider
        canSwitchCamera = runCatching {
            cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) &&
                cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
        }.getOrDefault(false)
        // Allow the initial view to lay out before starting the first camera session.
        previewView.post { if (!closing && provider === cameraProvider) bindCurrentMode() }
    }

    private fun onCameraProviderFailure(failure: Throwable) {
        val reportedFailure = failure.cause ?: failure
        Log.e("BGCamera", "camera_provider_init_failed type=${reportedFailure.javaClass.simpleName}")
        ready = false
        previewRecovery.failed = true
        onError(context.getString(R.string.camera_error_open))
    }

    fun selectMode(value: CameraCaptureMode) {
        if (recording || startingRecording || countdown > 0 || photoBusy || value == mode) return
        if (value != mode) {
            camcorderTorchOff()
            flashEnabled = false
            photoFlash = CameraPhotoFlash.Off
            requestedCamera = null
        }
        mode = value
        if (provider != null) bindCurrentMode()
    }

    fun selectPhotoMode(value: CameraPhotoMode) {
        if (mode != CameraCaptureMode.Photo || !ready || photoBusy ||
            countdown > 0 || value !in photoModes || value == photoMode) return
        photoMode = value
        requestedCamera = null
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
        val key = cameraKey(info)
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
        extensionModes.getOrPut(cameraKey(info)) {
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

    val videoProfileSelectionEnabled: Boolean
        get() = mode == CameraCaptureMode.Video && videoShutterState == CameraVideoShutterState.Start && activeTake == null

    fun selectCompactVideo(compact: Boolean) {
        if (!videoProfileSelectionEnabled || (compact == compactVideo && manualVideoProfile == null)
        ) return
        val cameraKey = currentVideoCameraKey() ?: return
        compactVideo = compact
        manualVideoPreferences.set(cameraKey, null)
        rebindVideoProfile()
    }

    fun selectManualVideoProfile(profile: VideoProfile) {
        if (!videoProfileSelectionEnabled || profile !in manualVideoProfiles || profile == manualVideoProfile
        ) return
        val cameraKey = currentVideoCameraKey() ?: return
        compactVideo = false
        manualVideoPreferences.set(cameraKey, profile)
        rebindVideoProfile()
    }

    private fun currentVideoCameraKey(): Any? =
        boundVideoSelector?.let { selector -> camera?.cameraInfo?.cameraIdentifier ?: selector }

    private fun rebindVideoProfile() {
        camcorderTorchOff()
        flashEnabled = false
        boundMode = null
        bindCurrentMode(preferCurrentVideoCamera = true)
    }

    private fun videoProfileQualities(info: () -> CameraInfo): List<Quality> = try {
        Recorder.getVideoCapabilities(info()).getSupportedQualities(DynamicRange.SDR)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Exception) {
        if (!failure.isRecoverableCameraVideoFailure()) throw failure
        logVideoSessionFailure(CameraVideoAttemptStage.SessionSupport, failure)
        emptyList()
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
        if (!cameraSwitchEnabled) return
        camcorderTorchOff()
        frontCamera = !frontCamera
        pendingRebindZoom = 1f
        handoffZoomRange = null
        requestedCamera = null
        photoMode = CameraPhotoMode.Standard
        flashEnabled = false
        photoFlash = CameraPhotoFlash.Off
        // Force a rebind: the mode is unchanged, so the cached bound mode would skip it.
        boundMode = null
        bindCurrentMode()
    }

    private inline fun <T> optionalFocusControl(stage: String, operation: () -> T): T? =
        cameraFocusOperationOrNull(
            onUnavailable = { Log.w("BGCamera", "optional_camera_control_unavailable stage=$stage type=${it.javaClass.simpleName}") },
            operation = operation,
        )

    /** Project only observed CameraX state into the rail. Passive reads never rewrite an EV preference. */
    private fun readExposure(bound: Camera, appliedIndex: Int? = null): CameraExposure? =
        optionalFocusControl("exposure_state") {
            val state = bound.cameraInfo.exposureState
            if (!state.isExposureCompensationSupported) return@optionalFocusControl null
            val range = state.exposureCompensationRange
            val exposureRange = range.lower..range.upper
            val index = cameraExposureIndexForBinding(
                supported = true,
                range = exposureRange,
                preferredIndex = appliedIndex ?: state.exposureCompensationIndex,
            ) ?: return@optionalFocusControl null
            CameraExposure(exposureRange, index)
        }

    /** Restore against the current capabilities after CameraX attaches controls to the new binding. */
    private fun applyPendingExposure() {
        val bound = pendingExposureCamera ?: return
        pendingExposureCamera = null
        if (camera !== bound || closing || disposed) return
        val observed = readExposure(bound)
        exposure = observed
        if (observed == null) return
        val key = optionalFocusControl("exposure_identity") { cameraKey(bound.cameraInfo) } ?: return
        val desired = exposurePreference.restoreIndex(key, observed.range) ?: return
        if (desired != observed.index) applyExposure(bound, desired)
    }

    private fun applyExposure(bound: Camera, index: Int) {
        val request = ++exposureRequest
        val future = optionalFocusControl("apply_exposure") { bound.cameraControl.setExposureCompensationIndex(index) }
        if (future == null) {
            exposure = readExposure(bound)
            return
        }
        val observing = optionalFocusControl("observe_exposure") {
            future.addListener({
                if (camera === bound && exposureRequest == request && !closing && !disposed) {
                    val applied = runCatching { future.get() }.getOrNull()
                    exposure = readExposure(bound, applied)
                }
            }, executor)
            true
        }
        if (observing == null && camera === bound && exposureRequest == request && !closing && !disposed) {
            exposure = readExposure(bound)
        }
    }

    fun focusAt(position: Offset) {
        val bound = camera ?: return
        if (!ready || closing || disposed) return
        val view = previewView
        if (position.x !in 0f..<view.width.toFloat() || position.y !in 0f..<view.height.toFloat()) return

        exposure = readExposure(bound)
        val meter = optionalFocusControl("metering_capability") {
            val point = view.meteringPointFactory.createPoint(position.x, position.y)
            val info = bound.cameraInfo
            val autofocus = info.isFocusMeteringSupported(
                FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).build()
            )
            val flags = if (autofocus) FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                else FocusMeteringAction.FLAG_AE
            val action = FocusMeteringAction.Builder(point, flags).build()
            if (info.isFocusMeteringSupported(action)) action to autofocus else null
        }
        if (meter == null) {
            if (exposure != null) {
                focusIndicator = CameraFocusIndicator(position, ++focusRequest, CameraFocusStatus.Unfocused)
                scheduleFocusDismissal()
            }
            return
        }

        val (action, autofocus) = meter
        val request = ++focusRequest
        focusIndicator = CameraFocusIndicator(position, request, CameraFocusStatus.Pending)
        scheduleFocusDismissal()
        fun present(status: CameraFocusStatus) {
            val indicator = focusIndicator
            if (camera === bound && indicator?.request == request && !closing && !disposed) {
                focusIndicator = indicator.copy(status = status)
            }
        }
        val future = optionalFocusControl("start_metering") { bound.cameraControl.startFocusAndMetering(action) }
        if (future == null) {
            present(CameraFocusStatus.Unfocused)
            return
        }
        val observing = optionalFocusControl("observe_metering") {
            future.addListener({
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
                present(status)
            }, executor)
            true
        }
        if (observing == null) present(CameraFocusStatus.Unfocused)
    }

    fun adjustExposure(value: Int) {
        val bound = camera ?: return
        val config = exposure ?: return
        if (!ready || closing || disposed) return
        scheduleFocusDismissal()
        val index = value.coerceIn(config.range)
        if (index == config.index) return
        val key = optionalFocusControl("exposure_identity") { cameraKey(bound.cameraInfo) } ?: return
        exposurePreference.select(key, index)
        exposure = config.copy(index = index)
        applyExposure(bound, index)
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

    fun zoomBy(scale: Float) {
        if (!ready || scale == 1f) return
        zoomAnimation?.cancel()
        queueZoom(zoomRatio, scale)
    }

    fun setZoom(ratio: Float) {
        if (!ready) return
        zoomAnimation?.cancel()
        queueZoom(ratio)
    }

    fun animateZoomTo(ratio: Float, spec: AnimationSpec<Float>) {
        if (!ready || ratio !in zoomShortcuts) return
        zoomAnimation?.cancel()
        // Cross-camera transitions rebind once to the final physical target, not once per animation frame.
        if (switchZoomCameraIfNeeded(ratio)) return
        zoomAnimation = scope.launch {
            animate(zoomRatio, ratio, animationSpec = spec) { value, _ -> queueZoom(value, allowSwitch = false) }
        }
    }

    private fun switchZoomCameraIfNeeded(global: Float): Boolean {
        if (boundZoom == null || !mayRebindForZoom || !global.isFinite() || alternateZooms.isEmpty()) return false
        val base = defaultZoom ?: return false
        val target = alternateZooms.getOrNull(cameraZoomAlternateIndex(base, alternateZooms.map { it.zoom }, global))
        if (target == null && global !in base.global) return false
        if (target == requestedCamera) return false
        handoffZoomRange = zoomRange
        pendingRebindZoom = global
        camcorderTorchOff()
        flashEnabled = false
        photoFlash = CameraPhotoFlash.Off
        requestedCamera = target
        boundMode = null
        bindCurrentMode()
        return true
    }

    private fun queueZoom(ratio: Float, scale: Float = 1f, allowSwitch: Boolean = true) {
        val range = zoomRange ?: return
        val target = cameraZoomTarget(ratio, scale, range.start, range.endInclusive)
        if (allowSwitch && switchZoomCameraIfNeeded(target)) return
        val active = boundZoom?.global ?: return
        val bounded = target.coerceIn(active.start, active.endInclusive)
        if (bounded == zoomRatio) return
        zoomRatio = bounded
        dispatchZoom()
    }

    private fun dispatchZoom() {
        if (!zoomFramePending) {
            zoomFramePending = true
            Choreographer.getInstance().postFrameCallback(zoomFrame)
        }
    }

    private fun applyQueuedZoom(bound: Camera) {
        if (!ready) return
        val active = boundZoom ?: return
        val request = ++zoomWrite
        val target = zoomRatio
        val future = bound.cameraControl.setZoomRatio(active.toLocal(target))
        future.addListener({
            if (camera === bound && !zoomFramePending && zoomWrite == request && zoomRatio == target &&
                runCatching { future.get() }.isFailure) {
                bound.cameraInfo.zoomState.value?.let { zoomRatio = it.zoomRatio * active.intrinsic }
            }
        }, executor)
    }

    private fun stopZoomUpdates() {
        zoomAnimation?.cancel()
        zoomAnimation = null
        if (zoomFramePending) Choreographer.getInstance().removeFrameCallback(zoomFrame)
        zoomFramePending = false
        zoomWrite++
        boundZoom = null
    }

    private var videoTakeFinalizing by mutableStateOf(false)
    val videoShutterState: CameraVideoShutterState
        get() = cameraVideoShutterState(ready, recording || startingRecording, videoTakeFinalizing)

    /** Shutter in photo mode: starts a countdown or cancels a running one. */
    fun shutter() {
        if (mode == CameraCaptureMode.Video) {
            when (videoShutterState) {
                CameraVideoShutterState.Start -> startRecording()
                CameraVideoShutterState.Stop -> stopRecording()
                CameraVideoShutterState.WaitingForPreview, CameraVideoShutterState.Finalizing -> Unit
            }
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
        providerStartup.close()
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
        if (provider != null) bindCurrentMode()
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
        handoffZoomRange = null
        ready = false
        photoBusy = false
        boundMode = null
        pendingExposureCamera = null
        boundPreferredLogical = false
        clearFocusControls()
        stopZoomUpdates()
        forgetPreviewObserver()
        camera = null
        boundPhotoInfo = null
        clearScreenFlash()
        imageCapture = null
        videoCapture = null
        boundVideoProfile = null
        boundVideoSelector = null
        manualVideoProfile = null
        manualVideoProfiles = emptyList()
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
        if (closing || disposed) return
        previewRecovery.retry {
            if (provider == null) start() else bindCurrentMode()
        }
    }

    private fun bindCurrentMode(preferCurrentVideoCamera: Boolean = false) {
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
            lease = previewRecovery.acquire(cameraUseArbiter)
            if (lease == null) {
                onError(context.getString(R.string.camera_error_open))
                return
            }
        }
        val previousGlobalZoom = zoomRatio.takeIf { boundZoom != null }
        val previousFacing = frontCamera
        ready = false
        manualVideoProfile = null
        manualVideoProfiles = emptyList()
        photoBusy = false
        pendingExposureCamera = null
        clearFocusControls()
        stopZoomUpdates()
        clearScreenFlash()
        forgetPreviewObserver()
        previewRecovery.failed = false
        val rotation = attachmentCameraTargetRotation(hostView, previewView)
        val requestAt = requestedAtNs.takeIf { it > 0 } ?: SystemClock.elapsedRealtimeNanos()
        requestedAtNs = 0
        try {
            val preferredCamera = requestedCamera
            val activePreferredCamera = preferredCamera?.takeIf { (mode to it) !in rejectedCameras }
            val requestedPhoto = photoMode.takeIf { mode == CameraCaptureMode.Photo }
            val previousSelector = boundVideoSelector.takeIf { mode == CameraCaptureMode.Video && preferCurrentVideoCamera }
            val videoQualities = mutableMapOf<CameraSelector, List<Quality>>()
            val videoCameraKeys = mutableMapOf<CameraSelector, Any>()
            fun rejectedVideoProfiles(selector: CameraSelector): Set<VideoProfile> =
                videoCameraKeys[selector]?.let(videoPreviewFailures::rejectedProfiles).orEmpty()
            val orderedRearSelectors by lazy { rearBaseSelectors(cameraProvider) }
            fun baseSelectors(front: Boolean): List<CameraSelector> =
                if (front) listOf(CameraSelector.DEFAULT_FRONT_CAMERA) else orderedRearSelectors

            // An explicit photo format was discovered on the current camera, including a default
            // rear fallback. Try it on that same camera before trying another base selector.
            val photoOwner = boundPhotoInfo?.takeIf { info ->
                requestedPhoto != null && requestedPhoto != CameraPhotoMode.Standard &&
                    (frontCamera || mode !in rejectedLogicalPreviewModes) &&
                    info.lensFacing == (if (frontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
            }
            val requestedSelector = activePreferredCamera?.info?.cameraSelector ?: photoOwner?.cameraSelector
                ?: baseSelectors(frontCamera).first()
            val requestedPhotoInfo = if (requestedPhoto != null) {
                runCatching { cameraProvider.getCameraInfo(requestedSelector) }.getOrNull()
            } else null
            fun candidatesFor(
                front: Boolean,
                selector: CameraSelector,
                cameraChoice: CameraChoice? = null,
                useRequestedPhoto: Boolean = false
            ): Sequence<Candidate> = when (mode) {
                CameraCaptureMode.Photo -> sequence {
                    val requested = requestedPhoto?.takeIf {
                        useRequestedPhoto && it != CameraPhotoMode.Standard && it in photoModes &&
                            requestedPhotoInfo != null && (cameraKey(requestedPhotoInfo) to it) !in rejectedPhotoModes
                    }
                    if (requested != null) yield(createCandidate(front, rotation, null, selector, cameraChoice, requested))
                    yieldAll(createPhotoCandidates(cameraProvider, front, rotation, selector, cameraChoice))
                }
                CameraCaptureMode.Video -> {
                    val qualities = if (compactVideo) emptyList() else videoQualities.getOrPut(selector) {
                        videoProfileQualities {
                            cameraProvider.getCameraInfo(selector).also { videoCameraKeys[selector] = it.cameraIdentifier ?: selector }
                        }
                    }
                    val requested = manualVideoPreferences.requested(videoCameraKeys[selector], compactVideo)
                    val profiles = cameraVideoProfileOrder(compactVideo, requested, qualities, rejectedVideoProfiles(selector))
                    profiles.asSequence().flatMap { profile ->
                        cameraVideoCandidatesForProfile(
                            profile = profile,
                            create = { attemptProfile, stabilize ->
                                createCandidate(front, rotation, attemptProfile, selector, cameraChoice, stabilizationEnabled = stabilize)
                            },
                            onRecoverableFailure = ::logVideoConfigurationFailure
                        )
                    }
                }
            }
            val candidates = sequence {
                if (previousSelector != null) {
                    // Try a new quality, or the Auto recovery, on the camera the user was looking through.
                    yieldAll(candidatesFor(frontCamera, previousSelector, activePreferredCamera))
                }
                if (activePreferredCamera != null && activePreferredCamera.info.cameraSelector !== previousSelector) {
                    yieldAll(candidatesFor(frontCamera, activePreferredCamera.info.cameraSelector, activePreferredCamera, true))
                }
                if (activePreferredCamera == null && photoOwner != null) {
                    yieldAll(candidatesFor(frontCamera, requestedSelector, useRequestedPhoto = true))
                }
                for (selector in baseSelectors(frontCamera)) {
                    if (selector === previousSelector) continue
                    if (activePreferredCamera == null && photoOwner != null &&
                        runCatching { cameraProvider.getCameraInfo(selector) }.getOrNull()?.let(::cameraKey) == cameraKey(photoOwner)) continue
                    yieldAll(candidatesFor(frontCamera, selector, useRequestedPhoto = selector === requestedSelector))
                }
                for (selector in baseSelectors(!frontCamera)) yieldAll(candidatesFor(!frontCamera, selector))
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
                        (candidate.profile == null && candidate.photoOutputFormat != CameraPhotoOutputFormat.UltraHdrJpegR && candidate.photoMode in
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
                    tryBindCameraPhotoCandidate {
                        bindCandidate(cameraProvider, candidate, support)
                    }?.let { bound -> candidate to bound }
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
            if (preferredCamera != null && candidate.cameraChoice != preferredCamera) {
                rejectedCameras.add(mode to preferredCamera)
                alternateZooms = alternateZooms.filterNot { it == preferredCamera }
            }
            if (requestedPhoto != null && requestedPhoto != candidate.photoMode) {
                if (requestedPhotoInfo != null) rejectedPhotoModes.add(cameraKey(requestedPhotoInfo) to requestedPhoto)
                onError(context.getString(R.string.camera_photo_mode_unavailable))
            }
            frontCamera = candidate.front
            requestedCamera = candidate.cameraChoice
            if (mode == CameraCaptureMode.Photo) photoMode = candidate.photoMode
            imageCapture = candidate.photo
            videoCapture = candidate.video
            boundVideoProfile = candidate.profile
            boundVideoSelector = candidate.selector.takeIf { candidate.profile != null }
            if (candidate.profile != null) {
                val qualities = videoQualities[candidate.selector] ?: videoProfileQualities { bound.cameraInfo }
                val cameraKey = bound.cameraInfo.cameraIdentifier ?: candidate.selector
                val requested = manualVideoPreferences.requested(cameraKey, compactVideo)
                val rejected = videoPreviewFailures.rejectedProfiles(cameraKey)
                manualVideoProfiles = manualCameraVideoProfiles(qualities, rejected).filterNot {
                    it == requested && requested != candidate.profile
                }
                if (manualVideoPreferences.rejectIfNotBound(cameraKey, requested, candidate.profile)) {
                    onError(context.getString(R.string.camera_video_profile_unavailable))
                } else {
                    manualVideoProfile = requested
                }
            }
            refreshVideoBudget()
            boundMode = mode
            boundPreferredLogical = !candidate.front && candidate.cameraChoice == null &&
                candidate.selector !== CameraSelector.DEFAULT_BACK_CAMERA &&
                orderedRearSelectors.size > 1 && isLogicalCamera(bound.cameraInfo) == true
            camera = bound
            exposure = readExposure(bound)
            pendingExposureCamera = bound
            boundPhotoInfo = if (mode == CameraCaptureMode.Photo) {
                runCatching { cameraProvider.getCameraInfo(candidate.selector) }.getOrDefault(bound.cameraInfo)
            } else null
            supportsZsl = mode == CameraCaptureMode.Photo && bound.cameraInfo.isZslSupported
            flashAvailable = bound.cameraInfo.hasFlashUnit()
            refreshPhotoFlash()
            val actual = zoomCapabilities(bound.cameraInfo, if (frontCamera) 1f else
                candidate.cameraChoice?.zoom?.intrinsic ?: 1f)
            boundZoom = actual
            val selected = candidate.cameraChoice
            val baseZoom = defaultZoom
            if (selected != null && (actual == null || baseZoom == null || !cameraZoomCanJoin(baseZoom, actual) ||
                    pendingRebindZoom?.let { it !in actual.global } == true)) {
                rejectedCameras.add(mode to selected)
                requestedCamera = null
                boundMode = null
                bindCurrentMode()
                return
            }
            if (selected != null && actual != null) {
                alternateZooms = alternateZooms.map { if (it == selected) it.copy(zoom = actual) else it }
                requestedCamera = alternateZooms.firstOrNull { it.info.cameraIdentifier == selected.info.cameraIdentifier }
            }
            if (selected == null) {
                defaultZoom = actual
                alternateZooms = if (!frontCamera && actual != null && isLogicalCamera(bound.cameraInfo) == false &&
                    actual.global.start >= 1f) alternateZoomChoices(cameraProvider, bound.cameraInfo, actual)
                else emptyList()
            }
            val restore = pendingRebindZoom ?: previousGlobalZoom.takeIf { previousFacing == frontCamera }
            pendingRebindZoom = null
            zoomRatio = actual?.let {
                cameraZoomTarget(
                    restore ?: (bound.cameraInfo.zoomState.value?.zoomRatio ?: 1f) * it.intrinsic,
                    1f, it.global.start, it.global.endInclusive,
                )
            } ?: 1f
            watchPreview(candidate.view, requestAt)
        } catch (cancellation: CancellationException) {
            closeBinding()
            throw cancellation
        } catch (failure: Exception) {
            pendingRebindZoom = null
            handoffZoomRange = null
            closeBinding()
            if (mode == CameraCaptureMode.Video && !failure.isRecoverableCameraVideoFailure()) throw failure
            if (mode == CameraCaptureMode.Video) {
                Log.e("BGCamera", "video_camera_open_failed type=${failure.javaClass.simpleName}")
            }
            previewRecovery.failed = true
            onError(context.getString(R.string.camera_error_open))
        }
    }

    private fun zoomCapabilities(info: CameraInfo, intrinsic: Float): CameraZoomRange? =
        info.zoomState.value?.let { cameraZoomRange(intrinsic, it.minZoomRatio, it.maxZoomRatio) }

    /** Unknown capability does not enable cross-camera zoom. */
    private fun isLogicalCamera(info: CameraInfo): Boolean? =
        runCatching {
            Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.let { CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA in it }
        }.getOrNull()

    private fun rearBaseSelectors(provider: ProcessCameraProvider): List<CameraSelector> {
        val fallback = CameraSelector.DEFAULT_BACK_CAMERA
        val defaultInfo = runCatching { provider.getCameraInfo(fallback) }.getOrNull()
        val defaultIsLogical = defaultInfo?.let(::isLogicalCamera)
        val available = sequence {
            yieldAll(runCatching { provider.availableCameraInfos }.getOrDefault(emptyList()))
        }.mapNotNull { info ->
            val id = info.cameraIdentifier ?: return@mapNotNull null
            if (info.lensFacing != CameraSelector.LENS_FACING_BACK) return@mapNotNull null
            RearCameraBaseCandidate(
                id = id,
                selector = info.cameraSelector,
                logical = isLogicalCamera(info),
                intrinsic = runCatching { info.intrinsicZoomRatio }.getOrNull(),
            )
        }
        return cameraRearBaseSelectors(
            fallback, defaultInfo?.cameraIdentifier, defaultIsLogical, available,
            logicalPreviewRejected = mode in rejectedLogicalPreviewModes,
        )
    }

    private fun alternateZoomChoices(
        provider: ProcessCameraProvider,
        primary: CameraInfo,
        default: CameraZoomRange,
    ): List<CameraChoice> {
        val primaryId = primary.cameraIdentifier ?: return emptyList()
        return provider.availableCameraInfos.asSequence()
            .filter { it.lensFacing == CameraSelector.LENS_FACING_BACK &&
                it.cameraIdentifier != null && it.cameraIdentifier != primaryId }
            .distinctBy { it.cameraIdentifier }
            .mapNotNull { info ->
                val intrinsic = runCatching { info.intrinsicZoomRatio }.getOrNull()
                    ?.takeIf { it.isFinite() && it > 0f && it != 1f } ?: return@mapNotNull null
                val range = zoomCapabilities(info, intrinsic) ?: return@mapNotNull null
                CameraChoice(info, range).takeIf { choice ->
                    rejectedCameras.none { (rejectedMode, rejected) ->
                        rejectedMode == mode && rejected.info.cameraIdentifier == choice.info.cameraIdentifier
                    } && cameraZoomCanJoin(default, range)
                }
            }.sortedBy { it.zoom.intrinsic }.toList()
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
        val cameraChoice: CameraChoice?,
        val photoMode: CameraPhotoMode,
        val extensions: ExtensionsManager?,
        val stabilizationEnabled: Boolean,
        val photoOutputFormat: CameraPhotoOutputFormat = CameraPhotoOutputFormat.SdrJpeg,
        private val photoSessionConfig: SessionConfig? = null
    ) {
        val output = photo ?: checkNotNull(video)
        val config = photoSessionConfig ?: photoMode.extension?.let { extension ->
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

    enum class VideoProfile(val quality: Quality, val bitrate: Int, private val fps: Int?, val resolutionLabel: String?) {
        Uhd(Quality.UHD, 28_000_000, null, "4K"),
        FullHd(Quality.FHD, 10_000_000, 30, "1080p"),
        Hd(Quality.HD, 5_000_000, 30, "720p"),
        Sd(Quality.SD, 2_500_000, null, "SD"),
        Compact(Quality.HD, 2_500_000, null, null);

        val frameRate: Range<Int>?
            get() = fps?.let { Range(it, it) }
    }

    private fun cameraSelector(front: Boolean) =
        if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

    private fun createPhotoCandidates(
        provider: ProcessCameraProvider,
        front: Boolean,
        rotation: Int,
        selector: CameraSelector,
        cameraChoice: CameraChoice?
    ): Sequence<Candidate> {
        val view = newPreviewView()
        val preview = Preview.Builder()
            .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
            .setTargetRotation(rotation)
            .build().also { it.setSurfaceProvider(view.surfaceProvider) }
        val cameraInfo = runCatching { provider.getCameraInfo(selector) }.getOrNull()
        val outputs = if (cameraInfo != null) {
            cameraPhotoOutputCandidates(
                experimentEnabled = context.getSharedPreferences("camera_experiments", Context.MODE_PRIVATE).getBoolean("ultra_hdr", false),
                cameraInfo = cameraInfo,
                preview = preview,
                extensionsEnabled = false
            ) { format ->
                ImageCapture.Builder()
                    .setCaptureMode(CameraPhotoMode.Standard.captureMode)
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                    .setTargetRotation(rotation)
                    .setOutputFormat(format)
                    .build()
            }
        } else emptyList()
        val candidates = outputs.ifEmpty {
            listOfNotNull(runCatching {
                CameraPhotoOutputCandidate(
                    CameraPhotoOutputFormat.SdrJpeg,
                    ImageCapture.Builder().setCaptureMode(CameraPhotoMode.Standard.captureMode)
                        .setFlashMode(ImageCapture.FLASH_MODE_OFF).setTargetRotation(rotation).build()
                )
            }.getOrNull())
        }
        return candidates.asSequence().map { output ->
            Candidate(
                front = front,
                selector = selector,
                view = view,
                preview = preview,
                photo = output.imageCapture,
                video = null,
                profile = null,
                cameraChoice = cameraChoice,
                photoMode = CameraPhotoMode.Standard,
                extensions = null,
                stabilizationEnabled = false,
                photoOutputFormat = output.format,
                photoSessionConfig = output.sessionConfig
            )
        }
    }

    private fun createCandidate(
        front: Boolean,
        rotation: Int,
        profile: VideoProfile?,
        selector: CameraSelector = cameraSelector(front),
        cameraChoice: CameraChoice? = null,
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
        return Candidate(front, selector, view, preview, photo, video, profile, cameraChoice, photoMode, extensions, stabilize)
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
                applyPendingExposure()
                previewWatchdog.cancel()
                if (!measured) {
                    measured = true
                    handoffZoomRange = null
                    if (boundZoom != null) dispatchZoom()
                    val elapsed = (SystemClock.elapsedRealtimeNanos() - requestAtNs) / 1_000_000L
                    Log.i("BGCamera", "attachment_first_frame_ms=$elapsed mode=$mode front=$frontCamera")
                    discoverPhotoModes()
                }
            } else {
                watchForPreviewGap(allowManualVideoFallback = !measured)
            }
        }
        previewObserver = observer
        watchForPreviewGap(allowManualVideoFallback = true)
        view.previewStreamState.observe(lifecycleOwner, observer)
    }

    private fun watchForPreviewGap(allowManualVideoFallback: Boolean = false) {
        if (ready || closing || previewObserver == null || activeTake != null || photoBusy) return
        val generation = session.generation
        previewWatchdog.arm {
            if (generation == session.generation && !ready && !closing && activeTake == null && !photoBusy) {
                if (mode == CameraCaptureMode.Video) Log.e("BGCamera", "video_preview_timeout")
                cancelCountdown()
                val videoCameraKey = if (allowManualVideoFallback && mode == CameraCaptureMode.Video) {
                    camera?.cameraInfo?.cameraIdentifier ?: boundVideoSelector
                } else null
                if (videoCameraKey != null && videoPreviewFailures.record(videoCameraKey, manualVideoProfile, boundVideoProfile)) {
                    // A successful bind is not a usable session until Preview starts streaming.
                    manualVideoPreferences.set(videoCameraKey, null)
                    manualVideoProfile = null
                    pendingRebindZoom = zoomRatio
                    boundMode = null
                    onError(context.getString(R.string.camera_video_profile_unavailable))
                    bindCurrentMode(preferCurrentVideoCamera = true)
                    return@arm
                }
                val alternate = requestedCamera
                if (alternate != null) {
                    rejectedCameras.add(mode to alternate)
                    requestedCamera = null
                    pendingRebindZoom = zoomRatio
                    boundMode = null
                    bindCurrentMode()
                    return@arm
                }
                // The newly preferred logical candidate may bind yet never stream on this mode.
                // Fall back once using the existing deadline, rather than retrying the same black preview.
                if (boundPreferredLogical && rejectedLogicalPreviewModes.add(mode)) {
                    pendingRebindZoom = zoomRatio
                    boundMode = null
                    bindCurrentMode()
                    return@arm
                }
                closeBinding()
                previewRecovery.failed = true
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
        videoTakeFinalizing = true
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
        videoTakeFinalizing = false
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

/** A just-replaced PreviewView can still be detached at the next bind. Its host stays on the correct display. */
internal fun attachmentCameraTargetRotation(host: View, preview: View): Int =
    host.display?.rotation ?: preview.display?.rotation ?: Surface.ROTATION_0

/** Recorder SDR qualities for the currently bound camera, not properties of the device as a whole. */
internal fun manualCameraVideoProfiles(
    qualities: List<Quality>,
    rejected: Set<CameraCaptureController.VideoProfile> = emptySet(),
): List<CameraCaptureController.VideoProfile> = CameraCaptureController.VideoProfile.entries.filter {
    it.resolutionLabel != null && it.quality in qualities && it !in rejected
}

internal fun cameraVideoProfileOrder(
    compact: Boolean,
    requested: CameraCaptureController.VideoProfile?,
    qualities: List<Quality>,
    rejected: Set<CameraCaptureController.VideoProfile> = emptySet(),
): List<CameraCaptureController.VideoProfile> {
    if (compact) return listOf(CameraCaptureController.VideoProfile.Compact)
    return (listOfNotNull(requested) + listOf(
        CameraCaptureController.VideoProfile.FullHd,
        CameraCaptureController.VideoProfile.Hd,
    )).filter { it.resolutionLabel != null && it.quality in qualities && it !in rejected }.distinct() +
        CameraCaptureController.VideoProfile.Compact
}

/** Session-local intent: a different camera's Auto/fallback never erases a manual resolution. */
internal class CameraManualVideoPreferences {
    private val byCamera = mutableMapOf<Any, CameraCaptureController.VideoProfile>()

    fun requested(cameraKey: Any?, compact: Boolean = false): CameraCaptureController.VideoProfile? =
        if (compact || cameraKey == null) null else byCamera[cameraKey]

    fun set(cameraKey: Any, profile: CameraCaptureController.VideoProfile?) {
        if (profile == null) byCamera.remove(cameraKey) else byCamera[cameraKey] = profile
    }

    /** Reject only an attempted manual choice on the lens that actually bound. */
    fun rejectIfNotBound(
        cameraKey: Any,
        requested: CameraCaptureController.VideoProfile?,
        actual: CameraCaptureController.VideoProfile?,
    ): Boolean {
        if (requested == null || requested == actual || requested != byCamera[cameraKey]) return false
        set(cameraKey, null)
        return true
    }
}

/** A manually bound quality whose preview never streamed must not be retried by Auto on that camera. */
internal class CameraVideoPreviewFailures {
    private val profilesByCamera = mutableMapOf<Any, MutableSet<CameraCaptureController.VideoProfile>>()

    fun record(
        cameraKey: Any,
        requested: CameraCaptureController.VideoProfile?,
        bound: CameraCaptureController.VideoProfile?,
    ): Boolean = requested != null && requested == bound &&
        profilesByCamera.getOrPut(cameraKey) { mutableSetOf() }.add(requested)

    fun rejectedProfiles(cameraKey: Any): Set<CameraCaptureController.VideoProfile> =
        profilesByCamera[cameraKey].orEmpty()
}
