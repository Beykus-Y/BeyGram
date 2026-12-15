package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Manual probe of the actual originOfTrackId() over synthetic full history; no network is used. */
class YandexWaveOriginLookupBenchmarkTest {
    @Volatile
    private var sink: WaveTrackOrigin? = null

    @Test
    fun measureOriginLookupOnFullHistory() {
        if (System.getenv("ORIGIN_LOOKUP_BENCHMARK") != "true") return

        val bean = java.lang.management.ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
            ?: error("HotSpot ThreadMXBean allocation counter is unavailable")
        assertTrue("Thread allocation accounting must be enabled", bean.isThreadAllocatedMemorySupported)
        if (!bean.isThreadAllocatedMemoryEnabled) bean.isThreadAllocatedMemoryEnabled = true

        val cases = listOf(
            makeCase("fresh", 399 to "fresh-id"),
            makeCase("old", 0 to "old-id"),
            makeCase("repeat", 20 to "repeat-id", 175 to "repeat-id", 399 to "repeat-id"),
            makeCase("miss"),
        )
        for ((label, session, query, expectedBatch) in cases) {
            assertEquals(expectedBatch, session.originOfTrackId(query)?.batchId)
            val warmup = 1_000
            val rounds = 5
            val iterations = 1_000
            repeat(warmup) { sink = session.originOfTrackId(query) }
            val bytes = LongArray(rounds)
            val nanos = LongArray(rounds)
            repeat(rounds) { round ->
                val threadId = Thread.currentThread().threadId()
                val beforeBytes = bean.getThreadAllocatedBytes(threadId)
                val beforeNanos = System.nanoTime()
                repeat(iterations) { sink = session.originOfTrackId(query) }
                nanos[round] = System.nanoTime() - beforeNanos
                bytes[round] = bean.getThreadAllocatedBytes(threadId) - beforeBytes
            }
            println("ORIGIN_LOOKUP_BENCH case=$label history=${YandexWave.MAX_ORIGINS} " +
                "warmup=$warmup rounds=$rounds iterations=$iterations " +
                "bytesPerOp=${bytes.map { it / iterations }} nanosPerOp=${nanos.map { it / iterations }}")
        }
        assertNull(cases.last().second.originOfTrackId(cases.last().third))
    }

    private fun makeCase(label: String, vararg matches: Pair<Int, String>): Case {
        val byIndex = matches.toMap()
        var expectedBatch: String? = null
        val origins = linkedMapOf<String, WaveTrackOrigin>()
        repeat(YandexWave.MAX_ORIGINS) { index ->
            val queueId = byIndex[index] ?: "track-$index"
            val batchId = "batch-$index"
            origins["player-key-$index"] = WaveTrackOrigin(queueId, "session-$index", batchId)
            if (queueId == byIndex.values.lastOrNull()) expectedBatch = batchId
        }
        val target = matches.firstOrNull()?.second ?: "not-present"
        val session = YandexWaveSession(
            seeds = emptyList(),
            start = { _, _ -> ProviderResult.Success(YandexWaveBatch("s", "b", emptyList(), false, false)) },
            next = { _, _ -> ProviderResult.Success(YandexWaveBatch("s", "b", emptyList(), false, false)) },
            initialOrigins = origins,
        )
        return Case(label, session, target, expectedBatch)
    }

    private data class Case(
        val label: String,
        val second: YandexWaveSession,
        val third: String,
        val fourth: String?,
    )
}
