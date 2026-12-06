package com.beykus.beygram.data.media.camera.note.gpu

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Timeout/release ordering at the GPU-take admission seam; no Android camera involved. */
class GpuTakeAdmissionFenceTest {
    @Test
    fun confirmedCleanupAllowsTheNextTakeImmediately() {
        val fence = GpuTakeAdmissionFence()
        val first = checkNotNull(fence.tryAcquire())

        assertTrue(fence.release(first, cleanupConfirmed = true))
        assertFalse(fence.isBlocked())
        assertNotNull(fence.tryAcquire())
    }

    @Test
    fun unconfirmedCleanupRefusesTheSecondGpuTakeUntilItsReleaseSignal() {
        val fence = GpuTakeAdmissionFence()
        val first = checkNotNull(fence.tryAcquire())

        assertFalse(fence.release(first, cleanupConfirmed = false))
        assertTrue(fence.isBlocked())
        assertNull("a second GPU take must not receive the lease after a cleanup timeout", fence.tryAcquire())
        assertNull("repeated attempts must stay refused", fence.tryAcquire())

        assertTrue(fence.confirmCleanup(first))
        assertFalse(fence.isBlocked())
        assertNotNull("admission opens only after the release signal", fence.tryAcquire())
    }

    @Test
    fun cancelledResultCannotReleaseAdmissionAndReleaseHappensOnce() {
        val fence = GpuTakeAdmissionFence()
        val first = checkNotNull(fence.tryAcquire())

        assertFalse(fence.release(first, cleanupConfirmed = false))
        assertFalse("the same take cannot confirm twice", fence.confirmCleanup(first))
        assertTrue(fence.isBlocked())
        assertFalse("a duplicate release cannot open admission", fence.release(first, cleanupConfirmed = true))
        assertNull(fence.tryAcquire())

        assertTrue(fence.confirmCleanup(first))
        assertFalse("the delayed cleanup signal is consumed exactly once", fence.confirmCleanup(first))
        assertNotNull(fence.tryAcquire())
    }

    @Test
    fun staleTakeCannotConfirmAnotherTakeCleanup() {
        val fence = GpuTakeAdmissionFence()
        val first = checkNotNull(fence.tryAcquire())
        assertFalse(fence.release(first, cleanupConfirmed = false))

        assertFalse(fence.confirmCleanup(GpuTakeAdmissionFence.Take(-1L)))
        assertTrue(fence.isBlocked())
        assertNull(fence.tryAcquire())
    }
}
