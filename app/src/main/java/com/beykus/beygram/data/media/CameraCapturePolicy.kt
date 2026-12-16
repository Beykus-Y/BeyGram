package com.beykus.beygram.data.media

import java.util.concurrent.CancellationException
import kotlin.math.roundToInt

/** Photo or video preview mode of the in-app camera. Not persisted: every visit starts in photo mode. */
internal enum class CameraCaptureMode { Photo, Video }

/** Countdown choices offered above the shutter. 0 means "no timer". */
internal val cameraTimerOptions = listOf(0, 3, 10)

/** Duration choices for regular videos; the hard Telegram-safe cap stays [CAMERA_VIDEO_HARD_LIMIT_SECONDS]. */
internal val cameraVideoLimitOptions = listOf(15, 60, 600, 3600)
internal const val CAMERA_VIDEO_HARD_LIMIT_SECONDS = 60 * 60
internal const val CAMERA_MIN_VIDEO_DURATION_MS = 1_000L

internal fun cameraNextTimerSeconds(current: Int): Int {
    val index = cameraTimerOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    return cameraTimerOptions[(index + 1) % cameraTimerOptions.size]
}

internal fun cameraVideoLimitSeconds(requested: Int): Int =
    requested.coerceIn(1, CAMERA_VIDEO_HARD_LIMIT_SECONDS)

/** A front camera without a flash unit can only light the scene with the screen; the shutter UI hides the flash button then. */
internal fun cameraFlashAvailable(hasFlashUnit: Boolean): Boolean = hasFlashUnit

/**
 * CameraX resets exposure compensation when the last use case is unbound, which happens on every
 * Photo/Video or camera rebind here. Restore the user's index only inside the range the bound
 * camera currently reports; a different or narrower camera gets it clamped, and a camera without
 * adjustable exposure exposes no control. The source is always CameraX metadata, never a lens table.
 */
internal fun cameraExposureIndexForBinding(
    supported: Boolean,
    range: IntRange,
    preferredIndex: Int?,
): Int? {
    if (!supported || range.first >= range.last) return null
    val neutral = 0.coerceIn(range)
    return (preferredIndex ?: neutral).coerceIn(range)
}

/**
 * A viewer-session preference, not the last hardware reading. A reset, failed apply or a narrow
 * mode may temporarily report a different value without changing what the user selected.
 */
internal class CameraExposurePreference {
    private val selected = mutableMapOf<Any, Int>()

    fun select(camera: Any, index: Int) {
        selected[camera] = index
    }

    fun restoreIndex(camera: Any, currentRange: IntRange): Int? =
        selected[camera]?.let { cameraExposureIndexForBinding(true, currentRange, it) }
}

/**
 * Optional OEM camera controls can disappear between a tap and the CameraX call (disconnect, rebind or
 * permission revocation). Recovery here is local to AF/AE; a required capture failure still reaches its owner.
 */
internal inline fun <T> cameraFocusOperationOrNull(onUnavailable: (RuntimeException) -> Unit, operation: () -> T): T? =
    try {
        operation()
    } catch (failure: RuntimeException) {
        if (failure is CancellationException) throw failure
        when (failure) {
            is IllegalArgumentException, is IllegalStateException, is SecurityException,
            is UnsupportedOperationException -> {
                onUnavailable(failure)
                null
            }
            else -> throw failure
        }
    }

internal fun cameraExposureProgressIndex(requested: Float, range: IntRange): Int? =
    if (!requested.isFinite() || range.first >= range.last) null else requested.roundToInt().coerceIn(range)

/** Bound accessibility step count without overflowing an OEM-reported integer range. */
internal fun cameraExposureProgressSteps(range: IntRange): Int =
    (range.last.toLong() - range.first - 1).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()

/** Clamps a pinch gesture to the range CameraX reports for the currently bound lens. */
internal fun cameraZoomTarget(current: Float, scale: Float, min: Float?, max: Float?): Float {
    val lower = min?.takeIf { it.isFinite() && it > 0f } ?: 1f
    val upper = max?.takeIf { it.isFinite() && it >= lower } ?: lower
    val ratio = current.takeIf { it.isFinite() && it > 0f } ?: 1f
    val multiplier = scale.takeIf { it.isFinite() && it > 0f } ?: 1f
    return (ratio * multiplier).coerceIn(lower, upper)
}

/** Local CameraX ratios converted to the default camera's coordinate. */
internal data class CameraZoomRange(val intrinsic: Float, val local: ClosedFloatingPointRange<Float>) {
    val global get() = (local.start * intrinsic)..(local.endInclusive * intrinsic)
    fun toLocal(global: Float) = (global / intrinsic).coerceIn(local.start, local.endInclusive)
}

internal fun cameraZoomRange(intrinsic: Float, min: Float, max: Float): CameraZoomRange? =
    if (intrinsic.isFinite() && min.isFinite() && max.isFinite() && intrinsic > 0f && min > 0f && max >= min &&
        (intrinsic * min).isFinite() && intrinsic * min > 0f && (intrinsic * max).isFinite()
    ) CameraZoomRange(intrinsic, min..max) else null

