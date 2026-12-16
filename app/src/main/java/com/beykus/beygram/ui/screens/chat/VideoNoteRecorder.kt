package com.beykus.beygram.ui.screens.chat

import android.Manifest
import com.beykus.beygram.playback.CoexistenceAction
import com.beykus.beygram.ui.design.styledShape
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Outline
import android.media.MediaMetadataRetriever
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.StatFs
import android.os.SystemClock
import android.util.Range
import android.util.Rational
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.graphics.SurfaceTexture
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.TorchState
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.ResolutionInfo
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalPersistentRecording
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.R
import com.beykus.beygram.data.media.VideoNoteSensorTap
import com.beykus.beygram.diagnostics.recordAppEvent
import com.beykus.beygram.diagnostics.report.EventKind
import com.beykus.beygram.diagnostics.report.Severity
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.data.media.VideoMessageSettings
import com.beykus.beygram.data.media.VideoNoteBackendDispatcher
import com.beykus.beygram.data.media.VideoNoteBackendSelection
import com.beykus.beygram.data.media.VideoNoteCaptureRequest
import com.beykus.beygram.data.media.VideoNoteCaptureResult
import com.beykus.beygram.data.media.VideoNoteDestinationSnapshot
import com.beykus.beygram.data.media.isValidFor
import com.beykus.beygram.data.media.VideoNoteBackendFactory
import com.beykus.beygram.data.media.VideoNoteBackendSession
import com.beykus.beygram.data.media.camera.note.gpu.GpuVideoNoteBackendFactory
import com.beykus.beygram.data.media.camera.note.gpu.GpuVideoNoteLifecycleRegistration
import com.beykus.beygram.data.media.camera.note.gpu.canStartGpuVideoNote
import com.beykus.beygram.data.media.camera.note.gpu.isCurrentGpuVideoNoteLifecycleCallback
import com.beykus.beygram.data.media.camera.note.gpu.GpuVideoNotePreviewOutput
import com.beykus.beygram.data.media.camera.note.gpu.GpuResourceReleaseTimeoutException
import com.beykus.beygram.data.media.camera.note.gpu.GPU_VIDEO_NOTE_MAX_CAPTURE_MS
import com.beykus.beygram.data.media.camera.note.gpu.GpuCaptureTimingSource
import com.beykus.beygram.data.media.camera.note.gpu.GpuCaptureDiagnosticLifecycle
import com.beykus.beygram.data.media.camera.note.gpu.toDiagnosticEntry
import com.beykus.beygram.data.media.VideoNoteDiagnostics
import com.beykus.beygram.data.media.VideoNoteCameraSurvey
import com.beykus.beygram.data.media.VideoNoteSourceQuality
import com.beykus.beygram.data.media.VideoNoteUseCaseGeometry
import com.beykus.beygram.data.media.videoNoteUseCaseGeometrySummary
import com.beykus.beygram.data.media.VideoNoteFpsCheck
import com.beykus.beygram.data.media.VideoNoteFpsDecision
import com.beykus.beygram.data.media.VideoNoteStatus
import com.beykus.beygram.data.media.previewFrameRateFor
import com.beykus.beygram.data.media.yesNoUnknown
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.media.VideoQualityPreset
import com.beykus.beygram.data.media.videoMirrorToggleSupported
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.UUID
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

private const val NORMAL_MAX_DURATION_MS = 60_000L
private const val LONG_MAX_DURATION_MS = 3_600_000L
private const val MIN_DURATION_SECONDS = 1
private const val SIDE_PX = 480
/** Сдвиг пальца влево, после которого отпускание отменяет запись. */
private const val CANCEL_DRAG_DP = 96f
private const val TAG = "BeyGramRecorder"
// The FPS check settles a pending open (5 s) and then waits for the close callback (2 s).
private const val FPS_CHECK_RELEASE_TIMEOUT_MS = 8_000L
private const val GPU_CAPTURE_ORIGIN_TIMEOUT_NS = 15_000_000_000L
private const val GPU_PREVIEW_TIMEOUT_MS = 8_000L
private const val GPU_PREVIEW_RELEASE_TIMEOUT_MS = 20_000L
internal fun videoNoteRecordingDurationLimitMs(
    settings: VideoMessageSettings,
    usingGpu: Boolean = settings.gpuVideoNotesEnabled
): Long = when {
    usingGpu -> GPU_VIDEO_NOTE_MAX_CAPTURE_MS
    settings.longRecordingEnabled -> LONG_MAX_DURATION_MS
    else -> NORMAL_MAX_DURATION_MS
}
/** The GPU deadline and UI progress share the capture origin; encoder/preview warmup is not recorded time. */
internal fun gpuVideoNoteElapsedMs(originNs: Long?, nowNs: Long, limitMs: Long): Long =
    originNs?.let { ((nowNs - it) / 1_000_000L).coerceIn(0L, limitMs) } ?: 0L

/** The same owner performs the terminal action or starts the real capture clock, never both. */
internal suspend fun watchGpuVideoNoteOrigin(
    timing: GpuCaptureTimingSource,
    nowNs: () -> Long,
    ownsTake: () -> Boolean,
    onOrigin: (Long) -> Unit,
    onStartupFailure: () -> Unit,
) {
    val waitingSince = nowNs()
    while (ownsTake()) {
        currentCoroutineContext().ensureActive()
        val origin = timing.captureOriginNs
        if (origin != null) {
            onOrigin(origin)
            return
        }
        if (timing.captureFailedBeforeOrigin || nowNs() - waitingSince >= GPU_CAPTURE_ORIGIN_TIMEOUT_NS) {
            onStartupFailure()
            return
        }
        delay(100L)
    }
}

/** Post-origin worker completion may happen well before the duration cap (camera loss or codec failure). */
internal suspend fun watchGpuVideoNoteCompletion(
    timing: GpuCaptureTimingSource,
    originNs: Long,
    limitMs: Long,
    nowNs: () -> Long,
    ownsTake: () -> Boolean,
    onElapsed: (Long) -> Unit,
    onFinish: () -> Unit,
) {
    while (ownsTake()) {
        currentCoroutineContext().ensureActive()
        val elapsed = gpuVideoNoteElapsedMs(originNs, nowNs(), limitMs)
        onElapsed(elapsed)
        if (timing.captureTerminated || elapsed >= limitMs) {
            onFinish()
            return
        }
        delay(100L)
    }
}

internal fun gpuVideoNoteNeedsPreview(previewRequested: Boolean, cameraInterrupted: Boolean): Boolean =
    previewRequested || cameraInterrupted

/** Кадр обрезается по кругу при обработке (маска в VideoNoteProcessor), поэтому запись кружков включена. */
internal const val VIDEO_NOTE_RECORDING_ENABLED = true

internal val videoNotePermissions = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

internal fun videoNoteAllowed(context: Context): Boolean =
    videoNotePermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

/** Куда отправить кружок. Фиксируется в момент начала записи, а не при финализации CameraX, которая может прийти позже. */
internal data class VideoNoteDestination(
    val chatId: Long,
    val topicId: Long,
    val accountId: String,
    val replyToMessageId: Long?
)

internal fun VideoNoteDestination.captureSnapshot() = VideoNoteDestinationSnapshot(
    chatId = chatId,
    topicId = topicId,
    accountId = accountId,
    replyToMessageId = replyToMessageId
)

/** Одна запись: пишется или уже останавливается и ждёт финализации CameraX. */
private class VideoTake(val file: File, val settings: VideoMessageSettings, val sessionName: String, val destination: VideoNoteDestination) {
    var discard = false
    var recording: Recording? = null
    var gpuSelection: VideoNoteBackendSelection? = null
    var gpuRequested = false
    var gpuStarted = false
    val gpuDiagnosticLifecycle = GpuCaptureDiagnosticLifecycle(
        enabled = settings.diagnosticsEnabled && settings.gpuVideoNotesEnabled
    )
    var gpuFinalizationStarted = false
    var gpuResult: VideoNoteCaptureResult? = null
    var previewFirst = false
    var stopRequested = false
}

private data class GpuUiSurface(val surface: Surface, val width: Int, val height: Int, val generation: Long)

private fun Throwable.hasGpuCleanupTimeout(): Boolean = generateSequence(this) { it.cause }
    .any { it is GpuResourceReleaseTimeoutException }

internal sealed interface GpuLegacyStart {
    data object Started : GpuLegacyStart
    data class NotStarted(
        val failure: Throwable?,
        val retryRequired: Boolean,
        val insufficientStorage: Boolean = false
    ) : GpuLegacyStart
}

/**
 * A prepared GPU session owns the camera lease until [releaseGpu] acknowledges cleanup. The
 * existing take may enter the legacy CameraX path only after that acknowledgement and a disk
 * check for the actual legacy duration. Never carry the single-clip GPU budget
 * into a legacy take. A failed release keeps the same identity and reports a retry.
 */
internal suspend fun <T> releaseGpuThenStartLegacy(
    take: T,
    settings: VideoMessageSettings,
    releaseGpu: suspend () -> Throwable?,
    availableBytes: () -> Long,
    startLegacy: suspend (take: T, durationLimitMs: Long) -> Boolean
): GpuLegacyStart {
    val releaseFailure = releaseGpu()
    // A non-interruptible CameraX/GL release may return only after the gesture was cancelled.
    currentCoroutineContext().ensureActive()
    if (releaseFailure is CancellationException) throw releaseFailure
    if (releaseFailure != null) {
        return GpuLegacyStart.NotStarted(
            failure = releaseFailure,
            retryRequired = releaseFailure.hasGpuCleanupTimeout()
        )
    }
    val durationLimitMs = videoNoteRecordingDurationLimitMs(settings, usingGpu = false)
    val requiredBytes = videoPeakStorageBytes(videoCameraBitrate(settings), durationLimitMs / 1000)
    val freeBytes = runCatching(availableBytes).getOrElse {
        return GpuLegacyStart.NotStarted(failure = it, retryRequired = false)
    }
    if (freeBytes < requiredBytes) {
        return GpuLegacyStart.NotStarted(failure = null, retryRequired = false, insufficientStorage = true)
    }
    return if (startLegacy(take, durationLimitMs)) GpuLegacyStart.Started
    else GpuLegacyStart.NotStarted(failure = null, retryRequired = false)
}

/** Cancellation during a startup failure's suspending fallback still belongs to the startup job. */
internal suspend fun runGpuVideoNoteStartup(onCancellation: suspend () -> Unit, start: suspend () -> Unit) {
    try {
        start()
    } catch (cancelled: CancellationException) {
        withContext(NonCancellable) { onCancellation() }
        throw cancelled
    }
}

