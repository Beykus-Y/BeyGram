package com.beykus.beygram.ui.screens.chat

import androidx.camera.video.Quality
import com.beykus.beygram.ui.screens.chat.CameraCaptureController.VideoProfile
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CameraVideoProfilePolicyTest {
    @Test
    fun manualOptionsUseOnlyTheSelectedLensCapabilities() {
        assertEquals(
            listOf(VideoProfile.Uhd, VideoProfile.Hd, VideoProfile.Sd),
            manualCameraVideoProfiles(listOf(Quality.SD, Quality.HD, Quality.UHD)),
        )
        assertEquals(listOf(VideoProfile.FullHd), manualCameraVideoProfiles(listOf(Quality.FHD)))
        assertEquals(emptyList<VideoProfile>(), manualCameraVideoProfiles(emptyList()))
    }

    @Test
    fun explicitQualityComesFirstButAutoAndCompactDoNotUpgradeTo4k() {
        val supported = listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
        val auto = listOf(VideoProfile.FullHd, VideoProfile.Hd, VideoProfile.Compact)
        assertEquals(listOf(VideoProfile.Uhd) + auto, cameraVideoProfileOrder(false, VideoProfile.Uhd, supported))
        assertEquals(auto, cameraVideoProfileOrder(false, null, supported))
        assertEquals(auto, cameraVideoProfileOrder(false, null, listOf(Quality.FHD, Quality.HD)))
        assertEquals(auto, cameraVideoProfileOrder(false, VideoProfile.Uhd, listOf(Quality.FHD, Quality.HD)))
        assertEquals(listOf(VideoProfile.Compact), cameraVideoProfileOrder(true, VideoProfile.Uhd, supported))
    }

    @Test
    fun matchingExplicitCandidateDoesNotRepeatAndUnknownRetainsBaseline() {
        assertEquals(
            listOf(VideoProfile.Hd, VideoProfile.FullHd, VideoProfile.Compact),
            cameraVideoProfileOrder(false, VideoProfile.Hd, listOf(Quality.FHD, Quality.HD)),
        )
        assertEquals(listOf(VideoProfile.Compact), cameraVideoProfileOrder(false, VideoProfile.Uhd, emptyList()))
    }
}
