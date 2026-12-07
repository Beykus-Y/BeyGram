package com.beykus.beygram.data.media

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The three #1228 decode probes only ask whether a frame exists at a timestamp. Each returned frame is owned by the
 * probe and must be released immediately instead of being dropped for the garbage collector.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoNoteProbeFrameOwnershipTest {
    private fun frame() = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

    @Test
    fun `every non-null probe frame is recycled at the original three positions`() {
        val positions = mutableListOf<Long>()
        val frames = mutableListOf<Bitmap>()

        val decoded = countDecodableProbeFrames(10_000L) { positionUs ->
            positions += positionUs
            frame().also { frames += it }
        }

        assertEquals(listOf(0L, 5_000_000L, 9_000_000L), positions)
        assertEquals(3, decoded)
        assertEquals(3, frames.size)
        frames.forEach { assertTrue("probe frame must be released immediately", it.isRecycled) }
    }

    @Test
    fun `null probe frames stay missing and the remaining frames are still released`() {
        val frames = mutableListOf<Bitmap>()

        val decoded = countDecodableProbeFrames(10_000L) { positionUs ->
            if (positionUs == 5_000_000L) null else frame().also { frames += it }
        }

        assertEquals(2, decoded)
        assertEquals(2, frames.size)
        frames.forEach { assertTrue("decoded probe frame must be released", it.isRecycled) }
    }

    @Test
    fun `a failing probe keeps the already returned frame released`() {
        val first = frame()
        var calls = 0

        val failure = assertThrows(IllegalStateException::class.java) {
            countDecodableProbeFrames(10_000L) {
                calls += 1
                if (calls == 2) error("synthetic decoder failure")
                first
            }
        }

        assertEquals("synthetic decoder failure", failure.message)
        assertEquals(2, calls)
        assertTrue("the first frame must be released before the next probe throws", first.isRecycled)
    }

    @Test
    fun `a missing duration keeps the original clamped probe positions`() {
        val positions = mutableListOf<Long>()

        val decoded = countDecodableProbeFrames(0L) {
            positions += it
            null
        }

        assertEquals(listOf(0L, 0L, 1_000L), positions)
        assertEquals(0, decoded)
    }
}
