package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.CustomEmoji
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import kotlinx.coroutines.withTimeoutOrNull

/** Ответ TDLib на один custom emoji: найден, пустой ответ или запрос не прошёл. */
internal sealed interface CustomEmojiAnswer {
    class Found(val emoji: CustomEmoji) : CustomEmojiAnswer

    /** TDLib ответил без стикера: такого id нет или он удалён. Повторы ограничены бюджетом пауз. */
    object Missing : CustomEmojiAnswer

    /** TDLib did not answer. A later connection or subscription can retry. */
    object Unanswered : CustomEmojiAnswer
}

/**
 * Custom emoji stickers used as reactions and dock items, by their id. Concurrent requests within a short window are
 * coalesced into bounded TDLib `GetCustomEmojiStickers(ids)` batches instead of firing one call per cell.
 */
internal class TdCustomEmojis(
    client: () -> Client,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val lookup: (suspend (Long) -> CustomEmojiAnswer)? = null,
    private val batchLookup: suspend (LongArray) -> Map<Long, CustomEmojiAnswer> = { ids ->
        if (lookup != null) {
            ids.associateWith { id -> lookup.invoke(id) }
        } else {
            lookupCustomEmojisBatch(TdRequests(client), ids)
        }
    },
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private class Observation(emoji: CustomEmoji?) {
        val state = MutableStateFlow(emoji)
        var collectors = 0
        var inFlight = false
        var attempts = 0
        var unanswered = false
        var retry: Job? = null
    }

    private data class Cached(val emoji: CustomEmoji?, val expiresAt: Long = Long.MAX_VALUE)

    private val lock = Any()
    private val observations = HashMap<Long, Observation>()
    private val cache = LinkedHashMap<Long, Cached>(16, 0.75f, true)
    private val pending = LinkedHashMap<Long, Observation>()
    private var flushJob: Job? = null

    /** Lookup work belongs to active collectors. A remembered flow can be collected again after the LRU evicts its value. */
    @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
    fun observe(customEmojiId: Long): StateFlow<CustomEmoji?> = object : StateFlow<CustomEmoji?> {
        override val value: CustomEmoji?
            get() = synchronized(lock) { observations[customEmojiId]?.state?.value ?: cached(customEmojiId)?.emoji }

        override val replayCache: List<CustomEmoji?>
            get() = listOf(value)

        override suspend fun collect(collector: FlowCollector<CustomEmoji?>): Nothing {
            val observation = synchronized(lock) {
                val hit = cached(customEmojiId)
                val entry = observations.getOrPut(customEmojiId) { Observation(hit?.emoji) }
                entry.collectors++
                if (entry.collectors == 1 && hit == null && entry.state.value == null) enqueue(customEmojiId, entry)
                entry
            }
            try {
                observation.state.collect(collector)
            } finally {
                synchronized(lock) {
                    observation.collectors--
                    if (observation.collectors == 0 && observations[customEmojiId] === observation) {
                        pending.remove(customEmojiId)
                        observation.retry?.cancel()
                        observation.retry = null
                        if (!observation.inFlight) observations.remove(customEmojiId)
                    }
                }
            }
        }
    }

    fun connectionReady() = synchronized(lock) {
        observations.forEach { (id, observation) ->
            if (observation.collectors > 0 && observation.unanswered && !observation.inFlight) {
                observation.attempts = 0
                observation.retry?.cancel()
                observation.retry = null
                enqueue(id, observation)
            }
        }
    }

    fun clear() = synchronized(lock) {
        flushJob?.cancel()
        flushJob = null
        pending.clear()
        cache.clear()
        observations.values.forEach {
            it.retry?.cancel()
            it.state.value = null
        }
        observations.clear()
    }

    private fun cached(id: Long): Cached? {
        val entry = cache[id] ?: return null
        if (entry.expiresAt > nowMs()) return entry
        cache.remove(id)
        return null
    }

    private fun cache(id: Long, entry: Cached) {
        cache[id] = entry
        if (cache.size > MAX_CACHE_ENTRIES) cache.remove(cache.keys.first())
    }

    private fun enqueue(id: Long, observation: Observation) {
        if (observation.collectors == 0 || observation.inFlight) return
        pending[id] = observation
        if (flushJob == null) flushJob = scope.launch { flushPending() }
    }

    private suspend fun flushPending() {
        delay(BATCH_WINDOW_MS)
        while (true) {
            val chunk = synchronized(lock) {
                if (pending.isEmpty()) {
                    flushJob = null
                    return
                }
                pending.entries.take(MAX_BATCH_SIZE).map { (id, observation) ->
                    pending.remove(id)
                    observation.inFlight = true
                    id to observation
                }
            }
            val answers = try {
                batchLookup(chunk.map { it.first }.toLongArray())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyMap()
            }
            currentCoroutineContext().ensureActive()
            synchronized(lock) {
                for ((id, observation) in chunk) {
                    if (observations[id] !== observation) continue
                    observation.inFlight = false
                    applyAnswer(id, observation, answers[id] ?: CustomEmojiAnswer.Unanswered)
                    if (observation.collectors == 0) observations.remove(id)
                }
            }
        }
    }

    private fun applyAnswer(id: Long, observation: Observation, answer: CustomEmojiAnswer) {
        if (answer is CustomEmojiAnswer.Found) {
            cache(id, Cached(answer.emoji))
            observation.state.value = answer.emoji
            return
        }
        if (observation.collectors == 0) return
        observation.unanswered = answer == CustomEmojiAnswer.Unanswered
        val pause = RETRY_PAUSES_MILLIS.getOrNull(observation.attempts++)
        if (pause != null) {
            observation.retry = scope.launch {
                delay(pause)
                val job = currentCoroutineContext()[Job]
                synchronized(lock) {
                    if (observations[id] === observation && observation.retry === job) {
                        observation.retry = null
                        enqueue(id, observation)
                    }
                }
            }
        } else if (answer == CustomEmojiAnswer.Missing) {
            cache(id, Cached(null, nowMs() + MISSING_TTL_MS))
        }
    }

    private companion object {
        const val BATCH_WINDOW_MS = 24L
        const val MAX_BATCH_SIZE = 100
        const val MAX_CACHE_ENTRIES = 512
        const val MISSING_TTL_MS = 5 * 60_000L
        val RETRY_PAUSES_MILLIS = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L)
    }
}

