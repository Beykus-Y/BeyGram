package com.beykus.beygram.data.tdlib

import android.os.SystemClock
import android.util.Log
import org.drinkless.tdlib.TdApi

/** In-memory correlation only: none of these identifiers is written to diagnostics. */
internal data class IncomingTextTimingKey(val account: String, val chat: Long, val message: Long)

internal class IncomingTextTimingBuffer(
    private val capacity: Int = 128,
    private val ttlNs: Long = 15_000_000_000L,
) {
    private data class Sample(val callback: Long, var handled: Long? = null, var published: Long? = null)

    internal data class Durations(val callbackToHandler: Long, val handlerToPublish: Long, val publishToLayout: Long)

    private val samples = LinkedHashMap<IncomingTextTimingKey, Sample>()
    @Volatile private var expiresAt = 0L

    fun hasSamples(): Boolean = expiresAt != 0L

    fun mayHaveSamples(now: Long): Boolean = now < expiresAt

    @Synchronized fun begin(key: IncomingTextTimingKey, now: Long) {
        while (samples.isNotEmpty() && (samples.size >= capacity ||
                now - samples.values.first().callback >= ttlNs)) {
            samples.remove(samples.keys.first())
        }
        samples.remove(key)
        samples[key] = Sample(now)
        expiresAt = now + ttlNs
    }

    @Synchronized fun handler(key: IncomingTextTimingKey, now: Long) {
        samples[key]?.handled = now
    }

    @Synchronized fun publish(key: IncomingTextTimingKey, now: Long) {
        samples[key]?.published = now
    }

    @Synchronized fun layout(key: IncomingTextTimingKey, now: Long): Durations? {
        val sample = samples[key] ?: return null
        // Ignore an earlier placement of an existing row; only a published sample can complete.
        val published = sample.published ?: return null
        if (now < published) return null
        samples.remove(key)
        if (samples.isEmpty()) expiresAt = 0L
        val handled = sample.handled ?: return null
        if (handled < sample.callback || published < handled || now - sample.callback >= ttlNs) return null
        return Durations(handled - sample.callback, published - handled, now - published)
    }
}

/** Opt-in adb/logcat diagnostic for incoming text on the primary TDLib session. Off at the default INFO level. */
internal object IncomingTextTiming {
    private const val TAG = "BGInboxTiming"
    private const val NS_PER_MS = 1_000_000L
    private val buffer = IncomingTextTimingBuffer()

    fun callback(account: String, update: TdApi.Object): IncomingTextTimingKey? {
        val text = (update as? TdApi.UpdateNewMessage)?.message ?: return null
        if (text.isOutgoing || text.schedulingState != null || text.content !is TdApi.MessageText) return null
        if (!Log.isLoggable(TAG, Log.DEBUG)) return null
        return IncomingTextTimingKey(account, text.chatId, text.id).also { buffer.begin(it, SystemClock.elapsedRealtimeNanos()) }
    }

    fun handler(key: IncomingTextTimingKey) = buffer.handler(key, SystemClock.elapsedRealtimeNanos())

    fun publish(key: IncomingTextTimingKey) = buffer.publish(key, SystemClock.elapsedRealtimeNanos())

    fun hasPendingLayout(): Boolean = buffer.hasSamples() &&
        buffer.mayHaveSamples(SystemClock.elapsedRealtimeNanos()) && Log.isLoggable(TAG, Log.DEBUG)

    fun layout(account: String, chat: Long, message: Long) {
        val duration = buffer.layout(IncomingTextTimingKey(account, chat, message), SystemClock.elapsedRealtimeNanos()) ?: return
        Log.d(
            TAG,
            "callback_to_handler_ms=${duration.callbackToHandler / NS_PER_MS} " +
                "handler_to_publish_ms=${duration.handlerToPublish / NS_PER_MS} " +
                "publish_to_layout_ms=${duration.publishToLayout / NS_PER_MS}"
        )
    }
}
