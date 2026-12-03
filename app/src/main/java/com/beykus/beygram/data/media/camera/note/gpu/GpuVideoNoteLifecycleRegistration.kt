package com.beykus.beygram.data.media.camera.note.gpu

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean

/** Main-thread lifecycle registration shared with a worker-prepared GPU session. */
internal class GpuVideoNoteLifecycleRegistration(
    private val owner: LifecycleOwner,
    private val onLifecycleEnd: () -> Unit = {}
) {
    private val closed = AtomicBoolean(false)
    private val lifecycleEnded = AtomicBoolean(false)
    private val removed = AtomicBoolean(false)
    @Volatile private var session: AutoCloseable? = null
    private val main = Handler(Looper.getMainLooper())
    private val observer = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) = closeFromLifecycle()
        override fun onDestroy(owner: LifecycleOwner) = closeFromLifecycle()
    }

    init {
        checkMainThread()
        check(canStartGpuVideoNote(owner.lifecycle.currentState)) {
            "GPU video note requires a started screen"
        }
        owner.lifecycle.addObserver(observer)
    }

    val isClosed: Boolean get() = closed.get()
    val hasLifecycleEnded: Boolean get() = lifecycleEnded.get()

    fun attach(value: AutoCloseable) {
        val rejected = synchronized(this) {
            if (closed.get()) return@synchronized true
            check(session == null) { "GPU session already attached" }
            session = value
            false
        }
        if (rejected) {
            value.close()
            throw IllegalStateException("GPU video note lifecycle ended during preparation")
        }
    }

    /** Close from any thread; Lifecycle APIs are always called on main and never awaited. */
    fun release(value: AutoCloseable) {
        synchronized(this) {
            if (session === value) session = null
            closed.set(true)
        }
        removeObserverOnMain()
    }

    fun cancel() {
        val attached = synchronized(this) {
            if (!closed.compareAndSet(false, true)) return
            session.also { session = null }
        }
        removeObserverOnMain()
        attached?.close()
    }

    private fun closeFromLifecycle() {
        lifecycleEnded.set(true)
        val attached = synchronized(this) {
            if (!closed.compareAndSet(false, true)) return
            session.also { session = null }
        }
        // Session.close is explicitly non-blocking; it schedules CameraX/GL cleanup on its worker.
        attached?.close()
        onLifecycleEnd()
        removeObserverOnMain()
    }

    private fun removeObserverOnMain() {
        if (!removed.compareAndSet(false, true)) return
        if (Looper.myLooper() == Looper.getMainLooper()) owner.lifecycle.removeObserver(observer)
        else main.post { owner.lifecycle.removeObserver(observer) }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "GPU lifecycle registration must be created on the main thread"
        }
    }
}

internal fun canStartGpuVideoNote(state: Lifecycle.State): Boolean =
    state.isAtLeast(Lifecycle.State.STARTED)

internal fun isCurrentGpuVideoNoteLifecycleCallback(
    callbackAttempt: Int,
    activeAttempt: Int,
    callbackTake: Any,
    activeTake: Any?
): Boolean = callbackAttempt == activeAttempt && callbackTake === activeTake
