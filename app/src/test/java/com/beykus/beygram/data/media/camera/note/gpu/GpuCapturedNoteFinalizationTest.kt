package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuCapturedNoteFinalizationTest {
    @Test fun cameraLossWithBothTracksFinishesExactlyOnceAndMarksPartial() {
        var finalizeCount = 0
        val interrupted = finishCapturedGpuNote(true, true, IllegalStateException("surface returned"), { false }) {
            finalizeCount++
        }
        assertTrue(interrupted)
        assertEquals(1, finalizeCount)
    }

    @Test fun normalStopDoesNotMarkPartial() {
        var finalized = false
        assertFalse(finishCapturedGpuNote(true, true, null, { false }) { finalized = true })
        assertTrue(finalized)
    }

    @Test fun cameraLossWithoutBothTracksDoesNotAttemptMuxFinalization() {
        val loss = IllegalStateException("surface returned")
        for ((video, audio) in listOf(false to true, true to false, false to false)) {
            var finalized = false
            val thrown = assertThrows(IllegalStateException::class.java) {
                finishCapturedGpuNote(video, audio, loss, { false }) { finalized = true }
            }
            assertSame(loss, thrown)
            assertFalse(finalized)
        }
    }

    @Test fun explicitCancellationWinsBeforeAndDuringSalvage() {
        val loss = IllegalStateException("surface returned")
        var called = false
        assertThrows(CancellationException::class.java) {
            finishCapturedGpuNote(true, true, loss, { true }) { called = true }
        }
        assertFalse(called)
        var cancelled = false
        assertThrows(CancellationException::class.java) {
            finishCapturedGpuNote(true, true, loss, { cancelled }) { cancelled = true }
        }
    }

    @Test fun firstLossIsRetainedAndIntentionalTeardownCannotCreateALateLoss() {
        val fence = GpuProducerLossFence()
        val first = IllegalStateException("surface returned")
        assertTrue(fence.observeLoss(first))
        assertFalse(fence.observeLoss(IllegalStateException("later return")))
        assertSame(first, fence.beginIntentionalClose())
        assertFalse(fence.observeLoss(IllegalStateException("expected teardown")))
        assertSame(first, fence.observedLoss())

        val ordinary = GpuProducerLossFence()
        assertEquals(null, ordinary.beginIntentionalClose())
        assertFalse(ordinary.observeLoss(IllegalStateException("ordinary close callback")))
        assertEquals(null, ordinary.observedLoss())
    }

    @Test fun longAudioCannotCoverSubSecondVideoOrLargeStartEndSkew() {
        assertFalse(gpuRecoverySpansAreUsable(GpuRecoverySampleSpan(0, 900_000), GpuRecoverySampleSpan(0, 1_050_000)))
        assertFalse(gpuRecoverySpansAreUsable(GpuRecoverySampleSpan(0, 1_900_000), GpuRecoverySampleSpan(150_000, 1_900_000)))
        assertFalse(gpuRecoverySpansAreUsable(GpuRecoverySampleSpan(0, 1_900_000), GpuRecoverySampleSpan(0, 2_020_000)))
        assertFalse(gpuRecoverySpansAreUsable(GpuRecoverySampleSpan(0, 1_900_000), null))
        assertTrue(gpuRecoverySpansAreUsable(GpuRecoverySampleSpan(0, 1_966_666), GpuRecoverySampleSpan(11_000, 1_996_000)))
    }

    @Test fun codecOrMuxFailureIsNotPromotedToARecoveredClip() {
        val muxFailure = IllegalStateException("no EOS")
        val thrown = assertThrows(IllegalStateException::class.java) {
            finishCapturedGpuNote(true, true, IllegalStateException("surface returned"), { false }) { throw muxFailure }
        }
        assertSame(muxFailure, thrown)
    }
}
