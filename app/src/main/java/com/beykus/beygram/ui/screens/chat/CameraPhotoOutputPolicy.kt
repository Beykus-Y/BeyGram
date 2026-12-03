package com.beykus.beygram.ui.screens.chat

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
    cameraAdvertisesJpegR: Boolean,
    jpegRSessionSupport: CameraPhotoSessionSupport,
    extensionsEnabled: Boolean
): List<CameraPhotoOutputFormat> = if (
    cameraAdvertisesJpegR &&
    jpegRSessionSupport == CameraPhotoSessionSupport.Supported &&
    !extensionsEnabled
) {
    listOf(CameraPhotoOutputFormat.UltraHdrJpegR, CameraPhotoOutputFormat.SdrJpeg)
} else {
    listOf(CameraPhotoOutputFormat.SdrJpeg)
}

/** After a failed JPEG_R bind, the caller retries the same preview/photo session in SDR. */
internal fun cameraPhotoBindFallback(
    attempted: CameraPhotoOutputFormat
): CameraPhotoOutputFormat? = when (attempted) {
    CameraPhotoOutputFormat.UltraHdrJpegR -> CameraPhotoOutputFormat.SdrJpeg
    CameraPhotoOutputFormat.SdrJpeg -> null
}
