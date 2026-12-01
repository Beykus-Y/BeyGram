package com.beykus.beygram.data.media.camera.note

import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GpuNotePocTest {
    @Test
    fun syntheticGpuClipHasAvcAacAndNoImageOutsideTheCircle() {
        // Instrumentation runs under the target UID, which owns this private cache.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.cacheDir, "gpu-note-" + UUID.randomUUID() + ".mp4")
        try {
            GpuNotePoc.recordSyntheticClip(output, frameCount = 36)
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(output.absolutePath)
                val tracks = (0 until extractor.trackCount).associateBy {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                }
                val video = tracks.getValue(MediaFormat.MIMETYPE_VIDEO_AVC)
                val format = extractor.getTrackFormat(video)
                assertEquals(480, format.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(480, format.getInteger(MediaFormat.KEY_HEIGHT))
                assertTrue(tracks.containsKey(MediaFormat.MIMETYPE_AUDIO_AAC))
                extractor.selectTrack(video)
                assertTrue(extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                var frames = 0
                var previous = -1L
                while (extractor.sampleTrackIndex >= 0) {
                    assertTrue(extractor.sampleTime > previous)
                    previous = extractor.sampleTime
                    frames++
                    if (!extractor.advance()) break
                }
                assertEquals(36, frames)
            } finally {
                extractor.release()
            }
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(output.absolutePath)
                for (timeUs in listOf(0L, 400_000L, 1_000_000L)) {
                    val frame = checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST))
                    try {
                        assertEquals(480, frame.width)
                        assertEquals(480, frame.height)
                        assertTrue(Color.red(frame.getPixel(240, 240)) > 120)
                        for (y in 0 until frame.height step 4) {
                            for (x in 0 until frame.width step 4) {
                                val dx = x - 239.5
                                val dy = y - 239.5
                                if (dx * dx + dy * dy < 240 * 240) continue
                                val color = frame.getPixel(x, y)
                                assertTrue("unmasked pixel at ($x, $y), t=$timeUs", Color.red(color) <= 24)
                                assertTrue(Color.green(color) <= 24)
                                assertTrue(Color.blue(color) <= 24)
                            }
                        }
                    } finally {
                        frame.recycle()
                    }
                }
            }
        } finally {
            output.delete()
        }
    }
}
