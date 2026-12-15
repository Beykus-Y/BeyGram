package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexPlaysSenderTest {

    private fun event(track: String, startedAt: Long) = YandexPlayEvent(
        trackId = track,
        albumId = null,
        startedAtMs = startedAt,
        playedSeconds = 30.0,
        playId = "play-$track-$startedAt",
        from = "mobile-radio",
        addTracksToPlayerTime = "000000000001-1700000000",
        reportedAtMs = startedAt + 30_000L,
    )

    private val ok = ProviderResult.Success(Unit)
    private val failed = ProviderResult.Failure(MusicProviderFailure.Network)

    @Test
    fun sendsInBatchesOfFiveUntilEmpty() {
        val queue = YandexPlaysQueue()
        (1..12).forEach { queue.offer(event("$it", it.toLong())) }
        val sizes = mutableListOf<Int>()
        val sender = YandexPlaysSender(queue) { batch -> sizes += batch.size; ok }

        assertEquals(12, sender.drain())
        assertEquals(listOf(5, 5, 2), sizes)
        assertEquals(0, queue.size())
    }

    @Test
    fun failedBatchIsKeptAndTheRestOfThePassStops() {
        val queue = YandexPlaysQueue()
        (1..7).forEach { queue.offer(event("$it", it.toLong())) }
        var calls = 0
        val sender = YandexPlaysSender(queue) { calls++; if (calls == 1) ok else failed }

        assertEquals(5, sender.drain())
        assertEquals(2, calls)
        assertEquals(2, queue.size())
    }

    @Test
    fun unsendableEventsAreDroppedNotRetried() {
        val queue = YandexPlaysQueue()
        queue.offer(event("1", 1L).copy(from = ""))
        queue.offer(event("2", 2L))
        val sent = mutableListOf<String>()
        val sender = YandexPlaysSender(queue) { batch -> sent += batch.map { it.trackId }; ok }

        assertEquals(1, sender.drain())
        assertEquals(listOf("2"), sent)
        assertEquals(0, queue.size())
    }

    @Test
    fun emptyQueueSendsNothing() {
        var calls = 0
        val sender = YandexPlaysSender(YandexPlaysQueue()) { calls++; ok }
        assertEquals(0, sender.drain())
        assertEquals(0, calls)
    }

    @Test
    fun rejectedBatchIsDroppedNotRetried() {
        val queue = YandexPlaysQueue()
        (1..2).forEach { queue.offer(event("$it", it.toLong())) }
        val rejected = ProviderResult.Failure(MusicProviderFailure.Unknown)
        var calls = 0
        val sender = YandexPlaysSender(queue) { calls++; rejected }

        assertEquals(0, sender.drain())
        assertEquals(0, queue.size())
        sender.drain()
        assertEquals(1, calls)
    }

    @Test
    fun retryableBatchIsDroppedAfterMaxAttempts() {
        val queue = YandexPlaysQueue()
        queue.offer(event("1", 1L))
        var calls = 0
        val sender = YandexPlaysSender(queue) { calls++; failed }

        repeat(YandexPlaysSender.MAX_ATTEMPTS + 2) { sender.drain() }
        assertEquals(YandexPlaysSender.MAX_ATTEMPTS, calls)
        assertEquals(0, queue.size())
    }

    @Test
    fun sendIsOnlyAllowedBySwitchAndDevChannel() {
        assertTrue(YANDEX_PLAYS_SEND_ENABLED)
        assertFalse(yandexPlaysSendAllowed("com.beykus.beygram"))
    }
}
