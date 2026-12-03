package com.beykus.beygram.data.media

import java.io.File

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

data class VideoNoteCaptureResult(val file: File, val durationMs: Long, val masked: Boolean) {
    init {
        require(durationMs > 0)
        require(masked) { "An unmasked video note must never be delivered" }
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
    private val gpuAvailability: () -> GpuVideoNoteAvailability
) {
    fun prepare(request: VideoNoteCaptureRequest): VideoNoteBackendSelection {
        val gpuOptIn = request.settings.gpuVideoNotesEnabled
        if (!gpuOptIn) {
            return VideoNoteBackendSelection(legacyFactory.prepare(request), requestedGpu = false)
        }

        val availability = runCatching(gpuAvailability).getOrElse {
            GpuVideoNoteAvailability(false, "Capability check failed: ${it.javaClass.simpleName}")
        }
        if (!availability.supported) {
            return fallback(request, availability.reason ?: "GPU backend is unsupported")
        }

        val attempted = runCatching { gpuFactory().prepare(request) }
        return attempted.fold(
            onSuccess = { VideoNoteBackendSelection(it, requestedGpu = true) },
            onFailure = { failure ->
                fallback(request, "GPU preparation failed: ${failure.javaClass.simpleName}")
            }
        )
    }

    private fun fallback(request: VideoNoteCaptureRequest, reason: String): VideoNoteBackendSelection =
        VideoNoteBackendSelection(legacyFactory.prepare(request), requestedGpu = true, fallbackReason = reason)
}
