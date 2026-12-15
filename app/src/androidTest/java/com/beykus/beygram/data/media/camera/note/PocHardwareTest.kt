package com.beykus.beygram.data.media.camera.note

import android.Manifest
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.MainActivity
import com.beykus.beygram.data.media.VideoNoteProcessor
import com.beykus.beygram.data.media.camera.note.gpu.GpuVideoNoteWriter
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.UUID
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PocHardwareTest {
    @Test
    fun recordRequestedPhysicalCamera() {
        val args = InstrumentationRegistry.getArguments()
        val lens = args.getString("cameraPocFacing")
        assumeTrue("Requires explicit isolated hardware run", lens != null)
        val facing = when (lens) {
            "front" -> CameraSelector.LENS_FACING_FRONT
            "rear" -> CameraSelector.LENS_FACING_BACK
            else -> error("cameraPocFacing must be front or rear")
        }
        val requestedDuration = args.getString("cameraPocDurationMs")?.toLong() ?: 1000L
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.packageName == "com.beykus.beygram.camera.poc") { "Wrong target application ID" }
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.CAMERA)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val file = File(context.cacheDir, "camera-poc-${UUID.randomUUID()}.mp4")
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                lateinit var lifecycleOwner: MainActivity
                it.onActivity { activity -> lifecycleOwner = activity }
                val timings = GpuVideoNoteWriter.record(file, context, lifecycleOwner, facing, requestedDuration)
                val validated = runBlocking { VideoNoteProcessor(context).inspectGpuOutput(file) }
                val tracks = checkPocTracks(file)
                checkPocMask(file, listOf(tracks.video.firstUs, (tracks.video.firstUs + tracks.video.lastUs) / 2,
                    tracks.video.lastUs), synthetic = false)
                Log.i("BGCameraPoc", "backend=production lens=$lens requestedMs=$requestedDuration capture=$timings mux=$tracks validated=$validated")
                assertTrue(abs(tracks.offsetUs) <= 100_000)
                assertTrue(abs(tracks.driftUs) <= 100_000)
                assertTrue(abs(timings.audioClockDriftNs) <= 100_000_000L)
                val observedFps = (tracks.video.frames - 1) * 1_000_000.0 /
                    (tracks.video.lastUs - tracks.video.firstUs)
                assertTrue("Expected a real 30 FPS camera session, measured " + observedFps,
                    observedFps in 27.0..33.0)
                assertTrue(tracks.video.maxGapUs <= 150_000L)
                assertTrue(tracks.video.lastUs >= requestedDuration * 1000 - 150_000L)
            }
        } finally {
            file.delete()
        }
    }
}
