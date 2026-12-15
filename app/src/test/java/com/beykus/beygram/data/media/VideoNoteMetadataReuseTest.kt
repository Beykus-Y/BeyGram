package com.beykus.beygram.data.media

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * #1471 D1: [VideoNoteProcessor.inspectGpuOutput] already reopens the finalized output for the complete
 * validation and returns its width, height and duration. The outgoing record must use that validated
 * metadata instead of opening the same file with a second, identical retriever setup.
 */
class VideoNoteMetadataReuseTest {
    private fun validatedResult(file: File, durationMs: Long = 12_345L) = VideoNoteCaptureResult(
        file = file,
        durationMs = durationMs,
        width = 480,
        height = 480,
        videoMime = "video/avc",
        audioMime = "audio/mp4a-latm",
        decodedFrameCount = 3,
        maskVerified = true,
        firstVideoSampleIsSync = true
    )

    @Test
    fun `outgoing metadata equals the validated result without reopening the source`() {
        // A missing file proves that building the outgoing record cannot fall back to another retriever read.
        val source = File("build/tmp/missing-validated-video-note.mp4")
        assertFalse(source.exists())

        val metadata = validatedGpuMetadata(validatedResult(source))

        assertEquals(VideoMetadata(width = 480, height = 480, durationMs = 12_345L), metadata)
        assertFalse(source.exists())
    }

    @Test
    fun `the three validation probes still use their own timestamps`() {
        val positions = mutableListOf<Long>()

        countDecodableProbeFrames(10_000L) { positionUs ->
            positions += positionUs
            null
        }

        assertEquals(listOf(0L, 5_000_000L, 9_000_000L), positions)
    }

    @Test
    fun `the thumbnail frame stays separate from the validation probes`() {
        assertEquals(200_000L, THUMBNAIL_TIME_US)
        assertFalse(listOf(0L, 5_000_000L, 9_000_000L).contains(THUMBNAIL_TIME_US))
    }
}