/** Explicit cleanup retry when the prepared GPU lease cannot prove that its camera was released. */
internal fun gpuLegacyFailureMessage(cleanupUnconfirmed: Boolean, fallback: GpuLegacyStart.NotStarted): Int =
    when {
        cleanupUnconfirmed || fallback.retryRequired -> R.string.video_note_gpu_cleanup_failed
        fallback.insufficientStorage -> R.string.recorder_storage_low
        else -> R.string.recorder_start_failed
    }

/** Запись кружка через CameraX: квадратный кадр по центру (ViewPort 1:1). Отпускание отправляет, сдвиг влево отменяет. */
internal class VideoNoteRecorder(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val scope: CoroutineScope,
    private val currentSettings: () -> VideoMessageSettings,
    /** Назначение читается в момент создания записи, поэтому позднее состояние композиции на него не влияет. */
    private val currentDestination: () -> VideoNoteDestination,
    /** Сырая запись готова к экспорту: обработку выполняет VideoNoteExportCenter, переживая выход из чата. */
    private val onTakeReady: (raw: File, settings: VideoMessageSettings, sessionName: String, previewFirst: Boolean, destination: VideoNoteDestination, gpuDirectResult: VideoNoteCaptureResult?) -> Unit,
    private val onError: (String) -> Unit,
    /** Политика записи выставляется в [press] синхронно, до открытия камеры; снимается при любом выходе из активной записи. */
    private val onCoexistence: (CoexistenceAction?) -> Unit = {}
) {
    val previewView = configureCircularVideoNotePreview(PreviewView(context))
    var active by mutableStateOf(false)
        private set
    var locked by mutableStateOf(false)
        private set
    var canceling by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set
    val durationLimitMs: Long get() = maxDurationMs
    /** Выбор камеры живёт внутри одной записи: каждая запись начинается с фронтальной камеры, а если её нет, с основной. */
    var preferFrontCamera by mutableStateOf(true)
        private set
    /** Переключатель показывается, только если на устройстве есть и фронтальная, и основная камера. */
    var canSwitchCamera by mutableStateOf(false)
        private set
    /** Запись фактически началась: CameraX сообщил о Start. До этого переключать камеру нельзя. */
    var started by mutableStateOf(false)
        private set
    /** Подсветка привязана к выбранной камере: torch для камер с фонариком, экран — для фронтальной без него. */
    var lightMode by mutableStateOf(VideoNoteLightMode.Unavailable)
        private set
    var lightEnabled by mutableStateOf(false)
        private set
    /** Кратность зума текущей камеры. Жест масштабирования меняет её до и во время записи; при смене камеры сбрасывается к 1x. */
    var zoomRatio by mutableFloatStateOf(1f)
        private set
    /** True only while the opted-in GPU renderer owns the round preview surface. */
    var gpuPreviewVisible by mutableStateOf(false)
        private set
    var gpuPreviewFinalizing by mutableStateOf(false)
        private set

    private var provider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    /** Привязанная камера: нужна для управления зумом, после отвязки обнуляется. */
    private var camera: Camera? = null
    /** Диапазон FPS, зашитый в текущий VideoCapture на этапе создания: пересоздать его без обрыва записи нельзя. */
    private var captureFpsRange: Range<Int>? = null
    private var captureFpsDecision: VideoNoteFpsDecision? = null
    /** What the preview asked for; logged next to the recording range so a mismatch is visible. */
    private var previewFpsRange: IntRange? = null
    private var captureCameraId: String? = null
    private var captureSourceSize: Pair<Int, Int>? = null
    /** Actual CameraX stream/crop rectangles, as opposed to the requested SD/HD plan. */
    private var previewGeometry: String? = null
    private var videoGeometry: String? = null
    private var captureQuality: VideoNoteSourceQuality? = null
    /** Only a freshly created HD Recorder can retry with default aspect; persistent recording is never rebuilt mid-take. */
    private var capturePrefersFourThree = false
    private var captureFourThreeFallback = false
    /** Persistent-запись не отвязывается от VideoCapture при перепривязке камеры. Если устройство её не умеет, переключение скрывается. */
    private var persistentSupported = true
    private var take: VideoTake? = null
    private var legacyFallbackTake: VideoTake? = null
    private var gpuStartJob: Job? = null
    private var gpuPreviewGeneration = 0L
    private val gpuPreviewSurface = MutableStateFlow<GpuUiSurface?>(null)
    // Read-only ownership boundary for the caller. A released gesture can still own the recorder until Finalize.
    internal val cameraInUse: Boolean get() = active || take != null
    private var timer: Job? = null
    private var startedAt = 0L
    private var maxDurationMs = NORMAL_MAX_DURATION_MS
    private var attempt = 0
    /** Callback от старой камеры не должен включать подсветку уже после переключения/закрытия. */
    private var lightRequest = 0
    private val lightLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onPause(owner: LifecycleOwner) { clearLight() }
        override fun onStop(owner: LifecycleOwner) { clearLight() }
    }

    init {
        lifecycleOwner.lifecycle.addObserver(lightLifecycleObserver)
        if (VIDEO_NOTE_RECORDING_ENABLED) probeCameras()
    }

    private fun probeCameras() {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            canSwitchCamera = runCatching {
                val cameraProvider = future.get()
                cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) && cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
            }.getOrDefault(false)
        }, ContextCompat.getMainExecutor(context))
    }

    /** Текущий фонарик управляется через CameraX, без отдельного CameraManager и конкурирующей камеры. */
    fun toggleLight() {
        if (!active || !started || camera == null || lightMode == VideoNoteLightMode.Unavailable) return
        requestLight(!lightEnabled)
    }

    private fun requestLight(enabled: Boolean) {
        val bound = camera ?: return
        val mode = lightMode
        if (mode == VideoNoteLightMode.Unavailable) return
        val token = ++lightRequest
        lightEnabled = enabled
        if (mode != VideoNoteLightMode.Torch) return
        val future = try {
            bound.cameraControl.enableTorch(enabled)
        } catch (error: Exception) {
            onTorchFailure(bound, token, enabled, error)
            return
        }
        future.addListener({
            val failure = runCatching { future.get() }.exceptionOrNull()
            if (failure != null) onTorchFailure(bound, token, enabled, failure)
        }, ContextCompat.getMainExecutor(context))
    }

    private fun onTorchFailure(bound: Camera, token: Int, enabling: Boolean, cause: Throwable) {
        // Ignore callbacks from a replaced camera or superseded torch requests.
        if (token != lightRequest || camera !== bound) return
        Log.w(TAG, "video_note_torch_failed front=$preferFrontCamera enabling=$enabling", cause)
        if (!enabling) {
            // A rejected disable request does not prove the lamp is off. When CameraX
            // has not published OFF, keep the button lit so users can retry.
            lightEnabled = bound.cameraInfo.torchState.value != TorchState.OFF
            if (lightEnabled) onError(context.getString(R.string.recorder_light_off_failed))
            return
        }
        if (preferFrontCamera) {
            // Some front cameras report a flash unit but reject torch for VideoCapture.
            lightMode = VideoNoteLightMode.Screen
            lightEnabled = true
        } else {
            lightEnabled = false
            onError(context.getString(R.string.recorder_light_failed))
        }
    }

    /** Сброс токена защищает от поздних ответов enableTorch при смене камеры и завершении записи. */
    private fun clearLight(resetMode: Boolean = false) {
        val bound = camera
        val hadTorch = lightMode == VideoNoteLightMode.Torch && bound != null
        val token = ++lightRequest
        lightEnabled = false
        if (hadTorch && bound != null) {
            try {
                val future = bound.cameraControl.enableTorch(false)
                future.addListener({
                    val failure = runCatching { future.get() }.exceptionOrNull()
                    if (failure != null) onTorchFailure(bound, token, enabling = false, cause = failure)
                }, ContextCompat.getMainExecutor(context))
            } catch (error: Exception) {
                onTorchFailure(bound, token, enabling = false, cause = error)
            }
        }
        if (resetMode) lightMode = VideoNoteLightMode.Unavailable
    }

    /** Смена камеры только во время записи: один Recorder и VideoCapture живут всю запись, при переключении перепривязывается та же пара. */
    fun switchCamera() {
        val cameraProvider = provider ?: return
        val capture = videoCapture ?: return
        val current = take ?: return
        if (!active || !started || !canSwitchCamera || !persistentSupported) return
        val previousSelector = if (preferFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        // hasCamera/getCameraInfo умеют бросаться, поэтому весь этап capability-проверок тоже внутри try.
        var unbound = false
        val previouslyLit = lightEnabled
        try {
            val targetFront = !preferFrontCamera
            val selector = if (targetFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            if (!cameraProvider.hasCamera(selector)) return
            // FPS у capture задан на этапе создания; если целевая камера такой диапазон не поддерживает, переключение запрещаем:
            // пересоздать capture без обрыва persistent-записи нельзя.
            val captureFps = captureFpsRange
            if (captureFps != null) {
                val targetSupported = cameraProvider.getCameraInfo(selector).supportedFrameRateRanges.map { it.lower..it.upper }
                val compatible = targetSupported.any { range -> range.first <= captureFps.lower && captureFps.upper <= range.last }
                if (!compatible) {
                    Log.i(TAG, "video_camera_switch_refused fps=$captureFps supported=$targetSupported")
                    VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_switch_refused))
                    onError(context.getString(R.string.recorder_camera_switch_failed))
                    return
                }
            }
            if (captureFps != null && captureFps.upper >= 50) {
                val size = captureSourceSize
                val selectedQuality = captureQuality
                val targetInfo = cameraProvider.getCameraInfo(selector)
                if (size == null || selectedQuality == null || !VideoNoteCameraSurvey.compatibleHighFpsSwitch(
                        context, targetInfo, selectedQuality, size, captureFps.lower..captureFps.upper
                    )) {
                    Log.i(TAG, "video_camera_switch_refused incompatible high-FPS quality/stream")
                    VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_switch_refused))
                    onError(context.getString(R.string.recorder_camera_switch_failed))
                    return
                }
            }
            Log.i(TAG, "video_camera_switch_started front=$targetFront")
            zoomRatio = 1f
            unbindCamera()
            unbound = true
            bind(cameraProvider, selector, current.settings, capture)
            preferFrontCamera = targetFront
            if (previouslyLit && lightMode != VideoNoteLightMode.Unavailable) requestLight(true)
            Log.i(TAG, "video_camera_switched front=$preferFrontCamera")
            // Timestamps of different camera devices are not comparable: measure the new camera on its own.
            if (sensorTap.isActive()) sensorTap.begin()
            VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_switched,
                context.getString(if (preferFrontCamera) R.string.camera_facing_front else R.string.camera_facing_back),
                previewFpsRange?.let { "${it.first}..${it.last}" } ?: context.getString(R.string.camera_report_range_default)))
        } catch (failure: Exception) {
            Log.e(TAG, "video_camera_switch_failed", failure)
            VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_switch_failed, failure.javaClass.simpleName))
            if (!unbound) {
                // Камера ещё привязана: сбоила только проверка, запись продолжается без изменений.
                onError(context.getString(R.string.recorder_camera_switch_failed))
                return
            }
            val restored = runCatching { bind(cameraProvider, previousSelector, current.settings, capture) }
            if (restored.isSuccess) {
                // Запись продолжается с прежней камерой: persistent-запись пережила отвязку, кадр возвращён.
                if (previouslyLit && lightMode != VideoNoteLightMode.Unavailable) requestLight(true)
                onError(context.getString(R.string.recorder_camera_switch_failed))
                return
            }
            Log.e(TAG, "video_camera_restore_failed", restored.exceptionOrNull())
            // Привязанной камеры нет: аварийно завершаем запись, иначе persistent Recording ждёт кадров,
            // таймер продолжает тикать, а пользователь получает пустой клип и зависший интерфейс.
            current.discard = true
            active = false
            onCoexistence(null)
            locked = false
            canceling = false
            started = false
            timer?.cancel()
            timer = null
            requestStop(current)
            recordRecordingFailure("camera_switch", failure)
            onError(context.getString(R.string.recorder_camera_switch_aborted))
        }
    }

    /** Нажатие: камера открывается асинхронно, запись начинается, когда она готова. */
    fun press() {
        if (active || take != null) return
        if (VideoNoteExportGate.busy) {
            // Шлюз процесс-глобальный: экспорт прошлой записи продолжается даже из другого чата или после пересоздания экрана.
            onError(context.getString(R.string.recorder_processing_busy))
            return
        }
        // The opt-in camera FPS check may still hold a lens after leaving settings: recording wins,
        // but CameraX binds only after the check has closed that lens.
        val stoppingCheck = VideoNoteFpsCheck.cancelForRecording()
        val settings = currentSettings()
        val gpuDestinationSnapshot = if (settings.gpuVideoNotesEnabled) currentDestination() else null
        Log.i(TAG, "video_start_requested preset=${settings.preset} long=${settings.longRecordingEnabled}")
        maxDurationMs = videoNoteRecordingDurationLimitMs(settings)
        // Проверяем пиковый объём: RAW с камеры и перекодированные сегменты живут на диске одновременно.
        val requiredBytes = videoPeakStorageBytes(videoCameraBitrate(settings), (maxDurationMs + 999L) / 1000L)
        if (StatFs(context.filesDir.absolutePath).availableBytes < requiredBytes) {
            recordAppEvent(EventKind.UI, "video_note_storage_low", "Кружок: мало места на устройстве", Severity.WARNING)
            onError(context.getString(R.string.recorder_storage_low))
            return
        }
        active = true
        onCoexistence(CoexistenceAction.RecordVideoNote)
        locked = false
        canceling = false
        started = false
        clearLight(resetMode = true)
        zoomRatio = 1f
        capturePrefersFourThree = false
        captureFourThreeFallback = false
        elapsedMs = 0L
        val current = ++attempt
        if (settings.gpuVideoNotesEnabled) {
            canSwitchCamera = false
            gpuPreviewVisible = true
            gpuPreviewFinalizing = false
            val startGpu = { if (active && current == attempt) beginGpuTake(current, settings, checkNotNull(gpuDestinationSnapshot)) }
            if (stoppingCheck != null) scope.launch {
                withTimeoutOrNull(FPS_CHECK_RELEASE_TIMEOUT_MS) { stoppingCheck.join() }
                startGpu()
            } else startGpu()
            return
        }
        if (stoppingCheck != null) {
            scope.launch {
                withTimeoutOrNull(FPS_CHECK_RELEASE_TIMEOUT_MS) { stoppingCheck.join() }
                if (active && current == attempt) openCamera(current, settings)
            }
        } else openCamera(current, settings)
    }

    private fun openCamera(current: Int, settings: VideoMessageSettings) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            // Ответ камеры от более раннего нажатия игнорируется, чтобы не начать вторую запись.
            if (!active || current != attempt) return@addListener
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                canSwitchCamera = videoSwitchCameraAvailable(
                    persistentSupported,
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA),
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                )
                // Каждая запись начинается с фронтальной камеры; без неё — с основной.
                val startSelector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else CameraSelector.DEFAULT_BACK_CAMERA
                preferFrontCamera = startSelector == CameraSelector.DEFAULT_FRONT_CAMERA
                try {
                    val preferred = createCapture(cameraProvider, startSelector, settings, allowFourThree = true)
                    videoCapture = preferred
                    bind(cameraProvider, startSelector, settings, preferred)
                } catch (bindFailure: Exception) {
                    // Some cameras cannot bind an HD 4:3 VideoCapture together with Preview.
                    // Do not fail the entire recording: retry ONCE with the original CameraX
                    // aspect policy, before a persistent Recording is started.
                    if (!videoNoteShouldRetryDefaultAspect(capturePrefersFourThree, bindFailure)) throw bindFailure
                    Log.w(TAG, "video_fov_4_3_unavailable_fallback", bindFailure)
                    cameraProvider.unbindAll()
                    camera = null
                    val fallback = createCapture(cameraProvider, startSelector, settings, allowFourThree = false)
                    videoCapture = fallback
                    bind(cameraProvider, startSelector, settings, fallback)
                    captureFourThreeFallback = true
                }
                startRecording(settings)
            } catch (failure: Exception) {
                Log.e(TAG, "video_camera_open_failed")
                recordRecordingFailure("camera_open", failure)
                fail(context.getString(R.string.recorder_camera_open_failed))
            }
        }, ContextCompat.getMainExecutor(context))
    }

    /** Жест масштабирования: множитель пальцев умножается на текущий зум и ограничивается диапазоном камеры. */
    fun zoomBy(scale: Float) {
        val bound = camera ?: return
        applyZoom(bound, zoomRatio * scale)
    }

    internal fun onGpuPreviewSurfaceAvailable(surface: Surface, width: Int, height: Int): Long {
        val previous = gpuPreviewSurface.value
        val generation = ++gpuPreviewGeneration
        gpuPreviewSurface.value = GpuUiSurface(surface, width, height, generation)
        take?.let { current ->
            if (current.gpuStarted && !current.gpuFinalizationStarted && previous != null && previous.generation != generation) {
                current.discard = true
                current.stopRequested = true
                active = false
                started = false
                onCoexistence(null)
                timer?.cancel()
                timer = null
                finishGpuTake(current, cancel = true)
            }
        }
        return generation
    }

    /** Returns a worker-owned detach handle; callers keep SurfaceTexture alive until it completes. */
    internal fun onGpuPreviewSurfaceDestroyed(generation: Long): Future<Boolean>? {
        if (gpuPreviewSurface.value?.generation == generation) gpuPreviewSurface.value = null
        val current = take ?: return null
        val selection = current.gpuSelection ?: return null
        val release = (selection.session as? GpuVideoNotePreviewOutput)?.releasePreviewSurface(generation)
        if (release != null && current.gpuStarted && !current.gpuFinalizationStarted) {
            current.discard = true
            current.stopRequested = true
            active = false
            started = false
            onCoexistence(null)
            timer?.cancel()
            timer = null
            finishGpuTake(current, cancel = true)
        }
        return release
    }

    private fun finishGpuDiagnostic(current: VideoTake, cancelled: Boolean, failed: Boolean) {
        current.gpuDiagnosticLifecycle.finish(cancelled = cancelled, failed = failed) { status ->
            val message = if (status == VideoNoteStatus.CANCELLED) {
                "GPU take cancelled before a deliverable result"
            } else {
                "GPU take failed before a deliverable result"
            }
            VideoNoteDiagnostics.append(current.sessionName, message, status)
        }
    }

    private fun beginGpuTake(currentAttempt: Int, settings: VideoMessageSettings, destination: VideoNoteDestination) {
        if (!active || currentAttempt != attempt) return
        // A queued gesture can outlive the screen lifecycle (for example while waiting for a
        // cancelled FPS probe). Treat it as a cancelled start before creating files or a session.
        if (!canStartGpuVideoNote(lifecycleOwner.lifecycle.currentState)) {
            active = false
            started = false
            gpuPreviewVisible = false
            gpuPreviewFinalizing = false
            timer?.cancel()
            timer = null
            onCoexistence(null)
            return
        }
        val sessionName = UUID.randomUUID().toString()
        val rawDirectory = File(context.noBackupFilesDir, "uploads").resolve(sessionName)
        if (!rawDirectory.mkdirs()) {
            fail(context.getString(R.string.recorder_start_failed))
            return
        }
        val current = VideoTake(rawDirectory.resolve("video-note.mp4"), settings, sessionName, destination).apply {
            gpuRequested = true
        }
        take = current
        val lifecycleRegistration = GpuVideoNoteLifecycleRegistration(lifecycleOwner) {
            finishGpuDiagnostic(current, cancelled = true, failed = false)
            if (isCurrentGpuVideoNoteLifecycleCallback(currentAttempt, attempt, current, take)) {
                val startup = gpuStartJob
                if (startup != null) {
                    startup.cancel()
                } else if (current.gpuStarted) {
                    current.discard = true
                    current.stopRequested = true
                    active = false
                    started = false
                    timer?.cancel()
                    timer = null
                    onCoexistence(null)
                    finishGpuTake(current, cancel = true)
                }
            }
        }
        val request = VideoNoteCaptureRequest(
            output = current.file,
            settings = settings,
            destination = destination.captureSnapshot(),
            sessionId = sessionName
        )
        val dispatcher = VideoNoteBackendDispatcher(
            legacyFactory = VideoNoteBackendFactory { error("Legacy video-note capture remains owned by VideoNoteRecorder") },
            gpuFactory = { GpuVideoNoteBackendFactory(context, lifecycleOwner, lifecycleRegistration) },
            gpuAvailability = { GpuVideoNoteBackendFactory(context, lifecycleOwner).availability(it) }
        )
        // Enter the cancellation guard before a same-gesture release can cancel this job.
        val startup = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var selection: VideoNoteBackendSelection? = null
            runGpuVideoNoteStartup(onCancellation = {
                finishGpuDiagnostic(current, cancelled = true, failed = false)
                try {
                    lifecycleRegistration.cancel()
                    withContext(Dispatchers.IO) { runCatching { selection?.cancelBeforeStart() } }
                } finally {
                    withContext(Dispatchers.Main.immediate) {
                        try {
                            current.file.parentFile?.deleteRecursively()
                        } finally {
                            resetGpuStartupIfOwned(currentAttempt, current)
                        }
                    }
                }
            }) {
                try {
                    val preparedSelection = withContext(Dispatchers.IO) {
                        runInterruptible { dispatcher.prepareGpuOnly(request) }
                    }
                    selection = preparedSelection
                    current.gpuSelection = preparedSelection
                    if (!active || currentAttempt != attempt) throw CancellationException("GPU take was cancelled during preparation")

                    val previewOutput = preparedSelection.session as? GpuVideoNotePreviewOutput
                        ?: error("GPU session has no masked preview output")
                    val deadline = SystemClock.elapsedRealtime() + GPU_PREVIEW_TIMEOUT_MS
                    var attached = false
                    while (!attached) {
                        val remainingMs = deadline - SystemClock.elapsedRealtime()
                        check(remainingMs > 0) { "Timed out waiting for the GPU preview Surface" }
                        val preview = withTimeoutOrNull(remainingMs) { gpuPreviewSurface.filterNotNull().first() }
                            ?: error("Timed out waiting for the GPU preview Surface")
                        val attach = previewOutput.attachPreviewSurface(
                            preview.surface, preview.width, preview.height, preview.generation
                        ) ?: error("GPU preview Surface attach was rejected")
                        val applied = try {
                            withContext(Dispatchers.IO) {
                                runInterruptible { attach.get(remainingMs, TimeUnit.MILLISECONDS) }
                            }
                        } catch (cancelled: CancellationException) {
                            attach.cancel(true)
                            throw cancelled
                        }
                        if (!active || currentAttempt != attempt) throw CancellationException("GPU take was cancelled before start")
                        attached = applied && gpuPreviewSurface.value?.generation == preview.generation
                    }

                    // Claim the fixed backend before codec/microphone startup. Any subsequent failure
                    // is visible and cancels GPU; it cannot silently switch to the CameraX recorder.
                    val timing = checkNotNull(preparedSelection.session as? GpuCaptureTimingSource)
                    current.gpuStarted = true
                    preparedSelection.start()
                    current.gpuDiagnosticLifecycle.beginRecording {
                        VideoNoteDiagnostics.beginGpu(context, sessionName, settings)
                    }
                    gpuStartJob = null
                    waitForGpuRecordingOrigin(currentAttempt, current, timing)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w(TAG, "gpu_video_note_prestart_fallback", failure)
                    val cleanupUnconfirmed = failure.hasGpuCleanupTimeout()
                    if (canHandOffGpuTake(currentAttempt, current, lifecycleRegistration) &&
                        !current.gpuStarted && selection?.hasStarted != true && !cleanupUnconfirmed
                    ) {
                        val fallbackStart = releaseGpuThenStartLegacy(
                            take = current,
                            settings = current.settings,
                            releaseGpu = {
                                withContext(Dispatchers.IO) {
                                    runCatching { selection?.let { dispatcher.releaseGpuBeforeLegacyFallback(it) {} } }
                                        .exceptionOrNull()
                                }
                            },
                            availableBytes = { StatFs(context.filesDir.absolutePath).availableBytes },
                            startLegacy = { fallbackTake, durationLimitMs ->
                                withContext(Dispatchers.Main.immediate) {
                                    if (canHandOffGpuTake(currentAttempt, current, lifecycleRegistration)) {
                                        current.gpuSelection = null
                                        current.gpuRequested = false
                                        maxDurationMs = durationLimitMs
                                        take = null
                                        legacyFallbackTake = fallbackTake
                                        gpuStartJob = null
                                        gpuPreviewVisible = false
                                        gpuPreviewFinalizing = false
                                        onError(context.getString(R.string.video_note_gpu_fallback, failure.message ?: failure.javaClass.simpleName))
                                        openCamera(currentAttempt, settings)
                                        true
                                    } else false
                                }
                            }
                        )
                        if (fallbackStart is GpuLegacyStart.NotStarted) {
                            withContext(Dispatchers.Main.immediate) {
                                finishGpuDiagnostic(current, cancelled = false, failed = true)
                                current.file.parentFile?.deleteRecursively()
                                if (resetGpuStartupIfOwned(currentAttempt, current)) {
                                    onError(context.getString(
                                        gpuLegacyFailureMessage(cleanupUnconfirmed, fallbackStart)
                                    ))
                                }
                            }
                        }
                    } else {
                        finishGpuDiagnostic(current, cancelled = false, failed = true)
                        lifecycleRegistration.cancel()
                        withContext(NonCancellable + Dispatchers.IO) { runCatching { selection?.cancelBeforeStart() } }
                        withContext(Dispatchers.Main.immediate) {
                            current.file.parentFile?.deleteRecursively()
                            if (resetGpuStartupIfOwned(currentAttempt, current)) {
                                onError(context.getString(
                                    if (cleanupUnconfirmed) R.string.video_note_gpu_cleanup_failed else R.string.recorder_start_failed
                                ))
                            }
                        }
                    }
                }
            }
        }
        if (take === current && !current.gpuStarted && !startup.isCompleted) gpuStartJob = startup
    }

    private fun canHandOffGpuTake(
        currentAttempt: Int,
        current: VideoTake,
        lifecycleRegistration: GpuVideoNoteLifecycleRegistration
    ): Boolean = active && !current.discard && !lifecycleRegistration.hasLifecycleEnded &&
        canStartGpuVideoNote(lifecycleOwner.lifecycle.currentState) &&
        isCurrentGpuVideoNoteLifecycleCallback(currentAttempt, attempt, current, take)

    /** Called only by the startup owner on main; late callbacks cannot clear a newer take. */
    private fun resetGpuStartupIfOwned(currentAttempt: Int, current: VideoTake): Boolean {
        if (!isCurrentGpuVideoNoteLifecycleCallback(currentAttempt, attempt, current, take)) return false
        take = null
        gpuStartJob = null
        gpuPreviewVisible = false
        gpuPreviewFinalizing = false
        active = false
        started = false
        timer?.cancel()
        timer = null
        onCoexistence(null)
        return true
    }

    /** Палец ушёл влево за порог: при отпускании запись будет отменена. */
    fun onDrag(cancelNow: Boolean) {
        canceling = cancelNow
    }

    fun lock() { if (active) { locked = true; canceling = false; Log.i(TAG, "video_recording_locked") } }

    /** Отпускание: [cancel] отменяет запись, иначе кружок уходит в отправку после финализации. */
    fun release(cancel: Boolean) {
        if (!active || locked) return
        Log.i(TAG, "video_recording_released cancel=$cancel elapsedMs=$elapsedMs")
        active = false
        onCoexistence(null)
        canceling = false
        timer?.cancel()
        timer = null
        val current = take
        if (gpuStartJob != null && (current == null || current.gpuRequested && !current.gpuStarted)) {
            current?.discard = true
            gpuStartJob?.cancel()
            if (!cancel) onError(context.getString(R.string.recorder_too_short))
            return
        }
        if (current?.gpuStarted == true) {
            current.discard = current.discard || cancel
            current.stopRequested = true
            current.previewFirst = false
            finishGpuTake(current, cancel = current.discard)
            return
        }
        if (current == null) {
            // Камера ещё открывается: записи пока нет. Отпускание без отмены сообщает о короткой записи, а не теряет нажатие.
            unbindCamera()
            legacyFallbackTake?.file?.parentFile?.deleteRecursively()
            legacyFallbackTake = null
            gpuPreviewVisible = false
            if (!cancel) onError(context.getString(R.string.recorder_too_short))
            return
        }
        current.discard = current.discard || cancel
        requestStop(current)
    }

    fun stopLocked() { if (active && locked) stop(preview = true) }

    fun sendLocked() { if (active && locked) stop(preview = false) }

    fun stopForRecovery() { if (active) stop(preview = true) }

    fun discardLocked() {
        if (!active || !locked) return
        take?.discard = true
        stop(preview = false)
    }

    fun dispose() {
        lifecycleOwner.lifecycle.removeObserver(lightLifecycleObserver)
        clearLight()
        val gpuTake = take?.takeIf { it.gpuRequested || it.gpuStarted }
        if (gpuTake != null || gpuStartJob != null) {
            active = false
            started = false
            onCoexistence(null)
            timer?.cancel()
            timer = null
            val startup = gpuStartJob
            val current = gpuTake
            current?.discard = true
            if (startup != null) {
                // The startup coroutine owns cleanup even if it is already awaiting fallback release.
                startup.cancel()
                return
            }
            // Once stop owns terminal cleanup, do not race it with a second cancel/delete path.
            // The finalizer will observe discard and suppress delivery before releasing its file.
            if (!shouldStartGpuDisposeCleanup(current?.gpuFinalizationStarted == true)) return
            val selection = current?.gpuSelection
            if (selection != null) {
                gpuPreviewFinalizing = true
                // Cleanup must outlive the Compose scope being disposed; otherwise cancellation
                // could interrupt the only owner that can release the transferred camera lease.
                scope.launch(NonCancellable + Dispatchers.IO) {
                    val cleanup = runCatching { selection.cancelBeforeStart() }
                    current?.let {
                        finishGpuDiagnostic(it, cancelled = cleanup.isSuccess, failed = cleanup.isFailure)
                    }
                    withContext(Dispatchers.Main.immediate) {
                        current.file.parentFile?.deleteRecursively()
                        if (take === current) {
                            take = null
                            gpuPreviewFinalizing = false
                            gpuPreviewVisible = false
                            onCoexistence(null)
                        }
                    }
                }
            } else if (gpuStartJob == null) {
                current?.let { finishGpuDiagnostic(it, cancelled = true, failed = false) }
                current?.file?.parentFile?.deleteRecursively()
                if (take === current) take = null
                gpuPreviewFinalizing = false
                gpuPreviewVisible = false
            }
            return
        }
        legacyFallbackTake?.file?.parentFile?.deleteRecursively()
        legacyFallbackTake = null
        if (active) stop(preview = true)
        locked = false
        timer?.cancel()
        timer = null
        val current = take
        if (current == null) {
            unbindCamera()
        } else requestStop(current)
        gpuPreviewFinalizing = false
        gpuPreviewVisible = false
    }

    private fun recordStarted() = recordAppEvent(
        kind = EventKind.UI,
        code = "video_note_recording_started",
        text = "Кружок: запись началась",
        attrs = mapOf("persistent" to persistentSupported.toString())
    )

    private fun recordRecordingFailure(stage: String, cause: Exception) = recordAppEvent(
        kind = EventKind.UI,
        code = "video_note_recording_failed",
        text = "Кружок: сбой записи",
        severity = Severity.ERROR,
        attrs = mapOf("stage" to stage, "cause" to cause.javaClass.simpleName)
    )

    private fun fail(message: String) {
        clearLight()
        active = false
        onCoexistence(null)
        locked = false
        canceling = false
        started = false
        gpuPreviewFinalizing = false
        gpuPreviewVisible = false
        timer?.cancel()
        timer = null
        if (take == null) unbindCamera()
        legacyFallbackTake?.file?.parentFile?.deleteRecursively()
        legacyFallbackTake = null
        onError(message)
    }

    private fun stop(preview: Boolean) {
        if (!active) return
        clearLight()
        Log.i(TAG, "video_recording_stopping preview=$preview elapsedMs=$elapsedMs")
        active = false
        onCoexistence(null)
        locked = false
        canceling = false
        started = false
        timer?.cancel()
        timer = null
        take?.let { current ->
            current.previewFirst = preview
            if (current.gpuStarted) {
                current.stopRequested = true
                finishGpuTake(current, cancel = current.discard)
            } else if (current.gpuRequested || gpuStartJob != null) {
                current.discard = true
                gpuStartJob?.cancel()
            } else requestStop(current)
        }
    }

    private fun finishGpuTake(current: VideoTake, cancel: Boolean, startupFailed: Boolean = false) {
        if (current.gpuFinalizationStarted) return
        current.gpuFinalizationStarted = true
        val selection = current.gpuSelection
        if (selection == null) {
            finishGpuDiagnostic(current, cancelled = cancel, failed = !cancel)
            current.file.parentFile?.deleteRecursively()
            if (take === current) {
                take = null
                gpuPreviewVisible = false
                active = false
                started = false
                onCoexistence(null)
            }
            return
        }
        gpuPreviewFinalizing = true
        scope.launchGpuVideoNoteTerminalFinalizer {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    if (cancel) {
                        // A startup timeout may be stuck in codec work: signal its existing
                        // interruptible close before waiting for the camera-release acknowledgement.
                        try {
                            if (startupFailed) selection.session.close()
                        } finally {
                            selection.cancelBeforeStart()
                        }
                        null
                    } else {
                        val result = selection.session.stop()
                        val timing = (selection.session as? GpuCaptureTimingSource)?.captureTiming
                        if (current.settings.diagnosticsEnabled && timing != null) {
                            VideoNoteDiagnostics.append(current.sessionName, timing.toDiagnosticEntry())
                        }
                        result to (timing?.cameraInterrupted == true)
                    }
                }
            }
            withContext(Dispatchers.Main.immediate) {
                val stillCurrent = take === current
                current.gpuSelection = null
                if (stillCurrent) {
                    timer?.cancel()
                    timer = null
                    take = null
                    gpuStartJob = null
                    gpuPreviewFinalizing = false
                    gpuPreviewVisible = false
                    active = false
                    started = false
                    locked = false
                    canceling = false
                    onCoexistence(null)
                }
                if (startupFailed) {
                    val report = stillCurrent && !current.discard
                    finishGpuDiagnostic(current, cancelled = !report, failed = report)
                    current.file.parentFile?.deleteRecursively()
                    if (report) onError(context.getString(R.string.recorder_start_failed))
                    return@withContext
                }
                outcome.fold(
                    onSuccess = { capture ->
                        if (capture == null || !shouldDeliverGpuVideoNoteResult(
                                cancelRequested = cancel,
                                discarded = current.discard,
                                stillCurrent = stillCurrent
                            )) {
                            finishGpuDiagnostic(current, cancelled = true, failed = false)
                            current.file.parentFile?.deleteRecursively()
                        } else {
                            val (result, cameraInterrupted) = capture
                            val valid = result.isValidFor(current.file, minimumDurationMs = MIN_DURATION_SECONDS * 1000L)
                            if (!valid) {
                                finishGpuDiagnostic(current, cancelled = false, failed = true)
                                current.file.parentFile?.deleteRecursively()
                                onError(context.getString(R.string.recorder_save_failed))
                            } else {
                                current.gpuResult = result
                                // No auto-send for a partial take, even if the original gesture was tap-and-send.
                                val preview = gpuVideoNoteNeedsPreview(current.previewFirst, cameraInterrupted)
                                onTakeReady(current.file, current.settings, current.sessionName,
                                    preview, current.destination, result)
                                if (cameraInterrupted) onError(context.getString(R.string.video_note_gpu_interrupted_preview))
                            }
                        }
                    },
                    onFailure = { failure ->
                        val discarded = cancel || current.discard || !stillCurrent
                        finishGpuDiagnostic(current, cancelled = discarded, failed = !discarded)
                        current.file.parentFile?.deleteRecursively()
                        if (!discarded) {
                            recordRecordingFailure("gpu_capture", failure as? Exception ?: RuntimeException(failure))
                            onError(context.getString(R.string.recorder_save_failed))
                        }
                    }
                )
            }
        }
    }

    private fun requestStop(current: VideoTake) {
        if (current.stopRequested) return
        clearLight()
        current.stopRequested = true
        // Results after this point belong to finalization, not to the recorded file.
        sensorTap.stop()
        current.recording?.stop()
    }

    /** Localized light source for the diagnostics report; never claims that a torch was on. */
    private fun lightSourceLabel(): String = context.getString(when (lightMode) {
        VideoNoteLightMode.Torch -> R.string.vn_light_torch
        VideoNoteLightMode.Screen -> R.string.vn_light_screen
        VideoNoteLightMode.Unavailable -> R.string.vn_light_unavailable
    })

    /**
     * Одно правило и для превью, и для записи: иначе отправленный кружок расходится с тем, что видно при съёмке.
     * До API 33 переключателя нет, и фронтальная запись отражается как превью PreviewView.
     */
    private fun mirrorMode(settings: VideoMessageSettings): Int =
        if (settings.mirrorFrontCamera || !videoMirrorToggleSupported()) MirrorMode.MIRROR_MODE_ON_FRONT_ONLY else MirrorMode.MIRROR_MODE_OFF

    /** Пара Recorder и VideoCapture создаётся один раз на запись: persistent-запись требует, чтобы при смене камеры она не пересоздавалась. */
    private fun createCapture(
        cameraProvider: ProcessCameraProvider,
        selector: CameraSelector,
        settings: VideoMessageSettings,
        allowFourThree: Boolean
    ): VideoCapture<Recorder> {
        val side = when (settings.preset) {
            VideoQualityPreset.Standard -> 384
            VideoQualityPreset.High -> 480
            VideoQualityPreset.Maximum -> 640
            VideoQualityPreset.Custom -> settings.customSide
        }
        val bitrate = videoCameraBitrate(settings)
        val requestedQuality = if (side > 480) Quality.HD else Quality.SD
        val supportedFps = cameraProvider.getCameraInfo(selector).supportedFrameRateRanges
        captureCameraId = VideoNoteCameraSurvey.cameraId(cameraProvider.getCameraInfo(selector))
        // Camera2 normal ranges and H.264 capabilities constrain claims, but cannot guarantee
        // Preview+VideoCapture session combinations or low-light exposure behaviour.
        // The settings screen's diagnostics call the same function, so both always agree.
        val plan = VideoNoteCameraSurvey.recordingPlan(
            context, settings, captureCameraId, supportedFps.map { it.lower..it.upper },
            cameraProvider.getCameraInfo(selector)
        )
        val decision = plan.decision
        val quality = if (plan.quality == VideoNoteSourceQuality.SD) Quality.SD else requestedQuality
        captureSourceSize = plan.width to plan.height
        captureQuality = plan.quality
        val chosenFps = decision.selected
        val fpsRange = chosenFps?.let { Range(it.first, it.last) }
        captureFpsDecision = decision
        Log.i(TAG, "video_fps requested=${decision.requested} selected=$chosenFps cause=${decision.cause} quality=$quality")
        // HD commonly negotiates a 16:9 stream. A square ViewPort then discards
        // more horizontal pixels than a 4:3 source. Prefer 4:3 only for HD at
        // normal <=30 FPS: forcing it at 60 FPS could invalidate the FPS plan.
        // Recorder.setAspectRatio can reject an unsupported combination at bind,
        // so openCamera retries with CameraX's original default aspect once.
        capturePrefersFourThree = allowFourThree && videoNotePreferFourThreeCapture(plan.quality, chosenFps)
        val qualitySelector = QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(quality))
        val recorderBuilder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .setTargetVideoEncodingBitRate(bitrate)
        if (capturePrefersFourThree) recorderBuilder.setAspectRatio(AspectRatio.RATIO_4_3)
        val captureBuilder = VideoCapture.Builder(recorderBuilder.build())
        // Запись фронтальной камеры отражается так же, как превью: отправленный кружок совпадает с тем, что видно при записи.
        captureBuilder.setMirrorMode(mirrorMode(settings))
        if (fpsRange != null) captureBuilder.setTargetFrameRate(fpsRange)
        captureFpsRange = fpsRange
        if (settings.diagnosticsEnabled) attachSensorTap(captureBuilder)
        return captureBuilder.build()
    }

    /** Привязывает превью и уже созданный capture к выбранной камере. При переключении вызывается повторно с тем же capture. */
    private fun bind(
        cameraProvider: ProcessCameraProvider,
        selector: CameraSelector,
        settings: VideoMessageSettings,
        capture: VideoCapture<Recorder>
    ) {
        val supportedFps = cameraProvider.getCameraInfo(selector).supportedFrameRateRanges
        // The preview follows the recording range instead of re-deciding from the raw request:
        // a preview asking for 60 next to a 30 FPS recording used to be possible here.
        val chosenFps = previewFrameRateFor(
            captureFpsRange?.let { it.lower..it.upper },
            supportedFps.map { it.lower..it.upper }
        )
        previewFpsRange = chosenFps
        val fpsRange = chosenFps?.let { Range(it.first, it.last) }
        val previewBuilder = Preview.Builder()
        previewBuilder.setMirrorMode(mirrorMode(settings))
        if (fpsRange != null) previewBuilder.setTargetFrameRate(fpsRange)
        val preview = previewBuilder.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val rotation = previewView.display?.rotation ?: Surface.ROTATION_0
        val group = UseCaseGroup.Builder()
            .addUseCase(preview)
            .addUseCase(capture)
            .setViewPort(ViewPort.Builder(Rational(1, 1), rotation).setScaleType(ViewPort.FILL_CENTER).build())
            .build()
        val bound = cameraProvider.bindToLifecycle(lifecycleOwner, selector, group)
        camera = bound
        if (settings.diagnosticsEnabled) {
            // Query AFTER binding: requested Quality and the 1:1 ViewPort do not tell us
            // which stream dimensions/crops CameraX actually negotiated on this device.
            previewGeometry = videoNoteUseCaseGeometrySummary(useCaseGeometry(preview.resolutionInfo))
            videoGeometry = videoNoteUseCaseGeometrySummary(useCaseGeometry(capture.resolutionInfo))
            take?.let { recordBoundGeometry(it.sessionName) } // Camera switch during an existing take.
        } else {
            previewGeometry = null
            videoGeometry = null
        }
        lightMode = videoNoteLightMode(selector == CameraSelector.DEFAULT_FRONT_CAMERA,
            runCatching { bound.cameraInfo.hasFlashUnit() }.getOrDefault(false))
        lightEnabled = false
        applyZoom(bound, zoomRatio)
    }

    private fun useCaseGeometry(info: ResolutionInfo?): VideoNoteUseCaseGeometry? {
        info ?: return null
        val bounds = info.cropRect
        val size = info.resolution
        return VideoNoteUseCaseGeometry(
            size.width, size.height, bounds.left, bounds.top, bounds.right, bounds.bottom,
            info.rotationDegrees
        )
    }

    /** These are CameraX output-stream crops; they do not establish the optical sensor FOV. */
    private fun recordBoundGeometry(sessionName: String) {
        val unknown = context.getString(R.string.vn_entry_usecase_geometry_unknown)
        VideoNoteDiagnostics.append(sessionName,
            context.getString(R.string.vn_entry_usecase_geometry, "Preview", previewGeometry ?: unknown))
        VideoNoteDiagnostics.append(sessionName,
            context.getString(R.string.vn_entry_usecase_geometry, "VideoCapture", videoGeometry ?: unknown))
    }

    private fun unbindCamera() {
        clearLight(resetMode = true)
        provider?.unbindAll()
        camera = null
    }

    /** Диапазон зума берётся у конкретной камеры: ультраширокая и фронтальная имеют разные границы. */
    private fun applyZoom(bound: Camera, ratio: Float) {
        val range = bound.cameraInfo.zoomState.value
        // LiveData may still be empty after bind: never silently skip the initial 1x request.
        // We only know that the request was issued, not that Camera2 applied it. The sensor
        // capture results in diagnostics are the evidence for the actual zoom used.
        zoomRatio = videoNoteZoomTarget(ratio, range?.minZoomRatio, range?.maxZoomRatio)
        bound.cameraControl.setZoomRatio(zoomRatio)
    }

    private fun waitForGpuRecordingOrigin(currentAttempt: Int, current: VideoTake, timing: GpuCaptureTimingSource) {
        timer?.cancel()
        timer = scope.launch {
            watchGpuVideoNoteOrigin(
                timing = timing,
                nowNs = SystemClock::elapsedRealtimeNanos,
                ownsTake = {
                    active && !current.discard && !current.gpuFinalizationStarted &&
                        isCurrentGpuVideoNoteLifecycleCallback(currentAttempt, attempt, current, take)
                },
                onOrigin = { origin ->
                    started = true
                    startGpuClock(currentAttempt, current, timing, origin)
                    recordStarted()
                },
                onStartupFailure = {
                    // GPU has already claimed this take. Cancel through its sole terminal owner.
                    active = false
                    current.stopRequested = true
                    onCoexistence(null)
                    finishGpuTake(current, cancel = true, startupFailed = true)
                }
            )
        }
    }

    /** GPU starts at the writer's first captured BOOTTIME frame and shares the same cutoff. */
    private fun startGpuClock(currentAttempt: Int, current: VideoTake, timing: GpuCaptureTimingSource, originNs: Long) {
        timer?.cancel()
        val limit = maxDurationMs
        timer = scope.launch {
            watchGpuVideoNoteCompletion(
                timing = timing,
                originNs = originNs,
                limitMs = limit,
                nowNs = SystemClock::elapsedRealtimeNanos,
                ownsTake = {
                    active && !current.discard && !current.gpuFinalizationStarted &&
                        isCurrentGpuVideoNoteLifecycleCallback(currentAttempt, attempt, current, take)
                },
                onElapsed = { elapsedMs = it },
                onFinish = { stop(preview = locked || canceling) },
            )
        }
    }

    /** Legacy starts at CameraX's Start event. */
    private fun startClock() {
        startedAt = SystemClock.elapsedRealtime()
        timer?.cancel()
        timer = scope.launch {
            while (active) {
                elapsedMs = SystemClock.elapsedRealtime() - startedAt
                if (elapsedMs >= maxDurationMs) {
                    stop(preview = locked)
                    break
                }
                delay(100)
            }
        }
    }

    private val sensorTap = VideoNoteSensorTap()

    /** Reads sensor timestamps from the capture results of the real session; the numbers never leave the report. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun attachSensorTap(builder: VideoCapture.Builder<Recorder>) {
        Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                if (!sensorTap.isActive()) return
                val crop = result.get(CaptureResult.SCALER_CROP_REGION)
                sensorTap.record(
                    result.get(CaptureResult.SENSOR_TIMESTAMP), result.get(CaptureResult.SENSOR_EXPOSURE_TIME),
                    crop?.let { "${it.left},${it.top} ${it.width()}x${it.height()}" },
                    if (android.os.Build.VERSION.SDK_INT >= 30) result.get(CaptureResult.CONTROL_ZOOM_RATIO) else null,
                    frameDurationNs = result.get(CaptureResult.SENSOR_FRAME_DURATION),
                    targetFpsRange = result.get(CaptureResult.CONTROL_AE_TARGET_FPS_RANGE)?.let { it.lower..it.upper },
                    aeState = result.get(CaptureResult.CONTROL_AE_STATE),
                    // CONTROL_VIDEO_STABILIZATION_MODE exists since API 21. Only the API 33+
                    // PREVIEW_STABILIZATION value is newer; the key itself must be read on all levels.
                    videoStabilizationMode = result.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE),
                    opticalStabilizationMode = result.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)
                )
            }
        })
    }

    private fun startRecording(settings: VideoMessageSettings) {
        val capture = videoCapture ?: return
        // RAW без маски пишется в no_backup: он не должен попадать в резервные копии и на другое устройство.
        // Замаскированные сегменты обработчик кладёт в filesDir/uploads, как и вложения: кэш система может очистить до отправки.
        val current = legacyFallbackTake?.takeIf { it.settings == settings }?.also { legacyFallbackTake = null }
            ?: run {
                val sessionName = UUID.randomUUID().toString()
                val rawDirectory = File(context.noBackupFilesDir, "uploads").resolve(sessionName).apply { mkdirs() }
                VideoTake(rawDirectory.resolve("video-note.mp4"), settings, sessionName, currentDestination())
            }
        take = current
        VideoNoteDiagnostics.begin(
            context = context,
            sessionId = current.sessionName,
            settings = settings,
            lens = context.getString(if (preferFrontCamera) R.string.camera_facing_front else R.string.camera_facing_back),
            decision = captureFpsDecision,
            previewRange = previewFpsRange,
            supportedRanges = camera?.cameraInfo?.supportedFrameRateRanges?.joinToString { "${it.lower}..${it.upper}" } ?: "?",
            captureBitrate = videoCameraBitrate(settings)
        )
        if (settings.diagnosticsEnabled) {
            VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_light,
                lightSourceLabel(), yesNoUnknown(context, lightEnabled)))
            VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_fov_viewport))
            VideoNoteDiagnostics.append(current.sessionName, context.getString(
                if (captureFourThreeFallback) R.string.vn_entry_fov_capture_aspect_fallback
                else if (capturePrefersFourThree) R.string.vn_entry_fov_capture_aspect_four_three
                else R.string.vn_entry_fov_capture_aspect_default
            ))
            recordBoundGeometry(current.sessionName)
            val (sourceWidth, sourceHeight) = captureSourceSize ?: VideoNoteCameraSurvey.sourceSize(settings)
            VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_source_plan,
                captureQuality?.name ?: "?", sourceWidth, sourceHeight))
            VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_camera, captureCameraId ?: "?", sourceWidth, sourceHeight))
            val manager = context.getSystemService(CameraManager::class.java)
            captureCameraId?.let { id ->
                VideoNoteDiagnostics.append(current.sessionName, VideoNoteCameraSurvey.describeCamera(context, manager, id).take(2600))
            }
            VideoNoteCameraSurvey.thermalLine(context)?.let { VideoNoteDiagnostics.append(current.sessionName, it) }
        }
        try {
            current.recording = prepare(current, persistent = persistentSupported)
            Log.i(TAG, "video_recording_started session=${current.sessionName} persistent=$persistentSupported")
        } catch (failure: Exception) {
            // Persistent-запись нужна только для смены камеры во время записи: без неё кружок пишется как раньше.
            if (!persistentSupported) {
                Log.e(TAG, "video_recording_start_failed session=${current.sessionName}")
                recordRecordingFailure("recording_start", failure)
                take = null
                current.file.parentFile?.deleteRecursively()
                fail(context.getString(R.string.recorder_start_failed))
                return
            }
            Log.i(TAG, "video_persistent_unavailable session=${current.sessionName}")
            persistentSupported = false
            canSwitchCamera = false
            try {
                current.recording = prepare(current, persistent = false)
                Log.i(TAG, "video_recording_started session=${current.sessionName} persistent=false")
            } catch (retryFailure: Exception) {
                Log.e(TAG, "video_recording_start_failed session=${current.sessionName}")
                recordRecordingFailure("recording_start", retryFailure)
                take = null
                current.file.parentFile?.deleteRecursively()
                fail(context.getString(R.string.recorder_start_failed))
                return
            }
        }
    }

    @OptIn(ExperimentalPersistentRecording::class)
    private fun prepare(current: VideoTake, persistent: Boolean): Recording {
        val capture = videoCapture ?: error("VideoCapture не готов")
        val pending = capture.output.prepareRecording(context, FileOutputOptions.Builder(current.file).build())
        if (persistent) pending.asPersistentRecording()
        return pending.withAudioEnabled()
            .start(ContextCompat.getMainExecutor(context)) { event ->
                if (event is VideoRecordEvent.Start && take === current && active) {
                    started = true
                    startClock()
                    recordStarted()
                    if (current.settings.diagnosticsEnabled) sensorTap.begin()
                    VideoNoteDiagnostics.append(current.sessionName, context.getString(R.string.vn_entry_recording_started))
                }
                if (event is VideoRecordEvent.Finalize) onFinalize(current, event)
            }
    }

    private fun onFinalize(current: VideoTake, event: VideoRecordEvent.Finalize) {
        if (take === current) {
            take = null
            unbindCamera()
            // Внеплановый Finalize без stop(): гасим состояние записи, иначе интерфейс остаётся «идёт запись».
            active = false
            onCoexistence(null)
            locked = false
            canceling = false
            started = false
            timer?.cancel()
            timer = null
        }
        val seconds = (event.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt()
        val sensor = sensorTap.finish(captureFpsRange?.upper ?: 30)
        if (current.settings.diagnosticsEnabled) {
            VideoNoteDiagnostics.recordCrop(current.sessionName, sensor?.crop, sensor?.zoom,
                sensor?.firstCrop, sensor?.firstZoom,
                sensor?.cropChanged == true || sensor?.zoomChanged == true)
            VideoNoteDiagnostics.recordSensor(current.sessionName, sensor?.stats, sensor?.truncated == true, sensor?.ae)
            VideoNoteCameraSurvey.thermalLine(context)?.let {
                VideoNoteDiagnostics.append(current.sessionName, it)
            }
        }
        Log.i(TAG, "video_recording_finalized session=${current.file.parentFile?.name} durationSeconds=$seconds error=${event.error} bytes=${current.file.length()}")
        val outcome = videoTakeOutcome(event.error, current.discard, seconds, current.stopRequested)
        VideoNoteDiagnostics.append(
            current.sessionName,
            context.getString(R.string.vn_entry_recording_finalized, seconds, current.file.length(), event.error),
            when (outcome) {
                VideoTakeOutcome.Send -> VideoNoteStatus.PROCESSING
                VideoTakeOutcome.Discarded, VideoTakeOutcome.TooShort -> VideoNoteStatus.DISCARDED
                VideoTakeOutcome.SaveFailed -> VideoNoteStatus.RECORDING_FAILED
            }
        )
        recordAppEvent(
            kind = EventKind.UI,
            code = "video_note_finalized",
            text = "Кружок: запись остановлена, $seconds с",
            severity = if (outcome == VideoTakeOutcome.SaveFailed) Severity.ERROR else Severity.INFO,
            attrs = mapOf("outcome" to outcome.name, "duration_s" to seconds.toString(), "codec_error" to event.error.toString())
        )
        when (outcome) {
            VideoTakeOutcome.Discarded -> current.file.parentFile?.deleteRecursively()
            VideoTakeOutcome.TooShort -> {
                current.file.parentFile?.deleteRecursively()
                onError(context.getString(R.string.recorder_too_short))
            }
            VideoTakeOutcome.SaveFailed -> {
                // Частичный файл после ошибки кодека или внезапного Finalize отправлять нельзя.
                current.file.parentFile?.deleteRecursively()
                onError(context.getString(R.string.recorder_save_failed))
            }
            VideoTakeOutcome.Send -> onTakeReady(current.file, current.settings, current.sessionName, current.previewFirst, current.destination, null)
        }
    }
}

/** Итог завершённой записи. Отдельная политика, чтобы покрывать её юнит-тестами без CameraX. */
internal enum class VideoTakeOutcome { Send, Discarded, TooShort, SaveFailed }

