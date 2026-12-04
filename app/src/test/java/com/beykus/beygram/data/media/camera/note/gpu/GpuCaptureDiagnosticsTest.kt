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

        assertFalse(lifecycle.beginRecording())
        assertNull(lifecycle.finish(cancelled = true, failed = false))
        assertNull(lifecycle.finish(cancelled = false, failed = true))
    }

    @Test fun optOutNeverOpensOrPersistsATerminalReport() {
        val lifecycle = GpuCaptureDiagnosticLifecycle(enabled = false)

        assertFalse(lifecycle.beginRecording())
        assertNull(lifecycle.finish(cancelled = false, failed = true))
    }

    @Test fun startedReportEndsAsCancelledOrFailedExactlyOnce() {
        val cancelled = GpuCaptureDiagnosticLifecycle(enabled = true)
        assertTrue(cancelled.beginRecording())
        assertEquals(VideoNoteStatus.CANCELLED, cancelled.finish(cancelled = true, failed = false))
        assertNull(cancelled.finish(cancelled = false, failed = true))

        val failed = GpuCaptureDiagnosticLifecycle(enabled = true)
        assertTrue(failed.beginRecording())
        assertEquals(VideoNoteStatus.RECORDING_FAILED, failed.finish(cancelled = false, failed = true))
    }

    @Test fun concurrentLifecycleCancelAndDisposeFailureCloseReportOnlyOnce() {
        val lifecycle = GpuCaptureDiagnosticLifecycle(enabled = true)
        assertTrue(lifecycle.beginRecording())

        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val results = arrayOfNulls<String>(2)
        val cancel = Thread {
            ready.countDown()
            start.await()
            results[0] = lifecycle.finish(cancelled = true, failed = false)
        }
        val disposeFailure = Thread {
            ready.countDown()
            start.await()
            results[1] = lifecycle.finish(cancelled = false, failed = true)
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
    }
}
