package com.beykus.beygram.ui.screens.chat

import androidx.camera.core.CameraInfo
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.SessionConfig

/** A concrete use case paired with the exact session config checked for JPEG_R. */
internal data class CameraPhotoOutputCandidate(
    val format: CameraPhotoOutputFormat,
    val imageCapture: ImageCapture,
    val sessionConfig: SessionConfig? = null
)

/**
 * Builds an HDR candidate only when the selected camera advertises JPEG_R and supports that exact
 * Preview + ImageCapture configuration. The returned SDR candidate is intentionally retained
 * after an HDR candidate so the owner can fall back if the real bind rejects it.
 *
 * Extension modes are kept on the existing SDR path because CameraX says output-format support
 * can change when an extension is enabled. The caller owns selection and lifecycle binding.
 */
internal fun cameraPhotoOutputCandidates(
    experimentEnabled: Boolean,
    cameraInfo: CameraInfo,
    preview: Preview,
    extensionsEnabled: Boolean,
    createImageCapture: (outputFormat: Int) -> ImageCapture
): List<CameraPhotoOutputCandidate> {
    val supportedFormats = runCatching {
        ImageCapture.getImageCaptureCapabilities(cameraInfo).supportedOutputFormats
    }.getOrNull().orEmpty()
    val advertised = ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR in supportedFormats
    val hdrCandidate = if (experimentEnabled && advertised && !extensionsEnabled) {
        runCatching {
            val capture = createImageCapture(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
            CameraPhotoOutputCandidate(
                format = CameraPhotoOutputFormat.UltraHdrJpegR,
                imageCapture = capture,
                sessionConfig = SessionConfig.Builder(preview, capture).build()
            )
        }.getOrNull()
    } else null
    val sessionSupport = when {
        hdrCandidate == null -> CameraPhotoSessionSupport.Unknown
        else -> runCatching {
            if (cameraInfo.isSessionConfigSupported(checkNotNull(hdrCandidate.sessionConfig))) {
                CameraPhotoSessionSupport.Supported
            } else {
                CameraPhotoSessionSupport.Unsupported
            }
        }.getOrDefault(CameraPhotoSessionSupport.Unknown)
    }
    val order = cameraPhotoOutputAttempts(experimentEnabled, advertised, sessionSupport, extensionsEnabled)
    val sdrCapture = runCatching { createImageCapture(ImageCapture.OUTPUT_FORMAT_JPEG) }.getOrNull()
        ?: return emptyList()

    return order.mapNotNull { format ->
        when (format) {
            CameraPhotoOutputFormat.UltraHdrJpegR -> hdrCandidate
            CameraPhotoOutputFormat.SdrJpeg -> CameraPhotoOutputCandidate(format, sdrCapture)
        }
    }
}