/** Фронтальная камера без фонарика использует свет экрана; задняя без вспышки — недоступна. */
internal enum class VideoNoteLightMode { Unavailable, Torch, Screen }

internal fun videoNoteLightMode(front: Boolean, hasFlashUnit: Boolean): VideoNoteLightMode = when {
    hasFlashUnit -> VideoNoteLightMode.Torch
    front -> VideoNoteLightMode.Screen
    else -> VideoNoteLightMode.Unavailable
}

/**
 * Ошибка важнее отмены: даже отменённая запись с ошибкой кодека не должна отличаться от сломанной.
 * Отправка разрешена только после явного [stopRequested]: внеплановый Finalize без команды пользователя
 * не должен превращаться в отправку, даже если CameraX не сообщил об ошибке.
 */
internal fun CoroutineScope.launchGpuVideoNoteTerminalFinalizer(
    block: suspend CoroutineScope.() -> Unit
): Job = launch(NonCancellable, block = block)

internal fun shouldStartGpuDisposeCleanup(finalizationStarted: Boolean): Boolean = !finalizationStarted

internal fun shouldDeliverGpuVideoNoteResult(
    cancelRequested: Boolean,
    discarded: Boolean,
    stillCurrent: Boolean
): Boolean = !cancelRequested && !discarded && stillCurrent

