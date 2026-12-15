package com.beykus.beygram.analytics

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsStartupRetryTest {
    @Test
    fun restoredDeadlineIsReadInTheWorkerAndRetriedAtTheAbsoluteDeadline() = runTest {
        var reads = 0
        var retries = 0
        val job = restoredAnalyticsRetry(
            readDeadline = { reads++; 10_000L },
            clock = { testScheduler.currentTime },
            retry = { retries++ },
        )

        assertEquals(0, reads)
        advanceTimeBy(3_000)
        job.start()
        assertEquals(0, reads)
        runCurrent()
        assertEquals(1, reads)
        advanceTimeBy(6_999)
        runCurrent()
        assertEquals(0, retries)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, retries)
    }

    @Test
    fun noPersistedBackoffLeavesTheFirstAttemptToTheExistingPeriodicLoop() = runTest {
        var retries = 0
        restoredAnalyticsRetry(
            readDeadline = { 0L },
            clock = { 10_000L },
            retry = { retries++ },
        ).start()
        runCurrent()
        assertEquals(0, retries)
    }
}
