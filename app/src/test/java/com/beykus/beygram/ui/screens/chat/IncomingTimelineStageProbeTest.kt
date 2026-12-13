package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.tdlib.MessageHistoryStore
import com.beykus.beygram.domain.model.ChatMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hosted JVM diagnostic, not a latency gate or an Android frame benchmark. Uses the real open-history
 * store and prepared timeline flow with synthetic ordinary messages only. The clock starts at put(),
 * not at the TDLib callback; the receiver is a test collector, not Compose or the GPU.
 */
class IncomingTimelineStageProbeTest {
    @Test
    fun traceOpenHistoryStoreAndPreparation() = runBlocking {
        for (initialRows in listOf(80, 600, 2400)) traceCase(initialRows)
    }

    private suspend fun traceCase(initialRows: Int) = coroutineScope {
        val store = MessageHistoryStore()
        store.opened(Chat)
        store.finishLoad(Chat, List(initialRows) { plainText(it + 1L) }, hasOlder = true)
        val observations = Channel<Pair<PreparedChatTimeline, Long>>(Channel.UNLIMITED)
        val collector = launch {
            store.observe(Chat).preparedTimeline(waveChat = true).collect { sample ->
                observations.send(sample to System.nanoTime())
            }
        }

        suspend fun await(id: Long): Pair<PreparedChatTimeline, Long> = withTimeout(10_000) {
            var next = observations.receive()
            while (next.first.history.messages.lastOrNull()?.id != id) next = observations.receive()
            next
        }

        try {
            await(initialRows.toLong()) // Wait for the loaded chat, not a cold collector startup.
            val putToPublish = mutableListOf<Long>()
            val publishToPrepared = mutableListOf<Long>()
            repeat(Warmup + Samples) { index ->
                val message = plainText(initialRows + index + 1L)
                val begin = System.nanoTime()
                var publishMark: Long? = null
                store.put(message) {
                    check(publishMark == null)
                    publishMark = System.nanoTime()
                }
                val marked = checkNotNull(publishMark)
                val (prepared, observed) = await(message.id)
                check(observed - marked >= 0L && marked - begin >= 0L)
                check(prepared.rows.items.first().messages.single().id == message.id)
                if (index >= Warmup) {
                    putToPublish += marked - begin
                    publishToPrepared += observed - marked
                }
            }

            // Even when intermediate snapshots conflate, a burst must not lose or reorder messages.
            val lastBeforeBurst = initialRows + Warmup + Samples.toLong()
            val burst = (1L..3L).map { lastBeforeBurst + it }
            for (id in burst) store.put(plainText(id))
            val final = await(burst.last()).first
            assertEquals(burst, final.history.messages.takeLast(3).map { it.id })
            assertEquals(burst.asReversed(), final.rows.items.take(3).map { it.messages.single().id })
            assertEquals(initialRows + Warmup + Samples + 3, final.history.messages.size)
            assertTrue(!final.history.hasNewerMessages)
            assertEquals(final.history.messages.size, final.history.messages.map { it.id }.toSet().size)
            stats("store_to_publish", initialRows, putToPublish)
            stats("publish_to_prepared", initialRows, publishToPrepared)
            println("BG_INCOMING_PROBE initial_rows=$initialRows burst_newest_count=3 order=ok no_duplicates=true")
        } finally {
            collector.cancel()
            observations.cancel()
        }
    }

    private fun stats(stage: String, initialRows: Int, samples: List<Long>) {
        val sorted = samples.sorted()
        require(sorted.size == Samples)
        val p50 = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
        val p95 = sorted[(sorted.size * 95 + 99) / 100 - 1]
        println("BG_INCOMING_PROBE initial_rows=$initialRows samples=${sorted.size} stage=$stage " +
            "p50_ns=$p50 p95_ns=$p95 max_ns=${sorted.last()}")
    }

    private fun plainText(id: Long) = ChatMessage(
        id = id, chatId = Chat, text = "Synthetic message $id", time = "",
        isOutgoing = false, dateSeconds = id,
    )

    private companion object {
        const val Chat = 1L
        const val Warmup = 12
        const val Samples = 32
    }
}