internal fun videoTakeOutcome(error: Int, discard: Boolean, durationSeconds: Int, stopRequested: Boolean): VideoTakeOutcome = when {
    error != 0 -> VideoTakeOutcome.SaveFailed
    !stopRequested -> VideoTakeOutcome.SaveFailed
    discard -> VideoTakeOutcome.Discarded
    durationSeconds < MIN_DURATION_SECONDS -> VideoTakeOutcome.TooShort
    else -> VideoTakeOutcome.Send
}

/** Переключение камеры доступно только при работающей persistent-записи и наличии обеих камер. */
internal fun videoSwitchCameraAvailable(persistentSupported: Boolean, hasFrontCamera: Boolean, hasBackCamera: Boolean): Boolean =
    persistentSupported && hasFrontCamera && hasBackCamera

/** Видеобитрейт CameraX для пресета: единый источник для качества записи и расчёта места. */
internal fun videoCameraBitrate(settings: VideoMessageSettings): Int = when (settings.preset) {
    VideoQualityPreset.Standard -> 1_000_000
    VideoQualityPreset.High -> 1_400_000
    VideoQualityPreset.Maximum -> 4_000_000
    VideoQualityPreset.Custom -> settings.customVideoBitrateKbps * 1_000
}

/** Пиковый объём на диске: RAW и перекодированные сегменты живут одновременно. Аудио учтено надбавкой 128 кбит/с на каждый поток, сверху запас на контейнер. */
internal fun videoPeakStorageBytes(videoBitrate: Int, durationSeconds: Long): Long {
    val bits = (videoBitrate.toLong() + 128_000L) * durationSeconds
    return bits / 8 * 2 + 256L * 1024L * 1024L
}

