package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.CustomEmoji
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TdCustomEmojisTest {
    private val emoji = CustomEmoji(7L, 1, "🙂", "image/webp")

    @Test
    fun observerGetsTheEmojiWhenTheConnectionReturnsAfterTheRetryBudget() = runTest {
        var online = false
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        try {
            val emojis = TdCustomEmojis(
                client = { error("the lookup is replaced in this test") },
                scope = scope,
                lookup = { if (online) CustomEmojiAnswer.Found(emoji) else CustomEmojiAnswer.Unanswered },
            )
            val observed = collect(emojis, emoji.customEmojiId)

            advanceTimeBy(60_000L)
            assertNull(observed.value)

            online = true
            emojis.connectionReady()
            advanceTimeBy(100L)
            assertEquals(emoji, observed.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun answeredEmojiIsNotAskedAgain() = runTest {
        var asks = 0
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        try {
            val emojis = TdCustomEmojis(
                client = { error("the lookup is replaced in this test") },
                scope = scope,
                lookup = {
                    asks++
                    CustomEmojiAnswer.Found(emoji)
                },
            )
            val first = collect(emojis, emoji.customEmojiId)
            advanceTimeBy(10_000L)
            assertEquals(emoji, first.value)
            assertEquals(emoji, emojis.observe(emoji.customEmojiId).value)
            assertEquals(1, asks)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun emptyAnswerIsAskedOnlyWithinTheRetryBudget() = runTest {
        var asks = 0
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        try {
            val emojis = TdCustomEmojis(
                client = { error("the lookup is replaced in this test") },
                scope = scope,
                lookup = {
                    asks++
                    CustomEmojiAnswer.Missing
                },
            )
            val observed = collect(emojis, emoji.customEmojiId)

            // Первый запрос и четыре повтора по бюджету пауз: 2, 5, 15 и 30 с. Дольше пустой id не спрашивается.
            advanceTimeBy(600_000L)
            assertNull(observed.value)
            assertEquals(5, asks)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun coalescesConcurrentObserversIntoSingleBatchAndSplitsLargeBursts() = runTest {
        val batches = mutableListOf<List<Long>>()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        try {
            val emojis = TdCustomEmojis(
                client = { error("the lookup is replaced in this test") },
                scope = scope,
                batchLookup = { ids ->
                    batches += ids.toList()
                    ids.associateWith { id ->
                        CustomEmojiAnswer.Found(CustomEmoji(id, id.toInt(), "🙂", "application/x-tgsticker"))
                    }
                }
            )
            val observed = (1L..120L).map { collect(emojis, it) }
            advanceTimeBy(100L)

            assertEquals(listOf(100, 20), batches.map { it.size })
            observed.forEachIndexed { index, state ->
                assertEquals((index + 1).toLong(), state.value?.customEmojiId)
            }

            emojis.observe(42L)
            advanceTimeBy(100L)
            assertEquals(2, batches.size)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun partialMissingAndUnansweredRetryIndependentlyWithinBatch() = runTest {
        var online = false
        val askedCounts = HashMap<Long, Int>()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        try {
            val emojis = TdCustomEmojis(
                client = { error("the lookup is replaced in this test") },
                scope = scope,
                batchLookup = { ids ->
                    ids.associateWith { id ->
                        askedCounts[id] = (askedCounts[id] ?: 0) + 1
                        when (id) {
                            1L -> CustomEmojiAnswer.Found(CustomEmoji(1L, 1, "🙂", "image/webp"))
                            2L -> CustomEmojiAnswer.Missing
                            else -> if (online) CustomEmojiAnswer.Found(CustomEmoji(3L, 3, "🎉", "image/webp")) else CustomEmojiAnswer.Unanswered
                        }
                    }
                }
            )
            val found = collect(emojis, 1L)
            val missing = collect(emojis, 2L)
            val unanswered = collect(emojis, 3L)

            advanceTimeBy(100L)
            assertEquals(1L, found.value?.customEmojiId)
            assertNull(missing.value)
            assertNull(unanswered.value)

            advanceTimeBy(60_000L)
            online = true
            emojis.connectionReady()
            advanceTimeBy(100L)
            assertEquals(3L, unanswered.value?.customEmojiId)
            assertEquals(1, askedCounts[1L])
            assertEquals(5, askedCounts[2L])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun retryStopsWhenTheLastCollectorLeavesAndResumesOnReturn() = runTest {
        var asks = 0
        val emojis = TdCustomEmojis(
            client = { error("unused") },
            scope = backgroundScope,
            lookup = {
                asks++
                CustomEmojiAnswer.Unanswered
            }
        )
        val state = emojis.observe(emoji.customEmojiId)
        val first = backgroundScope.launch { state.collect {} }
        val second = backgroundScope.launch { state.collect {} }
        advanceTimeBy(100)
        assertEquals(1, asks)
        first.cancel()
        advanceTimeBy(2_100)
        assertEquals(2, asks)
        second.cancel()
        advanceTimeBy(60_000)
        assertEquals(2, asks)

        backgroundScope.launch { state.collect {} }
        advanceTimeBy(100)
        assertEquals(3, asks)
    }

    @Test
    fun expiredNegativeEntryAndEvictedValuesAreLoadedAgain() = runTest {
        val asks = HashMap<Long, Int>()
        val emojis = TdCustomEmojis(
            client = { error("unused") },
            scope = backgroundScope,
            lookup = { id ->
                val count = asks.getOrDefault(id, 0) + 1
                asks[id] = count
                if (id == 1L && count <= 5) CustomEmojiAnswer.Missing
                else CustomEmojiAnswer.Found(CustomEmoji(id, id.toInt(), "🙂", "image/webp"))
            },
            nowMs = { testScheduler.currentTime }
        )
        val missing = emojis.observe(1L)
        val job = backgroundScope.launch { missing.collect {} }
        advanceTimeBy(60_000)
        assertEquals(5, asks[1L])
        job.cancel()
        val cached = backgroundScope.launch { missing.collect {} }
        advanceTimeBy(100)
        assertEquals(5, asks[1L])
        cached.cancel()
        advanceTimeBy(300_000)
        val expired = backgroundScope.launch { missing.collect {} }
        advanceTimeBy(100)
        assertEquals(6, asks[1L])
        assertEquals(1L, missing.value?.customEmojiId)
        expired.cancel()
        (2L..513L).forEach { collect(emojis, it) }
        advanceTimeBy(100)
        assertNull(missing.value)
        backgroundScope.launch { missing.collect {} }
        advanceTimeBy(100)
        assertEquals(7, asks[1L])
    }

    private fun kotlinx.coroutines.test.TestScope.collect(emojis: TdCustomEmojis, id: Long): StateFlow<CustomEmoji?> =
        emojis.observe(id).also { state -> backgroundScope.launch { state.collect {} } }

}
