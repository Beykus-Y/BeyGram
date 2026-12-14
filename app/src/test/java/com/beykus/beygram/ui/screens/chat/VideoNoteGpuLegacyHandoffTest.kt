package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.R
import com.beykus.beygram.data.media.GpuVideoNoteAvailability
import com.beykus.beygram.data.media.VideoMessageSettings
import com.beykus.beygram.data.media.VideoNoteBackendDispatcher
import com.beykus.beygram.data.media.VideoNoteBackendFactory
import com.beykus.beygram.data.media.VideoNoteBackendKind
import com.beykus.beygram.data.media.VideoNoteBackendSession
import com.beykus.beygram.data.media.VideoNoteCaptureRequest
import com.beykus.beygram.data.media.VideoNoteCaptureResult
import com.beykus.beygram.data.media.VideoNoteDestinationSnapshot
import com.beykus.beygram.data.media.VideoQualityPreset
import com.beykus.beygram.data.media.camera.note.gpu.GpuResourceReleaseTimeoutException
import com.beykus.beygram.data.media.camera.note.gpu.isCurrentGpuVideoNoteLifecycleCallback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Production handoff after a prepared GPU take fails before recording, e.g. preview attachment. */
class VideoNoteGpuLegacyHandoffTest {
    @Test
    fun acknowledgedGpuReleaseStartsLegacyOnlyAfterwardsAndKeepsExistingTake() = runTest {
        val events = mutableListOf<String>()
        val take = ExistingTake(File("existing-take.mp4"), "existing-session")
        var legacyTake: ExistingTake? = null
        val gpu = FakeSession(events)
        val backend = dispatcher(gpu)
        val selection = backend.prepareGpuOnly(request())

        val result = releaseGpuThenStartLegacy(
            take = take,
            settings = request().settings,
            releaseGpu = {
                runCatching { backend.releaseGpuBeforeLegacyFallback(selection) {} }
                    .exceptionOrNull()
            },
            availableBytes = { events += "disk-check"; Long.MAX_VALUE },
            startLegacy = { fallbackTake, durationLimitMs ->
                assertEquals(60_000L, durationLimitMs)
                events += "legacy-prepare"
                legacyTake = fallbackTake
                true
            }
        )

        assertEquals(GpuLegacyStart.Started, result)
        assertEquals(listOf("gpu-cancel", "disk-check", "legacy-prepare"), events)
        assertSame(take, legacyTake)
        assertEquals("existing-take.mp4", legacyTake?.output?.path)
        assertEquals("existing-session", legacyTake?.sessionName)
    }

    @Test
    fun unacknowledgedGpuCleanupNeverBindsLegacyAndRequiresExplicitRetry() = runTest {
        val events = mutableListOf<String>()
        val take = ExistingTake(File("existing-take.mp4"), "existing-session")
        val gpu = FakeSession(events, cancelFailure = GpuResourceReleaseTimeoutException())
        val backend = dispatcher(gpu)
        val selection = backend.prepareGpuOnly(request())

        val result = releaseGpuThenStartLegacy(
            take = take,
            settings = request().settings,
            releaseGpu = {
                runCatching { backend.releaseGpuBeforeLegacyFallback(selection) {} }
                    .exceptionOrNull()
            },
            availableBytes = { error("Unreleased GPU take must not progress to storage admission") },
            startLegacy = { _, _ -> events += "legacy-prepare"; true }
        )

        val notStarted = result as GpuLegacyStart.NotStarted
        assertTrue(notStarted.failure is GpuResourceReleaseTimeoutException)
        assertTrue(notStarted.retryRequired)
        assertEquals(R.string.video_note_gpu_cleanup_failed, gpuLegacyFailureMessage(false, notStarted))
        assertEquals(listOf("gpu-cancel"), events)
        assertFalse(selection.hasStarted)
    }

    @Test
    fun unsupportedGpuLongModeContinuesTheRequestedHourOnLegacy() = runTest {
        val settings = request().settings.copy(preset = VideoQualityPreset.High, longRecordingEnabled = true)
        val take = ExistingTake(File("existing-take.mp4"), "existing-session")
        val requiredBytes = videoPeakStorageBytes(videoCameraBitrate(settings), durationSeconds = 3_600)
        var legacyStarts = 0

        // Long GPU preflight rejects before creating a session; the release callback is a no-op.
        val result = releaseGpuThenStartLegacy(
            take = take,
            settings = settings,
            releaseGpu = { null },
            availableBytes = { requiredBytes },
            startLegacy = { fallbackTake, durationLimitMs ->
                assertSame(take, fallbackTake)
                assertEquals(3_600_000L, durationLimitMs)
                legacyStarts++
                true
            }
        )

        assertEquals(GpuLegacyStart.Started, result)
        assertEquals(1, legacyStarts)
    }

