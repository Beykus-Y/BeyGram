package com.beykus.beygram.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CancellationException

class VideoNoteBackendTest {
    private val request = VideoNoteCaptureRequest(
        output = File("note.mp4"),
        settings = VideoMessageSettings(),
        destination = VideoNoteDestinationSnapshot(7L, 0L, "account", null),
        sessionId = "session"
    )

    @Test
    fun defaultOffUsesLegacyWithoutTouchingGpu() {
        var gpuTouched = false
        val selection = dispatcher(
            legacy = { FakeSession(VideoNoteBackendKind.LegacyCameraX) },
            gpuFactory = { gpuTouched = true; error("GPU factory must stay lazy") },
            availability = { gpuTouched = true; GpuVideoNoteAvailability(true) }
        ).prepare(request)

        assertEquals(VideoNoteBackendKind.LegacyCameraX, selection.session.kind)
        assertFalse(selection.requestedGpu)
        assertNull(selection.fallbackReason)
        assertFalse(gpuTouched)
    }

    @Test
    fun unsupportedGpuFallsBackBeforeRecordingWithReason() {
        var starts = 0
        val selection = dispatcher(
            legacy = { FakeSession(VideoNoteBackendKind.LegacyCameraX).also { starts++ } },
            gpuFactory = { error("unsupported must not construct GPU factory") },
            availability = { GpuVideoNoteAvailability(false, "No compatible AVC surface encoder") }
        ).prepare(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))