/** Запись кружка на экране чата: отмена при уходе из композиции, чтобы камера не оставалась открытой. */
@Composable
internal fun rememberVideoNoteRecorder(
    settings: VideoMessageSettingsStore,
    processingScope: CoroutineScope,
    chatId: Long,
    topicId: Long = 0L,
    accountId: String = com.beykus.beygram.data.tdlib.TdAccountStorageLayout.LEGACY_ACCOUNT_ID,
    replyToMessageId: Long? = null,
    onCoexistence: (CoexistenceAction?) -> Unit = {},
    onError: (String) -> Unit
): VideoNoteRecorder {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val currentChatId by rememberUpdatedState(chatId)
    val currentTopicId by rememberUpdatedState(topicId)
    val currentAccountId by rememberUpdatedState(accountId)
    val currentReplyToMessageId by rememberUpdatedState(replyToMessageId)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnCoexistence by rememberUpdatedState(onCoexistence)
    val recorder = remember(owner, settings, processingScope) {
        lateinit var instance: VideoNoteRecorder
        instance = VideoNoteRecorder(context, owner, processingScope, { settings.settings.value },
            currentDestination = {
                VideoNoteDestination(currentChatId, currentTopicId, currentAccountId, currentReplyToMessageId)
            },
            onTakeReady = { raw, takeSettings, sessionName, previewFirst, destination, gpuDirectResult ->
                VideoNoteExportCenter.enqueue(context.applicationContext, destination.chatId, raw, takeSettings,
                    sessionName, previewFirst, destination.topicId, destination.accountId, destination.replyToMessageId,
                    gpuDirectResult = gpuDirectResult)
            },
            onError = { currentOnError(it) },
            onCoexistence = { action ->
                currentOnCoexistence(action)
                if (action == null) VideoNoteCameraEntry.afterFocusReleased(instance)
            })
        instance
    }
    DisposableEffect(recorder) { onDispose { VideoNoteCameraEntry.dispose(recorder) } }
    return recorder
}

