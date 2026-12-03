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
        assertEquals("GPU preparation failed: IllegalStateException", selection.fallbackReason)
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
    fun gpuFactoryReturningLegacyIsRejectedBeforeSelection() {
        val selection = dispatcher(
            legacy = { FakeSession(VideoNoteBackendKind.LegacyCameraX) },
            gpuFactory = { VideoNoteBackendFactory { FakeSession(VideoNoteBackendKind.LegacyCameraX) } },
            availability = { GpuVideoNoteAvailability(true) }
        ).prepare(request.copy(settings = VideoMessageSettings(gpuVideoNotesEnabled = true)))

        assertEquals(VideoNoteBackendKind.LegacyCameraX, selection.session.kind)
        assertTrue(selection.fallbackReason.orEmpty().contains("IllegalStateException"))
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

    private fun dispatcher(
        legacy: () -> VideoNoteBackendSession,
        gpuFactory: () -> VideoNoteBackendFactory,
        availability: (VideoNoteCaptureRequest) -> GpuVideoNoteAvailability
    ) = VideoNoteBackendDispatcher(VideoNoteBackendFactory { legacy() }, gpuFactory, availability)

    private class FakeSession(override val kind: VideoNoteBackendKind) : VideoNoteBackendSession {
        override fun start() = Unit
        override fun stop() = VideoNoteCaptureResult(
            File("masked.mp4"), 1000, 480, 480, "video/avc", "audio/mp4a-latm", 30,
            maskVerified = true, firstVideoSampleIsSync = true
        )
        override fun cancel() = Unit
        override fun close() = Unit
    }
}
