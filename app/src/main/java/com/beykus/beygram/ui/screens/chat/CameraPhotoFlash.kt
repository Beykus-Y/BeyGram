package com.beykus.beygram.ui.screens.chat

import androidx.annotation.StringRes
import androidx.camera.core.ImageCapture
import com.beykus.beygram.R

internal enum class CameraPhotoFlash(@StringRes val label: Int, val value: Int) {
    Off(R.string.camera_photo_flash_off, ImageCapture.FLASH_MODE_OFF),
    Auto(R.string.camera_photo_flash_auto, ImageCapture.FLASH_MODE_AUTO),
    On(R.string.camera_photo_flash_on, ImageCapture.FLASH_MODE_ON),
    Screen(R.string.camera_photo_flash_screen, ImageCapture.FLASH_MODE_SCREEN)
}

internal fun cameraPhotoFlashModes(front: Boolean, hasFlashUnit: Boolean, hasWindowOverlay: Boolean): List<CameraPhotoFlash> =
    when {
        front && hasWindowOverlay -> listOf(CameraPhotoFlash.Off, CameraPhotoFlash.Screen)
        hasFlashUnit -> listOf(CameraPhotoFlash.Off, CameraPhotoFlash.Auto, CameraPhotoFlash.On)
        else -> listOf(CameraPhotoFlash.Off)
    }