private fun mediaMetadata(file: File): Triple<Int, Int, Int>? = runCatching {
    MediaMetadataRetriever().run {
        try {
            setDataSource(file.absolutePath)
            val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val durationMs = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            Triple(width, height, durationMs?.let { ((it + 999) / 1000).toInt() } ?: 0)
        } finally { release() }
    }
}.getOrNull()

/** Кнопка записи в композере: удержание включает запись, отпускание отправляет, сдвиг влево отменяет. */
@Composable
internal fun VideoNoteRecordButton(recorder: VideoNoteRecorder, enabled: Boolean, onPress: () -> Unit) {
    val palette = beyGramPalette()
    val recording = recorder.active
    val currentOnPress by rememberUpdatedState(onPress)
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(if (recording) palette.danger else palette.surface2)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val cancelPx = CANCEL_DRAG_DP.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    currentOnPress()
                    var dragged = 0f
                    var finished = false
                    try {
                        var pressed = true
                        while (pressed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            dragged = change.position.x - down.position.x
                            recorder.onDrag(dragged < -cancelPx)
                            pressed = change.pressed
                        }
                        finished = true
                    } finally {
                        // Жест, прерванный извне (например, сменой enabled), отменяет запись, а не оставляет её до лимита.
                        recorder.release(cancel = !finished || dragged < -cancelPx)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.Videocam, if (recording) stringResource(R.string.recorder_recording_description) else stringResource(R.string.recorder_start_description),
            tint = if (recording) Color.White else palette.textSecondary, modifier = Modifier.size(22.dp))
    }
}

