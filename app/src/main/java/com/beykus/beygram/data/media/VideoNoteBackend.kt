package com.beykus.beygram.data.media

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.CancellationException

/** The implementation selected once, before a note starts recording. */
enum class VideoNoteBackendKind { LegacyCameraX, GpuSinglePass }

/** Immutable inputs captured for one note. Destination and settings must not follow later UI changes. */
data class VideoNoteCaptureRequest(
    val output: File,
    val settings: VideoMessageSettings,
    val destination: VideoNoteDestinationSnapshot,
    val sessionId: String
)

data class VideoNoteDestinationSnapshot(
    val chatId: Long,
    val topicId: Long,
    val accountId: String,
    val replyToMessageId: Long?
)

/** Explicit, pre-recording diagnosis used by the Experiments UI and the fallback message. */
data class GpuVideoNoteAvailability(val supported: Boolean, val reason: String? = null) {
    init { require(supported || !reason.isNullOrBlank()) }
}

/**
 * Prepared ownership boundary for a single take. Implementations own and release every camera,
 * audio, GL, codec, muxer and file handle acquired by prepare. stop() returns only a validated,
 * independently playable masked output; cancel() must never return a sendable result.
 */
interface VideoNoteBackendSession : AutoCloseable {
    val kind: VideoNoteBackendKind
    fun start()
    fun stop(): VideoNoteCaptureResult
    fun cancel()
    override fun close()
}

data class VideoNoteCaptureResult internal constructor(
    val file: File,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoMime: String,
    val audioMime: String,
    val decodedFrameCount: Int,
    val maskVerified: Boolean,
    val firstVideoSampleIsSync: Boolean
) {
    init {
        require(durationMs in 1L..VIDEO_NOTE_MAX_MS) { "Video note duration is outside the sendable range" }
        require(width == height && width > 0) { "Video note output must be square" }
        require(videoMime == "video/avc") { "Video note output must use AVC" }
        require(audioMime == "audio/mp4a-latm") { "Video note output must contain AAC audio" }
        require(decodedFrameCount > 0) { "Video note output must contain decodable frames" }
        require(maskVerified) { "An unmasked video note must never be delivered" }
        require(firstVideoSampleIsSync) { "Video note output must start at a sync sample" }
    }
}

/** Final filesystem gate used before a capture result can be handed to the existing send queue. */
internal fun VideoNoteCaptureResult.isValidFor(expectedFile: File, minimumDurationMs: Long = 1_000L): Boolean =
    runCatching {
        file.canonicalFile == expectedFile.canonicalFile && file.isFile && file.length() > 0L &&
            durationMs >= minimumDurationMs && durationMs <= VIDEO_NOTE_MAX_MS &&
            width == height && width > 0 && videoMime == "video/avc" && audioMime == "audio/mp4a-latm" &&
            decodedFrameCount > 0 && maskVerified && firstVideoSampleIsSync
    }.getOrDefault(false)

fun interface VideoNoteBackendFactory {
    /** Preparation may fail before recording; callers can then prepare the legacy backend. */
    fun prepare(request: VideoNoteCaptureRequest): VideoNoteBackendSession
}

class VideoNoteBackendSelection(
    val session: VideoNoteBackendSession,
    val requestedGpu: Boolean,
    val fallbackReason: String? = null
) {
    private val phase = AtomicInteger(PREPARED)

    init {
        require(session.kind == VideoNoteBackendKind.GpuSinglePass || !requestedGpu || !fallbackReason.isNullOrBlank())
    }

    internal val hasStarted: Boolean get() = phase.get() == STARTED

    /** Once called, this take is committed to its selected backend even if start later fails. */
    fun start() {
        check(phase.compareAndSet(PREPARED, STARTED)) { "Video note backend selection is already terminal" }
        session.start()
    }

    internal fun releaseForLegacyFallback() {
        check(requestedGpu && session.kind == VideoNoteBackendKind.GpuSinglePass) {
            "Only a selected GPU backend can fall back to legacy"
        }
        check(phase.compareAndSet(PREPARED, FALLING_BACK)) {
            "Backend fallback is allowed only before recording starts"
        }
        // GPU cancel is a synchronous ownership boundary. The caller must not bind legacy until
        // all CameraX/GL resources from the prepared GPU lease have been released.
        session.cancel()
    }

    internal fun cancelBeforeStart() {
        if (phase.compareAndSet(PREPARED, CANCELLED)) session.cancel()
        else if (phase.get() == STARTED) session.cancel()
    }

    private companion object {
        const val PREPARED = 0
        const val STARTED = 1
        const val FALLING_BACK = 2
        const val CANCELLED = 3
    }
}

