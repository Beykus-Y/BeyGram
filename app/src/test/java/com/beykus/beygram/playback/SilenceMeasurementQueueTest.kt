package com.beykus.beygram.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SilenceMeasurementQueueTest {
    private fun task(taskKey: String, length: Long, block: suspend () -> Unit): SilenceMeasurementTask =
        object : SilenceMeasurementTask {
            override val key: String = taskKey
            override val fileLength: Long = length
            override suspend fun measure() = block()
        }

    @Test fun repeatedRequestsForOneVersionRunOnce() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val queue = SilenceMeasurementQueue(this)
        val measurement = task("song", 10L) {
            calls++
            started.complete(Unit)
            release.await()
        }

        queue.submit(listOf(measurement))
        runCurrent()
        assertTrue(started.isCompleted)

        // A quick queue change asks for the same version again while the first measurement is still running.
        queue.submit(listOf(measurement, task("song", 10L) { calls++ }))
        runCurrent()
        assertEquals(1, calls)

        release.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, calls)
    }

    @Test fun newerVersionReplacesAQueuedOldVersion() = runTest {
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val queue = SilenceMeasurementQueue(this)
        queue.submit(listOf(task("blocker", 1L) {
            events += "blocker:start"
            release.await()
            events += "blocker:end"
        }))
        runCurrent()
        assertEquals(listOf("blocker:start"), events)

        queue.submit(listOf(task("song", 10L) { events += "song:10" }))
        queue.submit(listOf(task("song", 20L) { events += "song:20" }))
        release.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("blocker:start", "blocker:end", "song:20"), events)
    }

    @Test fun failedMeasurementIsRetriedByTheNextRequest() = runTest {
        var attempts = 0
        val queue = SilenceMeasurementQueue(this)
        val measurement = task("song", 10L) {
            attempts++
            if (attempts == 1) error("transient decode failure")
        }

        queue.submit(listOf(measurement))
        advanceUntilIdle()
        assertEquals(1, attempts)

        queue.submit(listOf(measurement))
        advanceUntilIdle()
        assertEquals(2, attempts)
    }

    @Test fun cancellingARequesterDoesNotCancelSharedWork() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val queue = SilenceMeasurementQueue(this)
        val requester = launch {
            queue.submit(listOf(task("song", 10L) {
                started.complete(Unit)
                release.await()
                finished.complete(Unit)
            }))
            awaitCancellation()
        }

        runCurrent()
        assertTrue(started.isCompleted)
        requester.cancelAndJoin()
        assertFalse(finished.isCompleted)

        release.complete(Unit)
        advanceUntilIdle()
        assertTrue(finished.isCompleted)
    }

    @Test fun aFinishedWorkerCannotHandTheNextTaskToASecondWorker() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        val submitGate = CompletableDeferred<Unit>()
        val nextGate = CompletableDeferred<Unit>()
        var nextCalls = 0
        val queue = SilenceMeasurementQueue(this)
        val first = task("first", 1L) { firstGate.await() }
        val next = task("next", 2L) {
            nextCalls++
            nextGate.await()
        }

        queue.submit(listOf(first))
        runCurrent()

        // This submission is dispatched while the worker is between two files. If the worker released ownership before
        // re-checking its queue, both it and a new worker would take `next` and measure it at the same time.
        launch {
            submitGate.await()
            queue.submit(listOf(next))
        }
        runCurrent()

        firstGate.complete(Unit)
        submitGate.complete(Unit)
        runCurrent()
        assertEquals(1, nextCalls)

        nextGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, nextCalls)
    }

    @Test fun replacedVersionCoalescesWithItsOwnDuplicate() = runTest {
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val queue = SilenceMeasurementQueue(this)
        queue.submit(listOf(task("blocker", 1L) {
            events += "blocker"
            release.await()
        }))
        runCurrent()

        queue.submit(listOf(task("song", 10L) { events += "song:10" }))
        // The replaced version arrives twice: the first queued copy drops the old version, the duplicate adds no work.
        queue.submit(
            listOf(
                task("song", 20L) { events += "song:20-first" },
                task("song", 20L) { events += "song:20-second" }
            )
        )
        release.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("blocker", "song:20-first"), events)
    }
}