/** Переключатель камеры на экране записи: виден с открытия экрана, нажимается после фактического старта записи. */
@Composable
internal fun VideoNoteSwitchCameraButton(recorder: VideoNoteRecorder, enabled: Boolean, modifier: Modifier = Modifier) {
    val palette = beyGramPalette()
    Box(
        modifier.size(40.dp).clip(CircleShape).background(palette.surface2)
            .clickable(enabled = enabled, onClick = recorder::switchCamera),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.Cameraswitch,
            stringResource(if (recorder.preferFrontCamera) R.string.recorder_switch_to_back_description else R.string.recorder_switch_to_front_description),
            tint = palette.textSecondary.copy(alpha = if (enabled) 1f else 0.38f),
            modifier = Modifier.size(22.dp)
        )
    }
}

/** Кнопка подсветки доступна рядом с переключением камер, поверх квадрата вне обрезанного кругом превью. */
@Composable
internal fun VideoNoteLightButton(recorder: VideoNoteRecorder, modifier: Modifier = Modifier) {
    val palette = beyGramPalette()
    val available = recorder.lightMode != VideoNoteLightMode.Unavailable
    val enabled = recorder.active && recorder.started && available
    val label = when {
        !available -> R.string.recorder_light_unavailable
        recorder.lightMode == VideoNoteLightMode.Screen && recorder.lightEnabled -> R.string.recorder_screen_light_off
        recorder.lightMode == VideoNoteLightMode.Screen -> R.string.recorder_screen_light_on
        recorder.lightEnabled -> R.string.recorder_torch_off
        else -> R.string.recorder_torch_on
    }
    Box(
        modifier.size(48.dp).clip(CircleShape)
            .background(if (recorder.lightEnabled) Color(0xFFFFD54F) else palette.surface2)
            .clickable(enabled = enabled, onClick = recorder::toggleLight),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (recorder.lightEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
            stringResource(label),
            tint = if (recorder.lightEnabled) Color.Black else palette.textSecondary.copy(alpha = if (enabled) 1f else 0.38f),
            modifier = Modifier.size(22.dp)
        )
    }
}

