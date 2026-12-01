package com.beykus.beygram.data.media.camera

import com.beykus.beygram.data.media.CameraTakeOutcome
import com.beykus.beygram.data.media.MediaLimits
import com.beykus.beygram.data.media.cameraTakeOutcome
import com.beykus.beygram.data.media.cameraVideoLimitSeconds

private const val MIB = 1024L * 1024L
internal const val CAMERA_VIDEO_FREE_RESERVE_BYTES = 64L * MIB
private const val FINALIZATION_RESERVE_BYTES = 16L * MIB
private const val AUDIO_ESTIMATE_BITS_PER_SECOND = 192_000L

internal data class CameraVideoBudget(val fileSizeLimitBytes: Long, val estimatedSeconds: Int) {
    val canStart: Boolean get() = estimatedSeconds >= 2 && fileSizeLimitBytes > 0
}

internal fun estimateCameraVideoBudget(
    requestedSeconds: Int, videoBitsPerSecond: Int, hasAudio: Boolean, usableBytes: Long
): CameraVideoBudget {
    require(videoBitsPerSecond > 0)
    val storageBudget = (usableBytes.coerceAtLeast(0L) - CAMERA_VIDEO_FREE_RESERVE_BYTES).coerceAtLeast(0L)
    val fileLimit = (minOf(storageBudget, MediaLimits.MAX_VIDEO_BYTES) - FINALIZATION_RESERVE_BYTES)
        .coerceAtLeast(0L)
    val bitsPerSecond = videoBitsPerSecond.toLong() + if (hasAudio) AUDIO_ESTIMATE_BITS_PER_SECOND else 0L
    // Include estimated container overhead separately from finalization headroom.
    val estimatedBytesPerSecond = (bitsPerSecond * 104 + 799) / 800
    val seconds = minOf(fileLimit / estimatedBytesPerSecond, cameraVideoLimitSeconds(requestedSeconds).toLong())
    return CameraVideoBudget(fileLimit, seconds.toInt())
}

internal fun cameraRecordedVideoOutcome(
    error: Int, atOutputLimit: Boolean, durationMs: Long, stopRequested: Boolean, fileBytes: Long
): CameraTakeOutcome {
    val outcome = cameraTakeOutcome(
        error = if (atOutputLimit) 0 else error, discard = false, durationMs = durationMs,
        stopRequested = stopRequested || atOutputLimit
    )
    if (outcome != CameraTakeOutcome.Send) return outcome
    return if (fileBytes in 1..MediaLimits.MAX_VIDEO_BYTES &&
        durationMs <= MediaLimits.MAX_VIDEO_DURATION_SECONDS * 1000L) {
        CameraTakeOutcome.Send
    } else CameraTakeOutcome.Failed
}
