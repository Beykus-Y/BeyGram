package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraPhotoOutputPolicyTest {
    @Test
    fun jpegRIsTriedOnlyWhenCameraAndExactPhotoSessionConfirmSupport() {
        assertEquals(
            listOf(CameraPhotoOutputFormat.UltraHdrJpegR, CameraPhotoOutputFormat.SdrJpeg),
            cameraPhotoOutputAttempts(
                cameraAdvertisesJpegR = true,
                jpegRSessionSupport = CameraPhotoSessionSupport.Supported,
                extensionsEnabled = false
            )
        )
    }

    @Test
    fun missingOrUnknownSupportFallsBackToSdr() {
        listOf(
            Triple(false, CameraPhotoSessionSupport.Supported, false),
            Triple(true, CameraPhotoSessionSupport.Unsupported, false),
            Triple(true, CameraPhotoSessionSupport.Unknown, false),
            Triple(true, CameraPhotoSessionSupport.Supported, true)
        ).forEach { (advertised, support, extensions) ->
            assertEquals(
                listOf(CameraPhotoOutputFormat.SdrJpeg),
                cameraPhotoOutputAttempts(advertised, support, extensions)
            )
        }
    }

    @Test
    fun bindFailureRetriesSdrOnceAndNeverRetriesAfterSdrFailure() {
        assertEquals(
            CameraPhotoOutputFormat.SdrJpeg,
            cameraPhotoBindFallback(CameraPhotoOutputFormat.UltraHdrJpegR)
        )
        assertEquals(null, cameraPhotoBindFallback(CameraPhotoOutputFormat.SdrJpeg))
    }
}