/** На фронтальной камере временно увеличиваем яркость только текущего окна, без изменения системной настройки. */
@Composable
private fun VideoNoteScreenBrightness(active: Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val activity = remember(context) {
        var current: Context? = context
        var result: Activity? = null
        while (current != null) {
            if (current is Activity) {
                result = current
                break
            }
            current = (current as? ContextWrapper)?.baseContext
        }
        result
    }
    DisposableEffect(activity, owner, active) {
        val window = activity?.window
        val oldBrightness = if (active) window?.attributes?.screenBrightness else null
        var restored = false
        fun restore() {
            if (restored || oldBrightness == null || window == null) return
            restored = true
            val attrs = window.attributes
            attrs.screenBrightness = oldBrightness
            window.attributes = attrs
        }
        if (active && window != null) {
            val attrs = window.attributes
            attrs.screenBrightness = 1f
            window.attributes = attrs
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) restore()
        }
        if (active) owner.lifecycle.addObserver(observer)
        onDispose {
            if (active) owner.lifecycle.removeObserver(observer)
            restore()
        }
    }
}

/** Нижняя панель состояния видеосообщения с явной отменой после фиксации. */
@Composable
internal fun VideoNoteRecordingDock(recorder: VideoNoteRecorder, modifier: Modifier = Modifier, onCancel: () -> Unit) {
    val palette = beyGramPalette()
    val shape = RoundedCornerShape(com.beykus.beygram.ui.design.LocalDesignSystem.current.shapes.composer)
    Row(modifier.height(ComposerButtonSize).clip(shape).background(palette.surface2).padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (recorder.locked) RecordingDiscardButton(onClick = onCancel)
        Spacer(Modifier.size(9.dp).clip(CircleShape).background(palette.danger))
        Icon(Icons.Rounded.Videocam, null, tint = palette.danger, modifier = Modifier.size(19.dp))
        Text(duration((recorder.elapsedMs / 1000).toInt()), color = palette.textPrimary, fontSize = 16.sp)
        Text(
            if (recorder.locked) "" else stringResource(R.string.recorder_swipe_left_hint),
            color = palette.textSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
    }
}

internal data class VideoNoteCircleBounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun videoNoteCircleOutlineBounds(width: Int, height: Int): VideoNoteCircleBounds? {
    if (width <= 0 || height <= 0) return null
    val side = minOf(width, height)
    val left = (width - side) / 2
    val top = (height - side) / 2
    return VideoNoteCircleBounds(left, top, left + side, top + side)
}

internal object CircularVideoNoteOutlineProvider : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        videoNoteCircleOutlineBounds(view.width, view.height)?.let {
            outline.setOval(it.left, it.top, it.right, it.bottom)
        }
    }
}

internal fun configureCircularVideoNotePreview(previewView: PreviewView): PreviewView {
    previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
    previewView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    previewView.outlineProvider = CircularVideoNoteOutlineProvider
    previewView.clipToOutline = true
    return previewView
}

internal fun videoNoteOverlayBackdropColor(screenLight: Boolean): Color =
    if (screenLight) Color.White else Color.Transparent

/** GPU output is displayed from the encoder's masked GL renderer; it does not create a CameraX use case. */
@Composable
private fun GpuVideoNotePreview(recorder: VideoNoteRecorder, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AndroidView(
        factory = {
            TextureView(context).apply {
                isOpaque = false
                outlineProvider = CircularVideoNoteOutlineProvider
                clipToOutline = true
                var generation = 0L
                var outputSurface: Surface? = null
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                        val surface = Surface(surfaceTexture)
                        outputSurface = surface
                        generation = recorder.onGpuPreviewSurfaceAvailable(surface, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                        outputSurface?.let { surface ->
                            generation = recorder.onGpuPreviewSurfaceAvailable(surface, width, height)
                        }
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit

                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                        val oldGeneration = generation
                        val release = recorder.onGpuPreviewSurfaceDestroyed(oldGeneration)
                        val surface = outputSurface
                        outputSurface = null
                        if (release == null) {
                            surface?.release()
                            return true
                        }
                        Thread({
                            var detached = false
                            try {
                                release.get(GPU_PREVIEW_RELEASE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                                detached = true
                            } catch (failure: Exception) {
                                Log.w(TAG, "gpu_preview_surface_release_failed", failure)
                                // Keep both Android Surface objects alive until EGL confirms the
                                // detach. This wait is off the UI thread and retains their owner.
                                detached = runCatching { release.get(); true }.getOrDefault(false)
                            }
                            if (detached) {
                                surface?.release()
                                surfaceTexture.release()
                            }
                        }, "gpu-preview-surface-release").apply { isDaemon = true }.start()
                        // The EGL worker owns the borrowed Surface until the future completes.
                        return false
                    }
                }
            }
        },
        update = { it.clipToOutline = true },
        modifier = modifier
    )
}

/** Экран записи поверх ленты: кадр в круге, кольцо прогресса и подсказки. */
@Composable
internal fun VideoNoteRecordingOverlay(recorder: VideoNoteRecorder, modifier: Modifier = Modifier) {
    val palette = beyGramPalette()
    val screenLight = recorder.lightEnabled && recorder.lightMode == VideoNoteLightMode.Screen
    VideoNoteScreenBrightness(screenLight)
    Column(
        modifier.fillMaxSize()
            .background(videoNoteOverlayBackdropColor(screenLight))
            // Participate in hit testing across the transparent area while leaving the preview's own gestures active.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val progress = (recorder.elapsedMs.toFloat() / recorder.durationLimitMs).coerceIn(0f, 1f)
        // Жест масштабирования на кадре: щипок двумя пальцами меняет зум, пока камера привязана.
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(recorder) {
                detectTransformGestures { _, _, zoom, _ -> recorder.zoomBy(zoom) }
            },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 4.dp.toPx()
                val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                val inset = Offset(stroke / 2, stroke / 2)
                drawArc(if (screenLight) Color.LightGray else palette.divider, startAngle = -90f, sweepAngle = 360f, useCenter = false, topLeft = inset, size = arcSize, style = Stroke(stroke))
                drawArc(palette.danger, startAngle = -90f, sweepAngle = 360f * progress, useCenter = false, topLeft = inset, size = arcSize, style = Stroke(stroke))
            }
            Box(Modifier.fillMaxSize().padding(4.dp).clip(CircleShape).background(VideoNoteBackground), contentAlignment = Alignment.TopCenter) {
                // PreviewView переиспользуется между записями: снимаем его со старого контейнера, иначе addView упадёт.
                if (recorder.gpuPreviewVisible) {
                    GpuVideoNotePreview(recorder, Modifier.fillMaxSize().clip(CircleShape))
                } else {
                    AndroidView(
                        factory = {
                            configureCircularVideoNotePreview(recorder.previewView).also {
                                (it.parent as? ViewGroup)?.removeView(it)
                            }
                        },
                        update = { configureCircularVideoNotePreview(it) },
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
                if (recorder.zoomRatio != 1f) {
                    Text(
                        stringResource(R.string.recorder_zoom_value, recorder.zoomRatio),
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                            .clip(styledShape(10.dp)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            // Обе кнопки вне clip(CircleShape), иначе углы квадрата отсекут hit target.
            VideoNoteLightButton(recorder, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
            if (recorder.canSwitchCamera) {
                VideoNoteSwitchCameraButton(
                    recorder,
                    enabled = recorder.started,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (!recorder.locked) {
            Column(
                modifier = Modifier
                    .clip(styledShape(14.dp))
                    .background(if (screenLight) Color.Transparent else palette.surface.copy(alpha = 0.84f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    when {
                        recorder.gpuPreviewFinalizing -> stringResource(R.string.recorder_gpu_saving)
                        recorder.canceling -> stringResource(R.string.recorder_release_to_cancel)
                        else -> stringResource(R.string.recorder_release_to_send)
                    },
                    color = if (screenLight) Color.Black else palette.textPrimary, fontSize = 14.sp
                )
                Text(stringResource(R.string.recorder_swipe_up_lock), color = if (screenLight) Color.DarkGray else palette.textSecondary, fontSize = 14.sp)
                Text(stringResource(R.string.recorder_swipe_left_cancel), color = if (recorder.canceling) palette.danger else if (screenLight) Color.DarkGray else palette.textSecondary, fontSize = 14.sp)
            }
        }
    }
}

/** Request a wider square field of view for HD while preserving known >=50 FPS combinations.
 * Unknown FPS stays on CameraX defaults; no claim about physical optics is made. */
internal fun videoNotePreferFourThreeCapture(quality: VideoNoteSourceQuality, selectedFrameRate: IntRange?): Boolean =
    quality == VideoNoteSourceQuality.HD && selectedFrameRate != null &&
        selectedFrameRate.last <= 30

/** Only retry incompatible camera configurations. Permission and runtime failures
 * must propagate instead of being misdiagnosed as an unsupported aspect ratio. */
internal fun videoNoteShouldRetryDefaultAspect(preferredFourThree: Boolean, failure: Throwable): Boolean =
    preferredFourThree && failure is IllegalArgumentException

/** Only use the advertised zoom bounds once ZoomState is ready. The first 1x request
 * must still be sent before LiveData publishes its initial value. */
internal fun videoNoteZoomTarget(requested: Float, minimum: Float?, maximum: Float?): Float {
    val fallback = 1f
    val value = if (requested.isFinite()) requested else fallback
    // ZoomState is asynchronous. Do not invent an upper limit of 1× before it arrives.
    if (minimum == null || maximum == null || !minimum.isFinite() ||
        !maximum.isFinite() || minimum <= 0f || maximum < minimum) return value.coerceAtLeast(1f)
    return value.coerceIn(minimum, maximum)
}
