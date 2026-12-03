package com.beykus.beygram.data.media.camera.note.gpu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuCameraPreflightOwnerTest {
    @Test fun gpuIsSelectedOnlyAfterBindAndRenderedUsableFrame() {
        val clock = FakeClock()
        val source = FakeSource(clock, frameAfterPolls = 2)
        val result = owner(clock).prepare { source }

        assertTrue(source.bound)
        assertEquals(2, source.polls)
        assertEquals(0, source.closeCount)
        val ready = result as GpuCameraPreflightResult.Ready
        ready.close()
        assertEquals(1, source.closeCount)
    }

    @Test fun readyCameraLeaseTransfersExactlyOnceAndLeavesReleaseToCaptureOwner() {
        val clock = FakeClock()
        val source = FakeSource(clock)
        val ready = owner(clock).prepare { source } as GpuCameraPreflightResult.Ready

        assertTrue(ready.transferSource() === source)
        ready.close()
        assertEquals(0, source.closeCount)
        var rejected = false
        try { ready.transferSource() } catch (_: IllegalStateException) { rejected = true }
        assertTrue(rejected)
        source.close()
        assertEquals(1, source.closeCount)
    }

    @Test fun disposingBeforeTransferClosesThePreparedCameraExactlyOnce() {
        val clock = FakeClock()
        val source = FakeSource(clock)
        val ready = owner(clock).prepare { source } as GpuCameraPreflightResult.Ready

        ready.close()
        ready.close()
        assertEquals(1, source.closeCount)
        var rejected = false
        try { ready.transferSource() } catch (_: IllegalStateException) { rejected = true }
        assertTrue(rejected)
    }

    @Test fun bindFailureClosesOnlyItsSourceAndFallsBack() {
        val clock = FakeClock()
        val source = FakeSource(clock, bindFailure = "CameraX bind rejected")

        val result = owner(clock).prepare { source }

        assertEquals("CameraX bind rejected", (result as GpuCameraPreflightResult.LegacyFallback).reason)
        assertEquals(1, source.closeCount)
    }

    @Test fun timeoutClosesBoundSourceBeforeReturningFallback() {
        val clock = FakeClock()
        val source = FakeSource(clock, frameAfterPolls = Int.MAX_VALUE)

        val result = owner(clock, timeoutMs = 12).prepare { source }

        assertTrue((result as GpuCameraPreflightResult.LegacyFallback).reason.contains("Timed out"))
        assertTrue(source.bound)
        assertEquals(1, source.closeCount)
    }

    @Test fun bindCompletingAfterDeadlineCannotSelectGpu() {
        val clock = FakeClock()
        val source = FakeSource(clock, bindDurationMs = 13)

        val result = owner(clock, timeoutMs = 12).prepare { source }

        assertTrue((result as GpuCameraPreflightResult.LegacyFallback).reason.contains("Timed out"))
        assertEquals(1, source.closeCount)
    }

    @Test fun surfaceLossBeforeFirstFrameClosesAndFallsBack() {
        val clock = FakeClock()
        val source = FakeSource(clock, frameAfterPolls = Int.MAX_VALUE, loseSurfaceAfterPolls = 1)

        val result = owner(clock).prepare { source }

        assertTrue((result as GpuCameraPreflightResult.LegacyFallback).reason.contains("Surface was lost"))
        assertEquals(1, source.closeCount)
    }

    @Test fun surfaceLossBeforeReadyLeaseTransferRevokesGpuSelection() {
        val clock = FakeClock()
        lateinit var source: FakeSource
        source = FakeSource(clock, afterFrame = { source.signalSurfaceLoss() })

        val result = owner(clock).prepare { source }

        assertTrue((result as GpuCameraPreflightResult.LegacyFallback).reason.contains("Surface was lost"))
        assertEquals(1, source.closeCount)
    }

    @Test fun cancellationClosesSourceBeforeFallback() {
        val clock = FakeClock()
        val preflight = owner(clock, timeoutMs = 100)
        val source = FakeSource(clock, frameAfterPolls = Int.MAX_VALUE)
        clock.onPause = { preflight.cancelActive() }

        val result = preflight.prepare { source }

        assertTrue((result as GpuCameraPreflightResult.Cancelled).reason.contains("cancelled"))
        assertEquals(1, source.closeCount)
    }

    @Test fun lateSurfaceCallbackFromTimedOutAttemptCannotPoisonNextAttempt() {
        val clock = FakeClock()
        val preflight = owner(clock, timeoutMs = 8)
        val old = FakeSource(clock, frameAfterPolls = Int.MAX_VALUE)
        val first = preflight.prepare { old } as GpuCameraPreflightResult.LegacyFallback
        assertTrue(first.reason.contains("Timed out"))

        val current = FakeSource(clock, frameAfterPolls = 1, beforeFrame = { old.signalSurfaceLoss() })
        val second = preflight.prepare { current }

        assertTrue(second is GpuCameraPreflightResult.Ready)
        (second as GpuCameraPreflightResult.Ready).close()
        assertEquals(1, current.closeCount)
    }

    @Test fun staleFrameFromPreviousAttemptDoesNotMakeNewAttemptReady() {
        val clock = FakeClock()
        val preflight = owner(clock, timeoutMs = 8)
        val old = FakeSource(clock, frameAfterPolls = Int.MAX_VALUE)
        preflight.prepare { old }

        val current = FakeSource(clock, frameAfterPolls = Int.MAX_VALUE, beforeFrame = { old.signalFirstFrame() })
        val result = preflight.prepare { current }

        assertTrue(result is GpuCameraPreflightResult.LegacyFallback)
        assertEquals(1, current.closeCount)
    }

    @Test fun failedAttemptDoesNotCloseAnUnrelatedSource() {
        val clock = FakeClock()
        val failed = FakeSource(clock, bindFailure = "bind failed")
        val unrelated = FakeSource(clock)

        owner(clock).prepare { failed }

        assertEquals(1, failed.closeCount)
        assertEquals(0, unrelated.closeCount)
        assertFalse(unrelated.bound)
    }

    private fun owner(clock: FakeClock, timeoutMs: Long = 40) =
        GpuCameraPreflightOwner(clock, timeoutMs = timeoutMs, pollIntervalMs = 2)

    private class FakeClock(var nowMs: Long = 0) : GpuPreflightClock {
        var onPause: (() -> Unit)? = null
        override fun elapsedRealtimeMs(): Long = nowMs
        override fun pause(durationMs: Long) {
            onPause?.also { onPause = null }?.invoke()
            nowMs += durationMs
        }
    }

    private class FakeSource(
        private val clock: FakeClock,
        private val frameAfterPolls: Int = 1,
        private val bindFailure: String? = null,
        private val bindDurationMs: Long = 0,
        private val loseSurfaceAfterPolls: Int = Int.MAX_VALUE,
        private val beforeFrame: (() -> Unit)? = null,
        private val afterFrame: (() -> Unit)? = null
    ) : GpuCameraPreflightSource {
        var bound = false
        var polls = 0
        var closeCount = 0
        private var onSurfaceLost: (() -> Unit)? = null
        private var onFrame: (() -> Unit)? = null

        override fun bind(deadlineElapsedRealtimeMs: Long, onUsableFrame: () -> Unit, onSurfaceLost: () -> Unit) {
            this.onSurfaceLost = onSurfaceLost
            this.onFrame = onUsableFrame
            if (bindFailure != null) error(bindFailure)
            clock.nowMs += bindDurationMs
            bound = true
            if (clock.elapsedRealtimeMs() >= deadlineElapsedRealtimeMs) return
        }

        override fun hasUsableFrame(deadlineElapsedRealtimeMs: Long): Boolean {
            polls++
            if (polls == loseSurfaceAfterPolls) onSurfaceLost?.invoke()
            if (polls == frameAfterPolls) {
                beforeFrame?.invoke()
                onFrame?.invoke()
                afterFrame?.invoke()
                return true
            }
            return false
        }

        fun signalSurfaceLoss() { onSurfaceLost?.invoke() }
        fun signalFirstFrame() { onFrame?.invoke() }
        override fun close() { closeCount++ }
    }
}
