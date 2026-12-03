package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.media.camera.CameraSessionSupport
import com.beykus.beygram.data.media.camera.selectCameraSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraVideoStabilizationPolicyTest {
    @Test
    fun knownUnsupportedStabilizationUsesTheOriginalUnstabilizedSession() {
        val bound = mutableListOf<Boolean>()
        val selected = selectCameraSession(
            candidates = CameraVideoStabilizationPolicy.attempts().asSequence(),
            supported = { stabilized ->
                if (stabilized) CameraSessionSupport.Unsupported else CameraSessionSupport.Supported
            },
            allowUnknown = { stabilized ->
                CameraVideoStabilizationPolicy.allowsUnknown(
                    isCompactProfile = true,
                    stabilizationEnabled = stabilized
                )
            }
        ) { stabilized, _ ->
            bound += stabilized
            stabilized
        }

        assertEquals(false, selected)
        assertEquals(listOf(false), bound)
    }

    @Test
    fun bindFailureOnSupportedStabilizationRetriesWithoutIt() {
        val bound = mutableListOf<Boolean>()
        val selected = selectCameraSession(
            candidates = CameraVideoStabilizationPolicy.attempts().asSequence(),
            supported = { CameraSessionSupport.Supported },
            allowUnknown = { false }
        ) { stabilized, _ ->
            bound += stabilized
            if (stabilized) null else stabilized
        }

        assertEquals(false, selected)
        assertEquals(listOf(true, false), bound)
    }

    @Test
    fun unknownSessionSupportNeverEnablesStabilization() {
        assertFalse(CameraVideoStabilizationPolicy.allowsUnknown(isCompactProfile = true, stabilizationEnabled = true))
        assertTrue(CameraVideoStabilizationPolicy.allowsUnknown(isCompactProfile = true, stabilizationEnabled = false))
        assertFalse(CameraVideoStabilizationPolicy.allowsUnknown(isCompactProfile = false, stabilizationEnabled = false))
    }

    @Test
    fun unknownStabilizedSessionFallsBackToUnknownCompactBaseline() {
        val bound = mutableListOf<Boolean>()
        val selected = selectCameraSession(
            candidates = CameraVideoStabilizationPolicy.attempts().asSequence(),
            supported = { CameraSessionSupport.Unknown },
            allowUnknown = { stabilized ->
                CameraVideoStabilizationPolicy.allowsUnknown(
                    isCompactProfile = true,
                    stabilizationEnabled = stabilized
                )
            }
        ) { stabilized, _ ->
            bound += stabilized
            stabilized
        }

        assertEquals(false, selected)
        assertEquals(listOf(false), bound)
    }
}