/** Admit only known distinct capabilities that touch the usable default range. */
internal fun cameraZoomCanJoin(base: CameraZoomRange, extra: CameraZoomRange): Boolean =
    extra.intrinsic != 1f && extra.global.start <= base.global.endInclusive &&
        extra.global.endInclusive >= base.global.start &&
        (extra.intrinsic > 1f || extra.global.start < base.global.start)

/** A non-logical rear camera can hand off to a disclosed alternative at its native field of view. */
internal fun cameraZoomAlternateIndex(base: CameraZoomRange, extras: List<CameraZoomRange>, target: Float): Int =
    if (target < base.global.start) {
        extras.indices.filter { target in extras[it].global }.maxByOrNull { extras[it].intrinsic } ?: -1
    } else {
        extras.indices.filter { extras[it].intrinsic > 1f && extras[it].intrinsic <= target && target in extras[it].global }
            .maxByOrNull { extras[it].intrinsic }
            ?: if (target in base.global) -1 else extras.indices.firstOrNull { target in extras[it].global } ?: -1
    }

/** Extra rear sessions are offered only while idle; a saved photo preset has no effect in Video. */
internal data class RearCameraBaseCandidate<T>(
    val id: Any,
    val selector: T,
    val logical: Boolean?,
    val intrinsic: Float?,
)

/** Prefer disclosed main-equivalent logical rear entries; keep the CameraX default as a safe fallback. */
internal fun <T> cameraRearBaseSelectors(
    defaultSelector: T,
    defaultId: Any?,
    defaultIsLogical: Boolean?,
    candidates: Sequence<RearCameraBaseCandidate<T>>,
    logicalPreviewRejected: Boolean = false,
): List<T> =
    if (defaultIsLogical == true || logicalPreviewRejected) listOf(defaultSelector)
    else candidates.filter { it.logical == true && it.intrinsic == 1f && it.id != defaultId }
        .distinctBy { it.id }.map { it.selector }.toList() + defaultSelector

internal fun cameraZoomRebindAllowed(
    mode: CameraCaptureMode,
    front: Boolean,
    ready: Boolean,
    captureBusy: Boolean,
    standardPhotoMode: Boolean,
): Boolean = !front && ready && !captureBusy && (mode == CameraCaptureMode.Video || standardPhotoMode)

/**
 * Shortcuts are disclosed anchors: the minimum CameraX ratio, the default 1× and known
 * alternate native points. Digital magnification remains continuously available via slider
 * and pinch, but a large digital range alone must not create apparent 2×/3× lens choices.
 */
internal fun cameraZoomShortcuts(
    min: Float,
    max: Float,
    availableAlternates: List<CameraZoomRange> = emptyList(),
): List<Float> {
    if (!min.isFinite() || !max.isFinite() || min <= 0f || max <= min) return emptyList()
    val range = min..max
    val native = availableAlternates
        .filter { it.intrinsic in it.global && it.intrinsic in range }
        .map { it.intrinsic }
        .sorted()
    // Keep the main 1× anchor. For other labels, prefer the actual native point over a
    // rounded duplicate: choosing the generic 2× instead of 2.04× can miss the lens handoff.
    return (listOf(1f) + native + min)
        .filter { it in range }
        .distinctBy { kotlin.math.round(it.toDouble() * 10) }
        .sorted()
}


internal fun cameraRemainingSeconds(limitSeconds: Int, elapsedMs: Long): Int {
    val remainingMs = limitSeconds * 1000L - elapsedMs.coerceAtLeast(0L)
    return ((remainingMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
}

internal fun cameraRecordingProgress(limitSeconds: Int, elapsedMs: Long): Float {
    if (limitSeconds <= 0) return 0f
    return (elapsedMs.toFloat() / (limitSeconds * 1000f)).coerceIn(0f, 1f)
}

internal fun cameraCaptureFileName(mode: CameraCaptureMode, token: String): String {
    val extension = if (mode == CameraCaptureMode.Photo) "jpg" else "mp4"
    return "camera-$token.$extension"
}

/**
 * Same rules as video notes: an error wins over a user cancel, and a recording that was never
 * explicitly stopped (a camera Finalize without a stop request) is not sent as a valid take.
 */
internal enum class CameraTakeOutcome { Send, Discarded, TooShort, Failed }

internal fun cameraTakeOutcome(error: Int, discard: Boolean, durationMs: Long, stopRequested: Boolean): CameraTakeOutcome = when {
    error != 0 -> CameraTakeOutcome.Failed
    !stopRequested -> CameraTakeOutcome.Failed
    discard -> CameraTakeOutcome.Discarded
    durationMs < CAMERA_MIN_VIDEO_DURATION_MS -> CameraTakeOutcome.TooShort
    else -> CameraTakeOutcome.Send
}

/** Android display rotation (Surface.ROTATION_*) in degrees for CameraX target rotation. */
internal fun cameraRotationDegrees(displayRotation: Int): Int = when (displayRotation) {
    1 -> 90 // Surface.ROTATION_90
    2 -> 180 // Surface.ROTATION_180
    3 -> 270 // Surface.ROTATION_270
    else -> 0
}