/**
 * Lazy dispatcher. With opt-in OFF it never evaluates GPU availability or constructs the GPU
 * factory, preserving legacy camera/encoder/permission behavior. Selection and fallback finish
 * before start(), so an active recording can never change encoders under the user.
 */
class VideoNoteBackendDispatcher(
    private val legacyFactory: VideoNoteBackendFactory,
    private val gpuFactory: () -> VideoNoteBackendFactory,
    private val gpuAvailability: (VideoNoteCaptureRequest) -> GpuVideoNoteAvailability
) {
    fun prepare(request: VideoNoteCaptureRequest): VideoNoteBackendSelection {
        val gpuOptIn = request.settings.gpuVideoNotesEnabled
        if (!gpuOptIn) {
            return VideoNoteBackendSelection(prepareLegacy(request), requestedGpu = false)
        }

        return try {
            prepareGpuOnly(request)
        } catch (failure: Exception) {
            if (failure.isCallerCancellation()) throw failure
            fallback(request, failure.message ?: "GPU backend is unsupported")
        }
    }

    /** Prepare the opted-in GPU path without silently opening legacy on GPU errors. */
    fun prepareGpuOnly(request: VideoNoteCaptureRequest): VideoNoteBackendSelection {
        check(request.settings.gpuVideoNotesEnabled) { "GPU video note opt-in is off" }

        val availability = try {
            gpuAvailability(request)
        } catch (failure: Exception) {
            if (failure.isCallerCancellation()) throw failure
            throw IllegalStateException("GPU capability check failed: ${failure.message ?: failure.javaClass.simpleName}", failure)
        }
        if (!availability.supported) {
            throw IllegalStateException(availability.reason ?: "GPU backend is unsupported")
        }

        return try {
            gpuFactory().prepare(request).also {
                check(it.kind == VideoNoteBackendKind.GpuSinglePass) { "GPU factory returned a non-GPU session" }
            }
                .let { VideoNoteBackendSelection(it, requestedGpu = true) }
        } catch (failure: Exception) {
            if (failure.isCallerCancellation()) throw failure
            throw IllegalStateException("GPU preparation failed: ${failure.message ?: failure.javaClass.simpleName}", failure)
        }
    }

    /** Explicit fallback for a prepared GPU take when a UI prerequisite fails before start(). */
    fun releaseGpuBeforeLegacyFallback(selection: VideoNoteBackendSelection, prepareLegacy: () -> Unit) {
        selection.releaseForLegacyFallback()
        prepareLegacy()
    }

    private fun fallback(request: VideoNoteCaptureRequest, reason: String): VideoNoteBackendSelection =
        VideoNoteBackendSelection(prepareLegacy(request), requestedGpu = true, fallbackReason = reason)

    private fun prepareLegacy(request: VideoNoteCaptureRequest): VideoNoteBackendSession =
        legacyFactory.prepare(request).also {
            check(it.kind == VideoNoteBackendKind.LegacyCameraX) { "Legacy factory returned a non-legacy session" }
        }

    private fun Throwable.isCallerCancellation(): Boolean =
        this is CancellationException || this is InterruptedException || Thread.currentThread().isInterrupted
}
