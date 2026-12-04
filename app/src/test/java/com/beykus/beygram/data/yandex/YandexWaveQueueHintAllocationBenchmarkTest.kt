package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Manual allocation probe for queueHint(). Run only with QUEUE_HINT_BENCHMARK=true and this test filter.
 * Uses synthetic IDs and HotSpot's per-thread allocated-byte counter; it never calls the network.
 */
class YandexWaveQueueHintAllocationBenchmarkTest {
    @Test
    fun measureQueueHintAllocations() {
        if (System.getenv("QUEUE_HINT_BENCHMARK") != "true") return

        val bean = java.lang.management.ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
            ?: error("HotSpot ThreadMXBean allocation counter is unavailable")
        assertTrue("Thread allocation accounting must be enabled", bean.isThreadAllocatedMemorySupported)
        if (!bean.isThreadAllocatedMemoryEnabled) bean.isThreadAllocatedMemoryEnabled = true

        val method = YandexWaveSession::class.java.getDeclaredMethod("queueHint").apply { isAccessible = true }
        val rounds = 5
        val iterations = 10_000
        for (count in listOf(0, 50, 1000)) {
            val session = sessionWithGiven(count)
            repeat(10_000) { method.invoke(session) }
            val bytes = LongArray(rounds)
            val nanos = LongArray(rounds)
            repeat(rounds) { round ->
                val threadId = Thread.currentThread().threadId()
                val beforeBytes = bean.getThreadAllocatedBytes(threadId)
                val beforeNanos = System.nanoTime()
                repeat(iterations) { method.invoke(session) }
                nanos[round] = System.nanoTime() - beforeNanos
                bytes[round] = bean.getThreadAllocatedBytes(threadId) - beforeBytes
            }
            println("QUEUE_HINT_BENCH count=$count rounds=$rounds iterations=$iterations " +
                "bytesPerOp=${bytes.map { it / iterations }} nanosPerOp=${nanos.map { it / iterations }}")
        }
    }

    private fun sessionWithGiven(count: Int) = YandexWaveSession(
        seeds = emptyList(),
        start = { _, _ -> ProviderResult.Success(YandexWaveBatch("s", "b", emptyList(), false, false)) },
        next = { _, _ -> ProviderResult.Success(YandexWaveBatch("s", "b", emptyList(), false, false)) },
        initialGiven = (0 until count).map { "id-$it" },
    )
}
