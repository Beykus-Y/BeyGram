package com.beykus.beygram.data.media.camera.note.gpu

import com.beykus.beygram.data.media.VideoNoteStatus
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuCaptureDiagnosticsTest {
    @Test fun formatsWriterMeasurementsWithSignedAvOffsetsAndNoMediaIdentity() {
        val timing = GpuCaptureTiming(
            videoFrames = 451,
            discardedFrames = 17,
            audioStartOffsetNs = -2_500_000,
            audioClockDriftNs = 780_000,
            audioEndOffsetNs = 11_250_000
        )

        assertEquals(
            "gpu_capture_timing video_frames=451 discarded_frames=17 " +
                "audio_start_offset_ms=-2.500 audio_clock_drift_ms=0.780 audio_end_offset_ms=11.250",
            timing.toDiagnosticEntry()
        )
    }

    @Test fun cancelledPreStartTakeNeverOpensARecordingReport() {
        val lifecycle = GpuCaptureDiagnosticLifecycle(enabled = true)
        val reportEvents = mutableListOf<String>()

        assertNull(lifecycle.finish(cancelled = true, failed = false) { reportEvents += it })
        assertFalse(lifecycle.beginRecording { reportEvents += "recording" })
        assertNull(lifecycle.finish(cancelled = false, failed = true) { reportEvents += it })
        assertTrue(reportEvents.isEmpty())
    }

    @Test fun optOutNeverOpensOrPersistsATerminalReport() {
        val lifecycle = GpuCaptureDiagnosticLifecycle(enabled = false)

        val reportEvents = mutableListOf<String>()
        assertFalse(lifecycle.beginRecording { reportEvents += "recording" })
        assertNull(lifecycle.finish(cancelled = false, failed = true) { reportEvents += it })
        assertTrue(reportEvents.isEmpty())
    }

    @Test fun startedReportEndsAsCancelledOrFailedExactlyOnce() {
        val cancelled = GpuCaptureDiagnosticLifecycle(enabled = true)
        val cancelledEvents = mutableListOf<String>()
        assertTrue(cancelled.beginRecording { cancelledEvents += "recording" })
        assertEquals(VideoNoteStatus.CANCELLED,
            cancelled.finish(cancelled = true, failed = false) { cancelledEvents += it })
        assertNull(cancelled.finish(cancelled = false, failed = true) { cancelledEvents += it })
        assertEquals(listOf("recording", VideoNoteStatus.CANCELLED), cancelledEvents)

        val failed = GpuCaptureDiagnosticLifecycle(enabled = true)
        assertTrue(failed.beginRecording {})
        assertEquals(VideoNoteStatus.RECORDING_FAILED,
            failed.finish(cancelled = false, failed = true) {})
    }

    @Test fun concurrentCancellationAndLateStartCannotLeaveARecordingReportOpen() {
        val lifecycle = GpuCaptureDiagnosticLifecycle(enabled = true)
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        var began = false
        var terminal: String? = null
        val beginThread = Thread {
            ready.countDown()
            start.await()
            began = lifecycle.beginRecording { events += "recording" }
        }
        val cancelThread = Thread {
            ready.countDown()
            start.await()
            terminal = lifecycle.finish(cancelled = true, failed = false) { events += it }
        }

        beginThread.start()
        cancelThread.start()
        ready.await()
        start.countDown()
        beginThread.join()
        cancelThread.join()

        if (began) {
            assertEquals(listOf("recording", VideoNoteStatus.CANCELLED), events.toList())
            assertEquals(VideoNoteStatus.CANCELLED, terminal)
        } else {
            assertTrue(events.isEmpty())
            assertNull(terminal)
            assertFalse(lifecycle.beginRecording { events += "late recording" })
            assertTrue(events.isEmpty())
        }
    }

    @Test fun concurrentLifecycleCancelAndDisposeFailureCloseReportOnlyOnce() {
        val lifecycle = GpuCaptureDiagnosticLifecycle(enabled = true)
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        assertTrue(lifecycle.beginRecording { events += "recording" })

        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val results = arrayOfNulls<String>(2)
        val cancel = Thread {
            ready.countDown()
            start.await()
            results[0] = lifecycle.finish(cancelled = true, failed = false) { events += it }
        }
        val disposeFailure = Thread {
            ready.countDown()
            start.await()
            results[1] = lifecycle.finish(cancelled = false, failed = true) { events += it }
        }

        cancel.start()
        disposeFailure.start()
        ready.await()
        start.countDown()
        cancel.join()
        disposeFailure.join()

        val terminalStatuses = results.filterNotNull()
        assertEquals(1, terminalStatuses.size)
        assertTrue(
            terminalStatuses.single() == VideoNoteStatus.CANCELLED ||
                terminalStatuses.single() == VideoNoteStatus.RECORDING_FAILED
        )
        assertEquals(2, events.size)
        assertEquals("recording", events.first())
        assertEquals(terminalStatuses.single(), events.last())
    }
}
