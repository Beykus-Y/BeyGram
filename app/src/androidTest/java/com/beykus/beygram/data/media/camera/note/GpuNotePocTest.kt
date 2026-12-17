package com.beykus.beygram.data.media.camera.note

import android.graphics.Color
import android.util.Log
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.data.media.GpuVideoNoteFormat
import com.beykus.beygram.data.media.VIDEO_NOTE_MAX_MS
import com.beykus.beygram.data.media.VideoNoteProcessor
import com.beykus.beygram.data.media.camera.note.gpu.GPU_VIDEO_NOTE_MAX_CAPTURE_MS
import com.beykus.beygram.data.media.camera.note.gpu.GpuVideoNoteWriter
import com.beykus.beygram.data.media.camera.note.gpu.verifyGpuInterruptedTrackSpans
import kotlinx.coroutines.runBlocking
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
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class GpuNotePocTest {
    @Test fun oneSecond() = checkClip(1000)
    @Test fun fifteenSeconds() = checkClip(15_000)
    @Test fun normalLengthUsingProductionWriter() = checkClip(GPU_VIDEO_NOTE_MAX_CAPTURE_MS, production = true)

    @Test
    fun cancelProductionWriterAfterFifteenSecondsOfInputAndOpenAnotherTake() = withOutput { output ->
        var cancel = false
        assertThrows(CancellationException::class.java) {
            GpuVideoNoteWriter.encodeTestPattern(
                output, GPU_VIDEO_NOTE_MAX_CAPTURE_MS,
                audioSample = { index ->
                    if (index >= 16 * GpuVideoNoteFormat.AUDIO_SAMPLE_RATE) cancel = true
                    testTone(index)
                },
                cancelled = { cancel }
            )
        }
        assertTrue("Cancellation must be triggered beyond the old cap", cancel)
        assertFalse("Cancelled capture left a partial MP4", output.exists())
        GpuVideoNoteWriter.encodeTestPattern(output, 1_000L, ::testTone)
        checkPocTracks(output, GpuNotePoc.FPS)
    }

    @Test
    fun interruptedProductionWriterFinalizesOnlyTheAlreadyMaskedPrefix() = withOutput { output ->
        // Simulate CameraX loss after two seconds, with a four-second requested test pattern.
        // The pixels/PCM are synthetic; the production codecs, EOS, muxer and inspector are real.
        val frames = 2 * GpuVideoNoteFormat.FPS
        val interrupted = GpuVideoNoteWriter.encodeTestPattern(
            output, 4_000L, ::testTone, simulateCameraLossAfterFrames = frames
        )
        assertTrue(interrupted)
        verifyGpuInterruptedTrackSpans(output)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val result = runBlocking { VideoNoteProcessor(context).inspectGpuOutput(output) }
        assertTrue("Unexpected salvaged duration ${result.durationMs}", result.durationMs in 1_950L..2_100L)
        assertTrue(result.maskVerified && result.firstVideoSampleIsSync)
        val report = checkPocTracks(output, frames)
        checkPocMask(output, listOf(0L, 1_000_000L, report.video.lastUs), synthetic = true)
    }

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

    private fun checkClip(durationMs: Long, production: Boolean = false) = withOutput { output ->
        val frames = (durationMs * GpuNotePoc.FPS / 1000).toInt()
        if (production) GpuVideoNoteWriter.encodeTestPattern(output, durationMs, ::testTone)
        else GpuNotePoc.recordSyntheticClip(output, frames)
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
        if (production) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val result = runBlocking { VideoNoteProcessor(context).inspectGpuOutput(output) }
            val maxExpectedBytes = 16L * 1024 * 1024  // 1.4 Mbps video + 96 kbps audio; allow codec/container variance.
            assertTrue(result.durationMs in (durationMs - 35)..VIDEO_NOTE_MAX_MS)
            assertTrue("Unexpected output size: ${output.length()}", output.length() in 1L..maxExpectedBytes)
            Log.i("BGCameraGpuDuration", "production_writer durationMs=${result.durationMs} bytes=${output.length()} tracks=$report")
        }
    }

    private fun testTone(index: Int): Short {
        val sampleRate = GpuVideoNoteFormat.AUDIO_SAMPLE_RATE
        return if (index % sampleRate < sampleRate / 10) {
            (sin(index * 2.0 * Math.PI * 880 / sampleRate) * 8000).toInt().toShort()
        } else 0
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
