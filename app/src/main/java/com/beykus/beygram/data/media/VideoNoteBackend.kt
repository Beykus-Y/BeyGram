package com.beykus.beygram.data.media

import java.io.File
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

fun interface VideoNoteBackendFactory {
    /** Preparation may fail before recording; callers can then prepare the legacy backend. */
    fun prepare(request: VideoNoteCaptureRequest): VideoNoteBackendSession
}

data class VideoNoteBackendSelection(
    val session: VideoNoteBackendSession,
    val requestedGpu: Boolean,
    val fallbackReason: String? = null
) {
    init {
        require(session.kind == VideoNoteBackendKind.GpuSinglePass || !requestedGpu || !fallbackReason.isNullOrBlank())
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

        val availability = try {
            gpuAvailability(request)
        } catch (failure: Exception) {
            if (failure.isCallerCancellation()) throw failure
            GpuVideoNoteAvailability(false, "Capability check failed: ${failure.javaClass.simpleName}")
        }
        if (!availability.supported) {
            return fallback(request, availability.reason ?: "GPU backend is unsupported")
        }

        val attempted = runCatching {
            gpuFactory().prepare(request).also {
                check(it.kind == VideoNoteBackendKind.GpuSinglePass) { "GPU factory returned a non-GPU session" }
            }
        }
        return attempted.fold(
            onSuccess = { VideoNoteBackendSelection(it, requestedGpu = true) },
            onFailure = { failure ->
                if (failure.isCallerCancellation()) throw failure
                fallback(request, "GPU preparation failed: ${failure.javaClass.simpleName}")
            }
        )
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
