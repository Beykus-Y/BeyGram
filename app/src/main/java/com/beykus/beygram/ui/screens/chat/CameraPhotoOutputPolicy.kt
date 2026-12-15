package com.beykus.beygram.ui.screens.chat

import java.util.concurrent.CancellationException

/** Output quality is advertised only when the camera and the complete still-capture session agree. */
internal enum class CameraPhotoOutputFormat {
    SdrJpeg,
    UltraHdrJpegR
}

internal enum class CameraPhotoSessionSupport {
    Supported,
    Unsupported,
    Unknown
}

/**
 * Returns capture attempts in order. SDR remains the normal mode and the mandatory fallback.
 * Unknown capability/session state and extension sessions never opt in to JPEG_R.
 */
internal fun cameraPhotoOutputAttempts(
    experimentEnabled: Boolean,
    cameraAdvertisesJpegR: Boolean,
    jpegRSessionSupport: CameraPhotoSessionSupport,
    extensionsEnabled: Boolean
): List<CameraPhotoOutputFormat> = if (
    experimentEnabled && cameraAdvertisesJpegR &&
    jpegRSessionSupport == CameraPhotoSessionSupport.Supported &&
    !extensionsEnabled
) {
    listOf(CameraPhotoOutputFormat.UltraHdrJpegR, CameraPhotoOutputFormat.SdrJpeg)
} else {
    listOf(CameraPhotoOutputFormat.SdrJpeg)
}

/** A rejected still-capture binding may fall through to SDR; cancellation must abort selection. */
internal inline fun <T> tryBindCameraPhotoCandidate(bind: () -> T): T? = try {
    bind()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: IllegalArgumentException) {
    null
} catch (_: IllegalStateException) {
    null
}
