package com.beykus.beygram.data.yandex

import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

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

internal val lyricsCancellation = ThreadLocal<YandexLyricsCancellation?>()

/** Keep the cancellation state when the session switches to Dispatchers.IO. */
internal suspend fun <T> cancellableYandexLyrics(block: suspend () -> T): T =
    cancellableYandexLyrics(YandexLyricsCancellation(), block)

/**
 * As above, but uses a token owned by the caller. A shared lyrics request uses this overload so a transport
 * registers against the request's token: cancelling one subscriber does not cancel the request, while cancelling
 * the last subscriber cancels the token and the job, exactly as one ordinary lookup would.
 */
@OptIn(InternalCoroutinesApi::class)
internal suspend fun <T> cancellableYandexLyrics(
    token: YandexLyricsCancellation,
    block: suspend () -> T,
): T {
    val hook = coroutineContext.job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
        if (cause != null) token.cancel()
    }
    try {
        return withContext(lyricsCancellation.asContextElement(token)) { block() }
    } finally {
        hook.dispose()
    }
}

/** Other operations keep the normal lock; lyrics checks cancellation while waiting for it. */
internal inline fun <T> ReentrantLock.withLyricsCancellation(block: () -> T): T {
    val token = lyricsCancellation.get()
    if (token == null) lock() else {
        while (true) {
            token.throwIfCancelled()
            if (tryLock(50, TimeUnit.MILLISECONDS)) break
        }
    }
    try {
        token?.throwIfCancelled()
        return block()
    } finally {
        unlock()
    }
}
