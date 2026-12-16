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

    @Test fun codecOrMuxFailureIsNotPromotedToARecoveredClip() {
        val muxFailure = IllegalStateException("no EOS")
        val thrown = assertThrows(IllegalStateException::class.java) {
            finishCapturedGpuNote(true, true, IllegalStateException("surface returned"), { false }) { throw muxFailure }
        }
        assertSame(muxFailure, thrown)
    }
}
