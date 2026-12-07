package com.beykus.beygram.ui.screens.chat

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoSpeedHoldTest {
    @Test
    fun leavingBeforeLongPressPreventsAnySpeedOrHapticCallback() = runTest {
        val callbacks = mutableListOf<Boolean>()
        val hold = VideoSpeedHold(backgroundScope, canBoost = { true }, onBoost = { callbacks += it })
        hold.start()
        advanceTimeBy(180L)
        hold.stop()
        advanceTimeBy(200L)
        runCurrent()
        assertEquals(emptyList<Boolean>(), callbacks)
    }

    @Test
    fun stoppingAnActiveBoostRestoresSpeedAndLateReleaseCannotStopANewPress() = runTest {
        val callbacks = mutableListOf<Boolean>()
        val hold = VideoSpeedHold(backgroundScope, canBoost = { true }, onBoost = { callbacks += it })
        val original = hold.start()
        advanceTimeBy(281L)
        assertEquals(listOf(true), callbacks)
        hold.stop()
        assertEquals(listOf(true, false), callbacks)

        val next = hold.start()
        hold.release(original)
        advanceTimeBy(281L)
        hold.release(next)
        assertEquals(listOf(true, false, true, false), callbacks)
    }
}