/** TDLib's static thumbnail of a custom emoji, as a WebP or JPEG the image decoder reads; null when there is none. */
private fun posterFileId(sticker: TdApi.Sticker): Int? =
    sticker.thumbnail?.takeIf { it.format is TdApi.ThumbnailFormatWebp || it.format is TdApi.ThumbnailFormatJpeg }?.file?.id

private suspend fun lookupCustomEmojisBatch(requests: TdRequests, customEmojiIds: LongArray): Map<Long, CustomEmojiAnswer> {
    if (customEmojiIds.isEmpty()) return emptyMap()
    val stickers = withTimeoutOrNull(6_000L) {
        requests.awaitResponse(TdApi.GetCustomEmojiStickers(customEmojiIds))
    }?.stickers ?: return emptyMap()
    val byId = HashMap<Long, TdApi.Sticker>(stickers.size)
    stickers.filterNotNull().forEach { sticker ->
        val customId = (sticker.fullType as? TdApi.StickerFullTypeCustomEmoji)?.customEmojiId
        if (customId != null && customId != 0L) {
            byId[customId] = sticker
        }
    }
    if (byId.isEmpty() && customEmojiIds.size == 1 && stickers.size == 1) {
        val single = stickers.firstOrNull()
        if (single != null) byId[customEmojiIds[0]] = single
    }
    val result = HashMap<Long, CustomEmojiAnswer>(customEmojiIds.size)
    for (id in customEmojiIds) {
        val sticker = byId[id]
        result[id] = if (sticker != null) {
            CustomEmojiAnswer.Found(
                CustomEmoji(id, sticker.sticker.id, sticker.emoji, stickerMimeType(sticker.format), posterFileId(sticker))
            )
        } else {
            CustomEmojiAnswer.Missing
        }
    }
    return result
}
