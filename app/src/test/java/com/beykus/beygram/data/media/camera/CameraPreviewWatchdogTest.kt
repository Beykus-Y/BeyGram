package com.beykus.beygram.data.media.camera

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraPreviewWatchdogTest {
    @Test
    fun repeatedIdleDoesNotExtendTheDeadline() = runTest {
        val watchdog = CameraPreviewWatchdog(this)
        var timeouts = 0
        watchdog.arm { timeouts++ }
        advanceTimeBy(2_000)
        watchdog.arm { error("Repeated IDLE replaced the original deadline") }
        advanceTimeBy(999)
        assertEquals(0, timeouts)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, timeouts)
    }

    @Test
    fun streamingOrClosingCancelsAndNextInterruptionGetsItsOwnDeadline() = runTest {
        val watchdog = CameraPreviewWatchdog(this)
        var timeouts = 0
        watchdog.arm { error("Previous session timeout fired") }
        advanceTimeBy(2_999)
        watchdog.cancel()
        watchdog.arm { timeouts++ }
        advanceTimeBy(2_999)
        assertEquals(0, timeouts)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, timeouts)
    }
}
