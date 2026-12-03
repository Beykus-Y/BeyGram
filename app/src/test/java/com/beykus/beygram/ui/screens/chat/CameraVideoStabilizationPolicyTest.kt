package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.media.camera.CameraSessionSupport
import com.beykus.beygram.data.media.camera.selectCameraSession
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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

    @Test
    fun candidateCreationFailureFallsBackToOriginalUnstabilizedCandidate() {
        data class VideoCandidate(val profile: String, val stabilized: Boolean)

        val profile = "FullHd"
        val stages = mutableListOf<Pair<Boolean, CameraVideoAttemptStage>>()
        val bound = mutableListOf<VideoCandidate>()
        val selected = selectCameraSession(
            candidates = cameraVideoCandidatesForProfile(
                profile = profile,
                create = { attemptProfile, stabilized ->
                    // Production's same factory seam constructs Preview, VideoCapture and SessionConfig here.
                    if (stabilized) throw IllegalArgumentException("stabilized SessionConfig constructor rejected")
                    VideoCandidate(attemptProfile, stabilized)
                },
                onRecoverableFailure = { stabilized, stage, _ -> stages += stabilized to stage }
            ),
            supported = { CameraSessionSupport.Supported },
            allowUnknown = { false }
        ) { candidate, _ ->
            bound += candidate
            candidate
        }

        assertEquals(VideoCandidate(profile, stabilized = false), selected)
        assertEquals(listOf(VideoCandidate(profile, stabilized = false)), bound)
        assertEquals(listOf(true to CameraVideoAttemptStage.CandidateCreation), stages)
    }

    @Test
    fun stabilizedSessionQueryFailureFallsBackToOldSupportedSession() {
        val bound = mutableListOf<Boolean>()
        val selected = selectCameraSession(
            candidates = cameraVideoCandidates({ it }),
            supported = { stabilized ->
                cameraVideoSessionSupport(query = {
                    if (stabilized) throw UnsupportedOperationException("session query unavailable")
                    true
                })
            },
            allowUnknown = { false }
        ) { candidate, _ ->
            bound += candidate
            candidate
        }

        assertEquals(false, selected)
        assertEquals(listOf(false), bound)
    }

    @Test
    fun stabilizedBindFailureRetriesSameProfileWithoutStabilization() {
        val attempted = mutableListOf<Boolean>()
        val selected = selectCameraSession(
            candidates = cameraVideoCandidates({ it }),
            supported = { CameraSessionSupport.Supported },
            allowUnknown = { false }
        ) { candidate, _ ->
            cameraVideoBindCandidate(candidate, bind = {
                attempted += candidate
                if (candidate) throw IllegalStateException("stabilized bind rejected")
                candidate
            })
        }

        assertEquals(false, selected)
        assertEquals(listOf(true, false), attempted)
    }

    @Test
    fun cancellationIsPropagatedInsteadOfBecomingAnUnknownCameraSession() {
        val cancellation = CancellationException("request cancelled")
        try {
            cameraVideoSessionSupport(query = { throw cancellation })
            fail("Expected cancellation")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
    }

    @Test
    fun criticalNonCameraFailureIsNotConvertedToFallback() {
        val failure = SecurityException("permission revoked")
        try {
            cameraVideoCandidates<Boolean>({ if (it) throw failure else false }).toList()
            fail("Expected permission failure")
        } catch (actual: SecurityException) {
            assertSame(failure, actual)
        }
    }
}
