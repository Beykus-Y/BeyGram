package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.media.camera.CameraSessionSupport
import com.beykus.beygram.data.media.camera.selectCameraSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CancellationException

class CameraPhotoOutputPolicyTest {
    @Test
    fun disabledExperimentAlwaysUsesSdr() {
        assertEquals(listOf(CameraPhotoOutputFormat.SdrJpeg), cameraPhotoOutputAttempts(false, true, CameraPhotoSessionSupport.Supported, false))
    }

    @Test
    fun jpegRIsTriedOnlyWhenCameraAndExactPhotoSessionConfirmSupport() {
        assertEquals(
            listOf(CameraPhotoOutputFormat.UltraHdrJpegR, CameraPhotoOutputFormat.SdrJpeg),
            cameraPhotoOutputAttempts(
                experimentEnabled = true,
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
                cameraPhotoOutputAttempts(true, advertised, support, extensions)
            )
        }
    }

    @Test
    fun supportedJpegRBindFailureFallsThroughToTheProductionSdrCandidate() {
        val attempted = mutableListOf<CameraPhotoOutputFormat>()
        val result = selectCameraSession(
            candidates = cameraPhotoOutputAttempts(
                experimentEnabled = true,
                cameraAdvertisesJpegR = true,
                jpegRSessionSupport = CameraPhotoSessionSupport.Supported,
                extensionsEnabled = false
            ).asSequence(),
            supported = { CameraSessionSupport.Supported },
            allowUnknown = { false }
        ) { format, _ ->
            attempted += format
            tryBindCameraPhotoCandidate {
                if (format == CameraPhotoOutputFormat.UltraHdrJpegR) throw IllegalStateException("bind rejected")
                format
            }
        }

        assertEquals(
            CameraPhotoOutputFormat.SdrJpeg,
            result
        )
        assertEquals(
            listOf(CameraPhotoOutputFormat.UltraHdrJpegR, CameraPhotoOutputFormat.SdrJpeg),
            attempted
        )
    }

    @Test
    fun cancellationDuringHdrBindPropagatesWithoutAttemptingSdr() {
        val cancelled = CancellationException("provider bind cancelled")
        val attempted = mutableListOf<CameraPhotoOutputFormat>()
        try {
            selectCameraSession(
                candidates = cameraPhotoOutputAttempts(
                    experimentEnabled = true,
                cameraAdvertisesJpegR = true,
                    jpegRSessionSupport = CameraPhotoSessionSupport.Supported,
                    extensionsEnabled = false
                ).asSequence(),
                supported = { CameraSessionSupport.Supported },
                allowUnknown = { false }
            ) { format, _ ->
                attempted += format
                tryBindCameraPhotoCandidate { throw cancelled }
            }
            fail("Cancellation should propagate instead of falling back")
        } catch (failure: CancellationException) {
            assertSame(cancelled, failure)
        }
        assertEquals(listOf(CameraPhotoOutputFormat.UltraHdrJpegR), attempted)
    }
}
