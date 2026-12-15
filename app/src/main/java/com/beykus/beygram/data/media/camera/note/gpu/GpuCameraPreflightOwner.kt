package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns the short CameraX readiness attempt. A GPU selection is possible only after bind and an
 * actual, usable frame; every unsuccessful attempt closes only the source it created.
 *
 * The clock is injected so timeout, cancellation, and stale callbacks can be tested without an
 * Android camera or wall-clock sleeps.
 */
internal class GpuCameraPreflightOwner(
    private val clock: GpuPreflightClock,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS
) {
    private val lock = Object()
    private var nextAttemptId = 1L
    private var activeAttemptId: Long? = null
    private var outcome: AttemptOutcome? = null

    init {
        require(timeoutMs > 0)
        require(pollIntervalMs > 0)
    }

    /**
     * Runs preflight synchronously on the caller's worker. The returned ready lease belongs to
     * the caller; failures/cancellation close the source before returning a legacy fallback.
     */
    fun prepare(sourceFactory: () -> GpuCameraPreflightSource): GpuCameraPreflightResult {
        val attemptId: Long
        val deadlineMs = clock.elapsedRealtimeMs() + timeoutMs
        synchronized(lock) {
            check(activeAttemptId == null) { "A camera preflight is already active" }
            attemptId = nextAttemptId++
            activeAttemptId = attemptId
            outcome = null
            bound = false
            firstFrame = false
        }

        var source: GpuCameraPreflightSource? = null
        var transferred = false
        var restoreInterrupt = false
        try {
            val boundSource = sourceFactory()
            source = boundSource
            if (Thread.currentThread().isInterrupted) throw InterruptedException("GPU camera preflight was cancelled")
            checkNotTerminal(attemptId)
            checkBeforeDeadline(deadlineMs)
            boundSource.bind(deadlineMs,
                onUsableFrame = { markFirstUsableFrame(attemptId, deadlineMs) },
                onSurfaceLost = { surfaceLost(attemptId) })
            markBound(attemptId, deadlineMs)

            while (true) {
                val terminal = currentOutcome(attemptId)
                if (terminal != null) {
                    return when (terminal) {
                        AttemptOutcome.Ready -> {
                            transferred = true
                            GpuCameraPreflightResult.Ready(attemptId, boundSource)
                        }
                        is AttemptOutcome.Failed -> GpuCameraPreflightResult.LegacyFallback(terminal.reason)
                        is AttemptOutcome.Cancelled -> GpuCameraPreflightResult.Cancelled(terminal.reason)
                    }
                }

                checkBeforeDeadline(deadlineMs)
                if (boundSource.hasUsableFrame(deadlineMs)) markFirstUsableFrame(attemptId, deadlineMs)
                val afterPoll = currentOutcome(attemptId)
                if (afterPoll != null) continue
                checkBeforeDeadline(deadlineMs)
                clock.pause(minOf(pollIntervalMs, deadlineMs - clock.elapsedRealtimeMs()))
            }
        } catch (cancelled: InterruptedException) {
            restoreInterrupt = true
            finishCancellation(attemptId, "GPU camera preflight was cancelled")
            return GpuCameraPreflightResult.Cancelled("GPU camera preflight was cancelled")
        } catch (failure: Exception) {
            finishFailure(attemptId, failure.message ?: failure.javaClass.simpleName)
            return GpuCameraPreflightResult.LegacyFallback(failure.message ?: failure.javaClass.simpleName)
        } finally {
            try {
                if (!transferred) source?.close()
            } finally {
                synchronized(lock) {
                    if (activeAttemptId == attemptId) {
                        activeAttemptId = null
                        outcome = null
                    }
                }
                if (restoreInterrupt) Thread.currentThread().interrupt()
            }
        }
    }

    /** Cancels only the active preflight. Its worker observes this within one poll interval. */
    fun cancelActive(reason: String = "GPU camera preflight was cancelled") {
        synchronized(lock) {
            activeAttemptId?.let { cancelLocked(it, reason) }
        }
    }

    private fun checkBeforeDeadline(deadlineMs: Long) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException("GPU camera preflight was cancelled")
        if (clock.elapsedRealtimeMs() >= deadlineMs) {
            val timeoutReason = synchronized(lock) {
                if (bound) "Timed out waiting for the first usable GPU camera frame"
                else "Timed out binding the GPU camera"
            }
            throw GpuPreflightTimeoutException(timeoutReason)
        }
    }

    private fun checkNotTerminal(attemptId: Long) {
        synchronized(lock) {
            if (activeAttemptId != attemptId) throw IllegalStateException("Stale GPU camera preflight")
            (outcome as? AttemptOutcome.Failed)?.let { throw IllegalStateException(it.reason) }
        }
    }

    private fun markBound(attemptId: Long, deadlineMs: Long) {
        synchronized(lock) {
            if (activeAttemptId != attemptId || outcome is AttemptOutcome.Failed || outcome is AttemptOutcome.Cancelled) return
            if (clock.elapsedRealtimeMs() >= deadlineMs) {
                failLocked(attemptId, "Timed out binding the GPU camera")
            } else {
                bound = true
                markReadyIfComplete(attemptId)
            }
        }
    }

    private var bound = false
    private var firstFrame = false

    private fun markFirstUsableFrame(attemptId: Long, deadlineMs: Long) {
        synchronized(lock) {
            if (activeAttemptId != attemptId || outcome is AttemptOutcome.Failed || outcome is AttemptOutcome.Cancelled) return
            if (clock.elapsedRealtimeMs() >= deadlineMs) {
                failLocked(attemptId, "Timed out waiting for the first usable GPU camera frame")
            } else {
                firstFrame = true
                markReadyIfComplete(attemptId)
            }
        }
    }

    private fun markReadyIfComplete(attemptId: Long) {
        if (activeAttemptId == attemptId && bound && firstFrame && outcome == null) {
            outcome = AttemptOutcome.Ready
        }
    }

    private fun currentOutcome(attemptId: Long): AttemptOutcome? = synchronized(lock) {
        if (activeAttemptId == attemptId) outcome else AttemptOutcome.Failed("Stale GPU camera preflight")
    }

    private fun finishFailure(attemptId: Long, reason: String) {
        synchronized(lock) { failLocked(attemptId, reason) }
    }

    private fun finishCancellation(attemptId: Long, reason: String) {
        synchronized(lock) { cancelLocked(attemptId, reason) }
    }

    private fun surfaceLost(attemptId: Long) {
        synchronized(lock) { failLocked(attemptId, "GPU camera Surface was lost before preflight completed") }
    }

    private fun failLocked(attemptId: Long, reason: String) {
        if (activeAttemptId == attemptId && outcome != null && outcome !is AttemptOutcome.Ready) return
        if (activeAttemptId == attemptId) outcome = AttemptOutcome.Failed(reason)
    }

    private fun cancelLocked(attemptId: Long, reason: String) {
        if (activeAttemptId == attemptId && outcome != null && outcome !is AttemptOutcome.Ready) return
        if (activeAttemptId == attemptId) outcome = AttemptOutcome.Cancelled(reason)
    }

    private sealed interface AttemptOutcome {
        data object Ready : AttemptOutcome
        data class Failed(val reason: String) : AttemptOutcome
        data class Cancelled(val reason: String) : AttemptOutcome
    }

    private class GpuPreflightTimeoutException(reason: String) : IllegalStateException(reason)

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 5_000L
        const val POLL_INTERVAL_MS = 4L
    }
}

