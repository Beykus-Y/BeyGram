package com.beykus.beygram.data.yandex

import java.util.concurrent.CancellationException

/** Cancellation state for one lyrics lookup, never shared between tracks. */
internal class YandexLyricsCancellation {
    private val lock = Any()
    private var cancelled = false
    private var current: (() -> Unit)? = null

    fun throwIfCancelled() {
        synchronized(lock) { if (cancelled) throw CancellationException("Lyrics lookup cancelled") }
    }

    /** Installs the current operation's cancellation callback, including the already-cancelled race. */
    fun register(action: () -> Unit): AutoCloseable {
        val invokeNow = synchronized(lock) {
            if (cancelled) true else { current = action; false }
        }
        if (invokeNow) action()
        return AutoCloseable { synchronized(lock) { if (current === action) current = null } }
    }

    fun cancel() {
        val action = synchronized(lock) {
            if (cancelled) return
            cancelled = true
            current.also { current = null }
        }
        action?.invoke()
    }
}