    @Test
    fun freeSpaceForTheShortGpuExperimentDoesNotAdmitALongLegacyTake() = runTest {
        val settings = request().settings.copy(preset = VideoQualityPreset.High, longRecordingEnabled = true)
        val gpuLimitMs = videoNoteRecordingDurationLimitMs(settings)
        val gpuBudget = videoPeakStorageBytes(videoCameraBitrate(settings), durationSeconds = (gpuLimitMs + 999L) / 1000L)
        assertTrue(gpuBudget < videoPeakStorageBytes(videoCameraBitrate(settings), durationSeconds = 3_600))
        val result = releaseGpuThenStartLegacy(
            take = ExistingTake(File("existing-take.mp4"), "existing-session"),
            settings = settings,
            releaseGpu = { null },
            availableBytes = { gpuBudget },
            startLegacy = { _, _ -> error("CameraX opened without the required free space") }
        ) as GpuLegacyStart.NotStarted

        assertEquals(R.string.recorder_storage_low, gpuLegacyFailureMessage(false, result))
    }

    @Test
    fun cancellingWhileGpuReleaseIsDelayedDoesNotBindLegacyOrBlockTheNextPress() = runTest {
        val events = mutableListOf<String>()
        val oldTake = ExistingTake(File("existing-take.mp4"), "existing-session")
        var activeTake: ExistingTake? = oldTake
        var generation = 1
        val gpu = FakeSession(events)
        val backend = dispatcher(gpu)
        val selection = backend.prepareGpuOnly(request())
        val releaseEntered = CompletableDeferred<Unit>()
        val finishRelease = CompletableDeferred<Unit>()

        val startup = launch {
            runGpuVideoNoteStartup(onCancellation = {
                events += "cancel-cleanup"
                if (isCurrentGpuVideoNoteLifecycleCallback(1, generation, oldTake, activeTake)) activeTake = null
            }) {
                releaseGpuThenStartLegacy(
                    take = oldTake,
                    settings = request().settings,
                    releaseGpu = {
                        // Model the synchronous, bounded GPU release that cannot be interrupted mid-call.
                        withContext(NonCancellable) {
                            releaseEntered.complete(Unit)
                            finishRelease.await()
                            backend.releaseGpuBeforeLegacyFallback(selection) {}
                        }
                        null
                    },
                    availableBytes = { error("Cancelled startup must not reach disk admission") },
                    startLegacy = { _, _ -> error("Cancelled startup must not bind CameraX") }
                )
            }
        }

        releaseEntered.await()
        startup.cancel()
        assertSame(oldTake, activeTake) // Retain the owner's gate until its camera release settles.
        finishRelease.complete(Unit)
        startup.join()

        assertTrue(startup.isCancelled)
        assertEquals(listOf("gpu-cancel", "cancel-cleanup"), events)
        val nextTake = ExistingTake(File("next-take.mp4"), "next-session")
        check(activeTake == null) { "A cancelled handoff left the next recording blocked" }
        generation++
        activeTake = nextTake
        assertFalse(isCurrentGpuVideoNoteLifecycleCallback(1, generation, oldTake, activeTake))
        assertSame(nextTake, activeTake)
    }

    private fun dispatcher(gpu: VideoNoteBackendSession) = VideoNoteBackendDispatcher(
        legacyFactory = VideoNoteBackendFactory { error("legacy recording remains owned by VideoNoteRecorder") },
        gpuFactory = { VideoNoteBackendFactory { gpu } },
        gpuAvailability = { GpuVideoNoteAvailability(true) }
    )

    private fun request() = VideoNoteCaptureRequest(
        output = File("existing-take.mp4"),
        settings = VideoMessageSettings(gpuVideoNotesEnabled = true),
        destination = VideoNoteDestinationSnapshot(chatId = 7L, topicId = 0L, accountId = "account", replyToMessageId = null),
        sessionId = "existing-session"
    )

    private data class ExistingTake(val output: File, val sessionName: String)

    private class FakeSession(
        private val events: MutableList<String>,
        private val cancelFailure: Exception? = null
    ) : VideoNoteBackendSession {
        override val kind = VideoNoteBackendKind.GpuSinglePass

        override fun start() {
            events += "gpu-start"
        }

        override fun stop(): VideoNoteCaptureResult = error("stop is not part of the fallback regression")

        override fun cancel() {
            events += "gpu-cancel"
            cancelFailure?.let { throw it }
        }

        override fun close() = Unit
    }
}