internal sealed interface GpuCameraPreflightResult {
    class Ready(val attemptId: Long, private val source: GpuCameraPreflightSource) : GpuCameraPreflightResult, AutoCloseable {
        private val ownership = AtomicInteger(OWNED)

        /** Transfer once to the capture session; the preflight owner no longer closes it. */
        fun transferSource(): GpuCameraPreflightSource {
            check(ownership.compareAndSet(OWNED, TRANSFERRED)) {
                "GPU camera preflight lease was already closed or transferred"
            }
            return source
        }

        /** Borrow the prepared source for a serialized preview command before capture is queued. */
        fun sourceForPreview(): GpuCameraPreflightSource {
            check(ownership.get() == OWNED) { "GPU camera preflight lease is no longer owned by preparation" }
            return source
        }

        override fun close() {
            if (ownership.compareAndSet(OWNED, CLOSED)) source.close()
        }

        private companion object {
            const val OWNED = 0
            const val TRANSFERRED = 1
            const val CLOSED = 2
        }
    }

    data class LegacyFallback(val reason: String) : GpuCameraPreflightResult
    data class Cancelled(val reason: String) : GpuCameraPreflightResult
}

internal interface GpuCameraPreflightSource : AutoCloseable {
    /** Return only after CameraX successfully binds. Respect [deadlineElapsedRealtimeMs]. */
    fun bind(deadlineElapsedRealtimeMs: Long, onUsableFrame: () -> Unit, onSurfaceLost: () -> Unit)

    /** True only after a real timestamped frame with valid transform was rendered successfully. */
    fun hasUsableFrame(deadlineElapsedRealtimeMs: Long): Boolean

    override fun close()
}

internal interface GpuPreflightClock {
    fun elapsedRealtimeMs(): Long
    @Throws(InterruptedException::class)
    fun pause(durationMs: Long)
}
