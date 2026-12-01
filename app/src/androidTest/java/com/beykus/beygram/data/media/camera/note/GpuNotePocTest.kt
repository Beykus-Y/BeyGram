package com.beykus.beygram.data.media.camera.note

import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class GpuNotePocTest {
    @Test fun oneSecond() = checkClip(1000)
    @Test fun fifteenSeconds() = checkClip(15_000)
    @Test fun fiftyNineAndAHalfSeconds() = checkClip(59_500)

    @Test
    fun oesProducerCropRotationAndMirrorAreEncoded() = withOutput { output ->
        GpuNotePoc.recordOesFixture(output)
        checkPocTracks(output, GpuNotePoc.FPS)
        checkPocMask(output, listOf(0L, 500_000L), synthetic = false)
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(output.absolutePath)
            val frame = checkNotNull(retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST))
            try {
                checkColor(frame.getPixel(140, 140), Color.RED)
                checkColor(frame.getPixel(340, 140), Color.BLUE)
                checkColor(frame.getPixel(140, 340), Color.GREEN)
                checkColor(frame.getPixel(340, 340), Color.YELLOW)
            } finally {
                frame.recycle()
            }
        }
    }

    @Test
    fun cancelAndWriterFailureReleaseResourcesForTheNextTake() = withOutput { output ->
        var checks = 0
        assertThrows(CancellationException::class.java) {
            GpuNotePoc.recordSyntheticClip(output, GpuNotePoc.FPS) { ++checks > 30 }
        }
        assertFalse(output.exists())
        assertThrows(IOException::class.java) {
            GpuNotePoc.recordSyntheticClip(File(output, "subdirectory-missing.mp4"), GpuNotePoc.FPS)
        }
        assertFalse(output.exists())
        GpuNotePoc.recordSyntheticClip(output, GpuNotePoc.FPS)
        checkPocTracks(output, GpuNotePoc.FPS)
    }

    private fun checkClip(durationMs: Long) = withOutput { output ->
        val frames = (durationMs * GpuNotePoc.FPS / 1000).toInt()
        GpuNotePoc.recordSyntheticClip(output, frames)
        val report = checkPocTracks(output, frames)
        assertTrue("Start offset: $report", abs(report.offsetUs) <= 23_000)
        assertTrue("Drift: $report", abs(report.driftUs) <= 45_000)
        assertTrue("Audio frame gap: $report", report.audio.maxGapUs <= 25_000)
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(output.absolutePath)
            val actual = checkNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
            assertTrue("Unexpected duration $actual, expected $durationMs", actual in durationMs - 35..durationMs + 40)
        }
        checkPocMask(output, listOf(0L, durationMs * 500, report.video.lastUs), synthetic = true)
        checkPocDecodedTone(output, durationMs * 1000)
    }

    private fun withOutput(run: (File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.cacheDir, "gpu-note-" + UUID.randomUUID() + ".mp4")
        try {
            run(output)
        } finally {
            output.delete()
        }
    }

    private fun checkColor(actual: Int, expected: Int) {
        val diff = maxOf(abs(Color.red(actual) - Color.red(expected)),
            abs(Color.green(actual) - Color.green(expected)), abs(Color.blue(actual) - Color.blue(expected)))
        assertTrue("Color differs, actual=" + Color.valueOf(actual) + " expected=" + Color.valueOf(expected), diff <= 70)
    }
}
