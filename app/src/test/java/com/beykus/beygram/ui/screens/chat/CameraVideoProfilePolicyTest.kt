package com.beykus.beygram.ui.screens.chat

import androidx.camera.video.Quality
import com.beykus.beygram.ui.screens.chat.CameraCaptureController.VideoProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun returningToACompatibleLensRestoresItsManualResolution() {
        val preferences = CameraManualVideoPreferences()
        val rear = "rear-camera"
        val front = "front-camera"
        val rearQualities = listOf(Quality.UHD, Quality.FHD, Quality.HD)
        val frontQualities = listOf(Quality.HD, Quality.SD)
        preferences.set(rear, VideoProfile.Uhd)

        fun bindFirst(key: String, qualities: List<Quality>): VideoProfile {
            val requested = preferences.requested(key)
            val actual = cameraVideoProfileOrder(false, requested, qualities).first()
            assertFalse(preferences.rejectIfNotBound(key, requested, actual))
            return actual
        }

        assertEquals(VideoProfile.Uhd, bindFirst(rear, rearQualities))
        assertEquals(null, preferences.requested(front))
        assertEquals(VideoProfile.Hd, bindFirst(front, frontQualities))
        preferences.set(front, VideoProfile.Sd)
        assertEquals(VideoProfile.Sd, bindFirst(front, frontQualities))
        assertEquals(VideoProfile.Uhd, bindFirst(rear, rearQualities))
        assertEquals(VideoProfile.Sd, bindFirst(front, frontQualities))
    }

    @Test
    fun incompatibleSelectionAndAutoOnlyClearTheirOwnCamera() {
        val preferences = CameraManualVideoPreferences()
        preferences.set("wide", VideoProfile.Uhd)
        preferences.set("front", VideoProfile.FullHd)
        preferences.set("tele", VideoProfile.Hd)

        val frontRequest = preferences.requested("front")
        val frontFallback = cameraVideoProfileOrder(false, frontRequest, listOf(Quality.HD)).first()
        assertTrue(preferences.rejectIfNotBound("front", frontRequest, frontFallback))
        assertEquals(null, preferences.requested("front"))
        assertEquals(VideoProfile.Hd, preferences.requested("tele"))

        preferences.set("tele", null)
        assertEquals(null, preferences.requested("tele"))
        assertEquals(null, preferences.requested("wide", compact = true))
        assertEquals(VideoProfile.Uhd, preferences.requested("wide"))
        assertFalse(preferences.rejectIfNotBound("front", VideoProfile.Uhd, frontFallback))
        assertEquals(VideoProfile.Uhd, preferences.requested("wide"))
    }

    @Test
    fun manualPreviewTimeoutRetriesAutoWithoutReusingFailedQualityOnSameCamera() {
        val failures = CameraVideoPreviewFailures()
        val supported = listOf(Quality.FHD, Quality.HD)
        assertTrue(failures.record("rear", VideoProfile.FullHd, VideoProfile.FullHd))
        val rejected = failures.rejectedProfiles("rear")
        assertEquals(listOf(VideoProfile.Hd), manualCameraVideoProfiles(supported, rejected))
        assertEquals(
            listOf(VideoProfile.Hd, VideoProfile.Compact),
            cameraVideoProfileOrder(false, null, supported, rejected),
        )
        assertFalse(failures.record("rear", null, VideoProfile.Hd))
        assertFalse(failures.record("rear", VideoProfile.FullHd, VideoProfile.FullHd))
        assertFalse(failures.record("front", VideoProfile.FullHd, VideoProfile.Hd))
        assertEquals(
            listOf(VideoProfile.FullHd, VideoProfile.Hd, VideoProfile.Compact),
            cameraVideoProfileOrder(false, null, supported, failures.rejectedProfiles("front")),
        )
    }
}
