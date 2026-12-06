package com.beykus.beygram.data.tdlib

import android.os.Build
import android.os.Trace
import com.beykus.beygram.BuildConfig
import java.util.LinkedHashMap

/** Correlates a TDLib message update with its history publication and first bubble composition for a Perfetto capture. */
internal class ChatDeliveryTraceRecorder(
    private val sink: Sink,
    private val maxPending: Int = 128
) {
    init { require(maxPending > 0) }

    internal interface Sink {
        fun begin(name: String, cookie: Int)
        fun end(name: String, cookie: Int)
        fun counter(name: String, value: Long)
        fun instant(name: String)
    }

    private data class Key(val accountId: String, val chatId: Long, val messageId: Long)
    private data class Pending(
        val updateName: String,
        val updateCookie: Int,
        val rowName: String,
        val rowCookie: Int,
        val published: Boolean = false,
        val composed: Boolean = false
    )

    private val lock = Any()
    private val pending = LinkedHashMap<Key, Pending>()
    @Volatile private var trackingCount = 0
    private var nextCookie = 1

    val hasPending: Boolean get() = trackingCount > 0

    fun updateReceived(accountId: String, chatId: Long, messageId: Long, direction: String) = synchronized(lock) {
        val key = Key(accountId, chatId, messageId)
        pending.remove(key)?.let(::close)
        while (pending.size >= maxPending) pending.entries.iterator().let { entries ->
            if (entries.hasNext()) {
                val eldest = entries.next()
                close(eldest.value)
                entries.remove()
            }
        }
        val updateName = "Chat P0 $direction TDLib-to-history"
        val rowName = "Chat P0 $direction TDLib-to-row-compose"
        val value = Pending(updateName, cookie(), rowName, cookie())
        sink.begin(value.updateName, value.updateCookie)
        sink.begin(value.rowName, value.rowCookie)
        pending[key] = value
        trackingCount = pending.size
    }

    fun statePublished(accountId: String, chatId: Long, messageId: Long, applied: Boolean) = synchronized(lock) {
        val key = Key(accountId, chatId, messageId)
        val value = pending[key] ?: return@synchronized
        sink.end(value.updateName, value.updateCookie)
        if (!applied) {
            sink.end(value.rowName, value.rowCookie)
            pending.remove(key)
            trackingCount = pending.size
        } else if (value.composed) {
            sink.end(value.rowName, value.rowCookie)
            pending.remove(key)
            trackingCount = pending.size
        } else {
            pending[key] = value.copy(published = true)
        }
    }

    fun rowComposed(accountId: String, chatId: Long, messageId: Long) = synchronized(lock) {
        val key = Key(accountId, chatId, messageId)
        val value = pending[key] ?: return@synchronized
        if (!value.published) {
            pending[key] = value.copy(composed = true)
            return@synchronized
        }
        sink.end(value.rowName, value.rowCookie)
        pending.remove(key)
        trackingCount = pending.size
    }

    fun scrollPosition(index: Int, offsetPx: Int) {
        sink.counter("Chat P0 first visible item index", index.toLong())
        sink.counter("Chat P0 first visible item offset px", offsetPx.toLong())
    }

    fun anchorDecision(decision: String, index: Int, offsetPx: Int) {
        sink.instant("Chat P0 anchor $decision")
        sink.counter("Chat P0 anchor target index", index.toLong())
        sink.counter("Chat P0 anchor target offset px", offsetPx.toLong())
    }

    private fun cookie(): Int = nextCookie++.also { if (nextCookie <= 0) nextCookie = 1 }

    private fun close(value: Pending) {
        sink.end(value.updateName, value.updateCookie)
        sink.end(value.rowName, value.rowCookie)
    }
}

/** Debug-only and Perfetto-gated: emits no message text, IDs, chat/account labels, files or network data. */
internal object ChatDeliveryTrace {
    /** Keeps the per-row/per-scroll hooks completely out of release builds. */
    val debugBuild: Boolean get() = BuildConfig.DEBUG

    private val recorder = ChatDeliveryTraceRecorder(object : ChatDeliveryTraceRecorder.Sink {
        override fun begin(name: String, cookie: Int) = Trace.beginAsyncSection(name, cookie)
        override fun end(name: String, cookie: Int) = Trace.endAsyncSection(name, cookie)
        override fun counter(name: String, value: Long) = Trace.setCounter(name, value)
        override fun instant(name: String) = Trace.beginSection(name).also { Trace.endSection() }
    })

    private val enabled: Boolean get() = debugBuild && Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()

    fun updateReceived(accountId: String, chatId: Long, messageId: Long, direction: String) {
        if (enabled) recorder.updateReceived(accountId, chatId, messageId, direction)
    }

    fun statePublished(accountId: String, chatId: Long, messageId: Long, applied: Boolean) {
        if (enabled || recorder.hasPending) recorder.statePublished(accountId, chatId, messageId, applied)
    }

    fun rowComposed(accountId: String, chatId: Long, messageId: Long) {
        if (enabled || recorder.hasPending) recorder.rowComposed(accountId, chatId, messageId)
    }

    fun scrollPosition(index: Int, offsetPx: Int) {
        if (enabled) recorder.scrollPosition(index, offsetPx)
    }

    fun anchorDecision(decision: String, index: Int, offsetPx: Int) {
        if (enabled) recorder.anchorDecision(decision, index, offsetPx)
    }
}
