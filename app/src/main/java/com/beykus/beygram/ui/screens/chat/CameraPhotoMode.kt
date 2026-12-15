package com.beykus.beygram.ui.screens.chat

import androidx.annotation.StringRes
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.ImageCapture
import androidx.camera.extensions.ExtensionMode
import com.beykus.beygram.R

@androidx.annotation.OptIn(ExperimentalZeroShutterLag::class)
internal enum class CameraPhotoMode(@StringRes val label: Int, val captureMode: Int, val extension: Int? = null) {
    Standard(R.string.camera_photo_standard, ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY),
    Detail(R.string.camera_photo_detail, ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY),
    Instant(R.string.camera_photo_instant, ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG),
    Hdr(R.string.camera_photo_hdr, ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY, ExtensionMode.HDR),
    Night(R.string.camera_photo_night, ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY, ExtensionMode.NIGHT),
    Portrait(R.string.camera_photo_portrait, ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY, ExtensionMode.BOKEH),
    Retouch(R.string.camera_photo_retouch, ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY, ExtensionMode.FACE_RETOUCH)
}
