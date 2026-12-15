package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.CountDownLatch

/**
 * Monotonic success signal for a single GPU session's owned resources.
 *
 * A failed close attempt is terminal and remains unconfirmed. We deliberately do not reopen
 * admission on a timeout or retry a close whose ownership state is unknown.
 */
internal class GpuResourceReleaseSignal {
    private enum class State { Pending, Closing, Released, NoResources, Failed }

    private val lock = Any()
    private var state = State.Pending

    val latch = CountDownLatch(1)

    /** Run one owned cleanup and publish release only if it returns successfully. */
    fun closeAndConfirm(close: () -> Unit) {
        synchronized(lock) {
            when (state) {
                State.Released, State.NoResources -> return
                State.Failed -> return
                State.Closing -> throw IllegalStateException("GPU resource cleanup is already running")
                State.Pending -> state = State.Closing
            }
        }

        try {
            close()
        } catch (problem: Throwable) {
            synchronized(lock) {
                state = State.Failed
            }
            throw problem
        }

        synchronized(lock) {
            state = State.Released
            latch.countDown()
        }
    }

    /** Confirm a path that never acquired camera/preflight resources. */
    fun confirmNoResources() {
        synchronized(lock) {
            when (state) {
                State.Pending -> {
                    state = State.NoResources
                    latch.countDown()
                }
                State.Released, State.NoResources, State.Closing, State.Failed -> Unit
            }
        }
    }
}
