package com.beykus.beygram.data.media.camera

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCoreRegressionTest {
    @Test
    fun fullSessionProbeDistinguishesNegativeQueryFromMissingQuery() {
        assertEquals(CameraSessionSupport.Supported, sessionSupport { true })
        assertEquals(CameraSessionSupport.Unsupported, sessionSupport { false })
        assertEquals(CameraSessionSupport.Unsupported, sessionSupport { throw IllegalArgumentException() })
        assertEquals(CameraSessionSupport.Unknown, sessionSupport { throw UnsupportedOperationException() })
    }

    @Test
    fun knownUnsupportedCandidateNeverBindsAndUnknownRequiresExplicitFallback() {
        val attempts = mutableListOf<String>()
        val chosen = selectCameraSession(
            sequenceOf("hdr", "unknown-fhd", "unknown-sdr", "rear-sdr"),
            supported = {
                when (it) {
                    "hdr" -> CameraSessionSupport.Unsupported
                    "rear-sdr" -> CameraSessionSupport.Supported
                    else -> CameraSessionSupport.Unknown
                }
            },
            allowUnknown = { it == "unknown-sdr" }
        ) { item, _ ->
            attempts += item
            item.takeIf { it == "rear-sdr" }
        }
        assertEquals("rear-sdr", chosen)
        assertEquals(listOf("unknown-sdr", "rear-sdr"), attempts)
    }

    @Test
    fun videoCanStopDuringPreparationEvenIfPreviewDropsAndCannotRestartBeforeFinalize() {
        val slot = CameraVideoTakeSlot()
        val take = CameraVideoTake(File("preview-gap.mp4"), false)
        fun shutter(ready: Boolean) = cameraVideoShutterState(ready, slot.active != null, slot.active?.stopping == true)

        assertEquals(CameraVideoShutterState.WaitingForPreview, shutter(false))
        assertEquals(CameraVideoShutterState.Start, shutter(true))
        assertTrue(slot.start(take))
        assertFalse(take.started)
        assertEquals(CameraVideoShutterState.Stop, shutter(false))
        assertTrue(shutter(false).enabled)

        assertTrue(take.requestStop(discard = false))
        assertFalse(take.markStarted())
        assertEquals(CameraVideoShutterState.Finalizing, shutter(false))
        assertFalse(shutter(true).enabled)
        assertTrue(slot.finish(take))
        assertEquals(CameraVideoShutterState.WaitingForPreview, shutter(false))
        assertEquals(CameraVideoShutterState.Start, shutter(true))
    }

    @Test
    fun fastPauseResumeWaitsForFinalizeAndRejectsLateStart() {
        val takes = CameraVideoTakeSlot()
        val previous = CameraVideoTake(File("discarded.mp4"), true)
        val next = CameraVideoTake(File("next.mp4"), false)
        assertTrue(takes.start(previous))
        assertTrue(previous.requestStop(discard = true))
        assertFalse(previous.markStarted())
        assertFalse(takes.start(next))
        assertSame(previous, takes.active)
        assertTrue(takes.finish(previous))
        assertTrue(takes.start(next))
        assertFalse(takes.finish(previous))
        assertSame(next, takes.active)
        assertTrue(next.markStarted())
        assertFalse(next.markStarted())
    }

    @Test
    fun pauseDuringNormalStopMarksTheResultDiscardedWithoutASecondStop() {
        val take = CameraVideoTake(File("finalizing.mp4"), true)
        assertTrue(take.markStarted())
        assertTrue(take.requestStop(discard = false))
        assertFalse(take.requestStop(discard = true))
        assertTrue(take.discarded)
    }

    @Test
    fun staleLegacyDisposalWaitsUntilAttachmentIsDone() {
        val arbiter = CameraUseArbiter()
        val attachment = checkNotNull(arbiter.tryAcquire())
        val calls = mutableListOf<String>()
        arbiter.runWhenIdle { calls += "legacy unbind" }
        assertNull(arbiter.tryAcquire())
        assertTrue(calls.isEmpty())
        attachment.release()
        assertEquals(listOf("legacy unbind"), calls)
        val legacy = checkNotNull(arbiter.tryAcquire())
        attachment.release()
        assertNull(arbiter.tryAcquire())
        legacy.release()
        assertNotNull(arbiter.tryAcquire())
    }

    @Test
    fun failedUnbindRetainsLeaseUntilTheCleanupRetrySucceeds() {
        val arbiter = CameraUseArbiter()
        val old = checkNotNull(arbiter.tryAcquire())
        var tries = 0
        old.retainUntilClean {
            if (++tries == 1) error("binding still busy")
        }
        assertNull(arbiter.tryAcquire())
        assertNotNull(arbiter.tryAcquire())
        assertEquals(2, tries)
    }
}
