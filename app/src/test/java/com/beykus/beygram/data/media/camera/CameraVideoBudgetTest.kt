package com.beykus.beygram.data.media.camera

import com.beykus.beygram.data.media.CameraTakeOutcome
import com.beykus.beygram.data.media.MediaLimits
import org.junit.Assert.*
import org.junit.Test

class CameraVideoBudgetTest {
    @Test
    fun qualityIsPreservedByEstimatingShorterDuration() {
        val audio = estimateCameraVideoBudget(3600, 10_000_000, true, Long.MAX_VALUE)
        val silent = estimateCameraVideoBudget(3600, 10_000_000, false, Long.MAX_VALUE)
        assertTrue(audio.estimatedSeconds in 1500..1800)
        assertTrue(audio.estimatedSeconds < silent.estimatedSeconds)
        assertTrue(audio.fileSizeLimitBytes < MediaLimits.MAX_VIDEO_BYTES)
        assertEquals(audio.fileSizeLimitBytes, silent.fileSizeLimitBytes)
        assertEquals(3600, estimateCameraVideoBudget(3600, 2_500_000, true, Long.MAX_VALUE).estimatedSeconds)
    }

    @Test
    fun diskHeadroomIsReservedAndZeroCannotMeanAnUnboundedRecord() {
        val empty = estimateCameraVideoBudget(60, 2_500_000, true, 0)
        assertEquals(0L, empty.fileSizeLimitBytes)
        assertFalse(empty.canStart)
        val local = estimateCameraVideoBudget(60, 2_500_000, false, 90L * 1024 * 1024)
        assertEquals(10L * 1024 * 1024, local.fileSizeLimitBytes)
        assertTrue(local.estimatedSeconds in 25..40)
    }

    @Test
    fun validLimitStopIsAcceptedAndOutsideTelegramLimitsIsRejected() {
        val max = MediaLimits.MAX_VIDEO_BYTES
        assertEquals(CameraTakeOutcome.Send, cameraRecordedVideoOutcome(2, true, 2200, false, max))
        assertEquals(CameraTakeOutcome.Failed, cameraRecordedVideoOutcome(2, false, 2200, false, max))
        assertEquals(CameraTakeOutcome.Failed, cameraRecordedVideoOutcome(2, true, 2200, false, max + 1))
        assertEquals(CameraTakeOutcome.Failed, cameraRecordedVideoOutcome(0, false, 3_600_001, true, max))
        assertEquals(CameraTakeOutcome.TooShort, cameraRecordedVideoOutcome(2, true, 950, false, max))
    }
}
