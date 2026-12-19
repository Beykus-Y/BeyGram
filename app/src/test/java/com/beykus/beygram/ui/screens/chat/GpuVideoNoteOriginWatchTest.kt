package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.media.camera.note.gpu.GpuCaptureTiming
import com.beykus.beygram.data.media.camera.note.gpu.GpuCaptureTimingSource
import com.beykus.beygram.data.media.camera.note.gpu.GpuProducerLossFence
import com.beykus.beygram.data.media.camera.note.gpu.finishCapturedGpuNote
import com.beykus.beygram.data.media.camera.note.gpu.isCurrentGpuVideoNoteLifecycleCallback
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The recorder's real watcher/ownership predicate, with a deterministic BOOTTIME and worker. */
@OptIn(ExperimentalCoroutinesApi::class)
class GpuVideoNoteOriginWatchTest {
    @Test
    fun aTakeWithoutFirstFrameTimesOutOnceAndDoesNotPoisonTheNextTake() = runTest {
        val fixture = Fixture(this)
        val old = FakeGpuTiming()
        val pending = fixture.claim(old)
        advanceTimeBy(14_999)
        assertEquals(emptyList<String>(), fixture.terminalEvents)
        assertTrue(pending.isActive)

        advanceTimeBy(1)
        runCurrent()
        assertTrue(pending.isCompleted)
        assertNull(fixture.activeTake)
        assertEquals(listOf("gpu-terminal-cleanup"), fixture.terminalEvents)
        old.captureOriginNs = currentTime * 1_000_000L

        val fresh = FakeGpuTiming()
        val next = fixture.claim(fresh)
        runCurrent()
        fresh.captureOriginNs = currentTime * 1_000_000L
        advanceTimeBy(100)
        runCurrent()
        assertTrue(next.isCompleted)
        assertEquals(listOf(fresh.captureOriginNs), fixture.started)
        assertEquals(listOf("gpu-terminal-cleanup"), fixture.terminalEvents)
    }

    @Test
    fun workerFailureBeforeOriginAbortsPromptlyInsteadOfWaitingForDeadline() = runTest {
        val fixture = Fixture(this)
        val worker = FakeGpuTiming()
        val pending = fixture.claim(worker)
        runCurrent()
        worker.captureFailedBeforeOrigin = true
        advanceTimeBy(100)
        runCurrent()
        assertTrue(pending.isCompleted)
        assertNull(fixture.activeTake)
        assertEquals(listOf("gpu-terminal-cleanup"), fixture.terminalEvents)
        assertEquals(emptyList<Long>(), fixture.started)
    }

    @Test
    fun staleAndCancelledObserversCannotStartOrAbortAReplacement() = runTest {
        val fixture = Fixture(this)
        val old = FakeGpuTiming()
        val oldJob = fixture.claim(old)
        runCurrent()
        val replacement = FakeGpuTiming()
        val newJob = fixture.claim(replacement)
        old.captureFailedBeforeOrigin = true
        advanceTimeBy(100)
        runCurrent()
        assertTrue(oldJob.isCompleted)
        assertTrue(newJob.isActive)
        assertEquals(emptyList<String>(), fixture.terminalEvents)

        newJob.cancel()
        replacement.captureOriginNs = currentTime * 1_000_000L
        advanceTimeBy(15_000)
        runCurrent()
        assertEquals(emptyList<Long>(), fixture.started)
        assertEquals(emptyList<String>(), fixture.terminalEvents)
    }

    @Test
    fun currentGpuWorkerCompletionFinalizesPromptlyWithoutWaitingForMaximum() = runTest {
        val timing = FakeGpuTiming()
        val updates = mutableListOf<Long>()
        val finishes = mutableListOf<Long>()
        val watcher = launch {
            watchGpuVideoNoteCompletion(
                timing = timing, originNs = 0L, limitMs = 59_500L,
                nowNs = { currentTime * 1_000_000L }, ownsTake = { true },
                onElapsed = { updates += it }, onFinish = { finishes += currentTime },
            )
        }
        runCurrent()
        advanceTimeBy(1_750)
        timing.captureTerminated = true
        advanceTimeBy(50)
        runCurrent()
        assertTrue(watcher.isCompleted)
        assertEquals(listOf(1_800L), finishes)
        assertEquals(1_800L, updates.last())
    }

    @Test
    fun stalePostOriginWorkerCannotCompleteAnotherTake() = runTest {
        val old = FakeGpuTiming()
        var ownsTake = true
        val finishes = mutableListOf<Long>()
        val watcher = launch {
            watchGpuVideoNoteCompletion(
                timing = old, originNs = 0L, limitMs = 59_500L,
                nowNs = { currentTime * 1_000_000L }, ownsTake = { ownsTake },
                onElapsed = {}, onFinish = { finishes += currentTime },
            )
        }
        runCurrent()
        ownsTake = false
        old.captureTerminated = true
        advanceTimeBy(100)
        runCurrent()
        assertTrue(watcher.isCompleted)
        assertTrue(finishes.isEmpty())
    }

    @Test
    fun interruptedGpuClipsNeverEnterTheAutomaticSendQueue() {
        assertTrue(gpuVideoNoteNeedsPreview(previewRequested = false, cameraInterrupted = true))
        assertTrue(gpuVideoNoteNeedsPreview(previewRequested = true, cameraInterrupted = false))
        assertEquals(false, gpuVideoNoteNeedsPreview(previewRequested = false, cameraInterrupted = false))
    }

    @Test
    fun lossDuringEosForcesPreviewEvenWhenUserRequestedAutomaticSend() {
        val fence = GpuProducerLossFence()
        val interrupted = finishCapturedGpuNote(
            hasTimestampedVideo = true, hasTimestampedAudio = true,
            cameraLoss = fence.observedLoss(), cancelled = { false },
            sealCameraProducer = fence::beginIntentionalClose,
        ) {
            // The producer reports loss while the encoder is draining, after the last poll.
            assertTrue(fence.observeLoss(IllegalStateException("producer returned at EOS")))
        }
        assertTrue(interrupted)
        assertTrue(gpuVideoNoteNeedsPreview(previewRequested = false, cameraInterrupted = interrupted))
    }

    private class Fixture(private val scope: TestScope) {
        private var generation = 0
        var activeTake: Any? = null
            private set
        val started = mutableListOf<Long>()
        val terminalEvents = mutableListOf<String>()

        fun claim(timing: FakeGpuTiming): Job {
            val owned = Any().also { activeTake = it }
            val attempt = ++generation
            return scope.launch {
                watchGpuVideoNoteOrigin(
                    timing = timing,
                    nowNs = { scope.currentTime * 1_000_000L },
                    ownsTake = { isCurrentGpuVideoNoteLifecycleCallback(attempt, generation, owned, activeTake) },
                    onOrigin = { started += it },
                    onStartupFailure = {
                        terminalEvents += "gpu-terminal-cleanup"
                        activeTake = null
                    }
                )
            }
        }
    }

    private class FakeGpuTiming : GpuCaptureTimingSource {
        override var captureOriginNs: Long? = null
        override var captureFailedBeforeOrigin: Boolean = false
        override var captureTerminated: Boolean = false
        override val captureTiming: GpuCaptureTiming? = null
    }
}
