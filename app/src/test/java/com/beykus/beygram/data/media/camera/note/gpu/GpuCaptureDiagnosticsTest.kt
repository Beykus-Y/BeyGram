package com.beykus.beygram.data.media.camera.note.gpu

import org.junit.Assert.assertEquals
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
}