        assertEquals(VideoNoteBackendKind.LegacyCameraX, selection.session.kind)
        assertTrue(selection.requestedGpu)
        assertEquals("No compatible AVC surface encoder", selection.fallbackReason)
        assertEquals(1, starts)
    }

    @Test
    fun gpuPreparationFailureFallsBackAndNeverStartsFailedSession() {
        var legacyPrepared = false
        val selection = dispatcher(
            legacy = { legacyPrepared = true; FakeSession(VideoNoteBackendKind.LegacyCameraX) },
            gpuFactory = { VideoNoteBackendFactory { throw IllegalStateException("codec configure") } },
            availability = { GpuVideoNoteAvailability(true) }
        ).prepare(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))

        assertTrue(legacyPrepared)
        assertEquals(VideoNoteBackendKind.LegacyCameraX, selection.session.kind)
        assertEquals("GPU preparation failed: codec configure", selection.fallbackReason)
    }

    @Test
    fun cancelledGpuPreparationDoesNotOpenLegacyCamera() {
        var legacyPrepared = false
        val failure = runCatching {
            dispatcher(
                legacy = { legacyPrepared = true; FakeSession(VideoNoteBackendKind.LegacyCameraX) },
                gpuFactory = { VideoNoteBackendFactory { throw CancellationException("gesture released") } },
                availability = { GpuVideoNoteAvailability(true) }
            ).prepare(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))
        }.exceptionOrNull()

        assertTrue(failure is CancellationException)
        assertFalse(legacyPrepared)
    }

    @Test
    fun supportedGpuIsSelectedWithoutFallback() {
        val selection = dispatcher(
            legacy = { error("legacy must not prepare") },
            gpuFactory = { VideoNoteBackendFactory { FakeSession(VideoNoteBackendKind.GpuSinglePass) } },
            availability = { GpuVideoNoteAvailability(true) }
        ).prepare(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))

        assertEquals(VideoNoteBackendKind.GpuSinglePass, selection.session.kind)
        assertNull(selection.fallbackReason)
    }

    @Test
    fun preparedGpuCanBeReleasedBeforeLegacyFallbackStarts() {
        val events = mutableListOf<String>()
        val gpu = FakeSession(VideoNoteBackendKind.GpuSinglePass, events).also { events.add("gpu-prepared") }
        val backendDispatcher = dispatcher(
            legacy = { events.add("legacy-prepared"); FakeSession(VideoNoteBackendKind.LegacyCameraX) },
            gpuFactory = { VideoNoteBackendFactory { gpu } },
            availability = { GpuVideoNoteAvailability(true) }
        )
        val selection = backendDispatcher.prepareGpuOnly(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))
        var legacyPrepared = false

        backendDispatcher.releaseGpuBeforeLegacyFallback(selection) {
            events.add("legacy-prepared")
            legacyPrepared = true
        }

        assertTrue(legacyPrepared)
        assertEquals(listOf("gpu-prepared", "gpu-cancelled", "legacy-prepared"), events)
    }

    @Test
    fun selectedGpuCannotFallBackAfterStart() {
        val gpu = FakeSession(VideoNoteBackendKind.GpuSinglePass)
        val selection = dispatcher(
            legacy = { error("legacy must not be prepared after start") },
            gpuFactory = { VideoNoteBackendFactory { gpu } },
            availability = { GpuVideoNoteAvailability(true) }
        ).prepareGpuOnly(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))

        selection.start()
        val failure = runCatching { selection.releaseForLegacyFallback() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(1, gpu.startCount)
        assertEquals(0, gpu.cancelCount)
    }

    @Test
    fun gpuFactoryReturningLegacyIsRejectedBeforeSelection() {
        val selection = dispatcher(
            legacy = { FakeSession(VideoNoteBackendKind.LegacyCameraX) },
            gpuFactory = { VideoNoteBackendFactory { FakeSession(VideoNoteBackendKind.LegacyCameraX) } },
            availability = { GpuVideoNoteAvailability(true) }
        ).prepare(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))

        assertEquals(VideoNoteBackendKind.LegacyCameraX, selection.session.kind)
        assertTrue(selection.fallbackReason.orEmpty().contains("non-GPU session"))
    }

    @Test
    fun unmaskedOrTooLongResultCannotBecomeSendable() {
        val unmasked = runCatching {
            VideoNoteCaptureResult(File("note.mp4"), 1000, 480, 480, "video/avc", "audio/mp4a-latm", 30, maskVerified = false, firstVideoSampleIsSync = true)
        }.exceptionOrNull()
        assertTrue(unmasked is IllegalArgumentException)

        val tooLong = runCatching {
            VideoNoteCaptureResult(File("note.mp4"), VIDEO_NOTE_MAX_MS + 1, 480, 480, "video/avc", "audio/mp4a-latm", 30, maskVerified = true, firstVideoSampleIsSync = true)
        }.exceptionOrNull()
        assertTrue(tooLong is IllegalArgumentException)
    }

    @Test
    fun sendGateRequiresTheExactNonEmptyValidatedOutputFile() {
        val directory = java.nio.file.Files.createTempDirectory("video-note-output").toFile()
        val expected = File(directory, "take.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val other = File(directory, "other.mp4").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val valid = VideoNoteCaptureResult(
            expected, 1_000L, 480, 480, "video/avc", "audio/mp4a-latm", 30,
            maskVerified = true, firstVideoSampleIsSync = true
        )

        assertTrue(valid.isValidFor(expected))
        assertFalse(valid.isValidFor(other))
        assertFalse(valid.copy(file = File(directory, "missing.mp4")).isValidFor(expected))
        assertFalse(valid.copy(durationMs = 999L).isValidFor(expected))
        directory.deleteRecursively()
    }

    private fun dispatcher(
        legacy: () -> VideoNoteBackendSession,
        gpuFactory: () -> VideoNoteBackendFactory,
        availability: (VideoNoteCaptureRequest) -> GpuVideoNoteAvailability
    ) = VideoNoteBackendDispatcher(VideoNoteBackendFactory { legacy() }, gpuFactory, availability)

    private class FakeSession(override val kind: VideoNoteBackendKind, private val events: MutableList<String>? = null) : VideoNoteBackendSession {
        var startCount = 0
        var cancelCount = 0
        override fun start() { startCount++ }
        override fun stop() = VideoNoteCaptureResult(
            File("masked.mp4"), 1000, 480, 480, "video/avc", "audio/mp4a-latm", 30,
            maskVerified = true, firstVideoSampleIsSync = true
        )
        override fun cancel() { cancelCount++; events?.add("gpu-cancelled") }
        override fun close() = Unit
    }
}
