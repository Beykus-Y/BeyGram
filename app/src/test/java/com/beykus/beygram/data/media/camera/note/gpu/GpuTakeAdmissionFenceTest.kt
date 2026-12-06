package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Admission follows the session's physical release latch, not result cancellation or stop calls.
 * No Android camera is involved, so each ordering below is deterministic.
 */
class GpuTakeAdmissionFenceTest {
    @Test
    fun confirmedReleaseAdmitsTheNextTakeImmediately() {
        val fence = GpuTakeAdmissionFence()
        val first = TakeRelease()

        assertTrue(fence.track(first))
        assertTrue(fence.hasUnreleasedCleanup())

        first.releaseResources()

        assertFalse("a confirmed physical release opens admission", fence.hasUnreleasedCleanup())
        assertTrue(fence.track(TakeRelease()))
    }

    @Test
    fun cancelledResultAloneDoesNotReleaseAdmission() {
        val fence = GpuTakeAdmissionFence()
        val take = TakeRelease()
        assertTrue(fence.track(take))

        // Cancelling the result is a separate event from physical cleanup.
        take.resultCancelled = true
        assertTrue("a cancelled result must not open admission", fence.hasUnreleasedCleanup())
        assertTrue(fence.hasUnreleasedCleanup())

        take.releaseResources()

        assertFalse("only the physical release opens admission", fence.hasUnreleasedCleanup())
    }

    @Test
    fun failedTakeOpensOnlyAfterItsResourcesAreReallyReleased() {
        val fence = GpuTakeAdmissionFence()
        val take = TakeRelease()
        assertTrue(fence.track(take))

        take.failed = true
        assertTrue("a failed take may still own CameraX resources", fence.hasUnreleasedCleanup())

        take.releaseResources()

        assertFalse(fence.hasUnreleasedCleanup())
    }

    @Test
    fun releaseBeforeTheTerminalCheckIsRemembered() {
        val fence = GpuTakeAdmissionFence()
        val alreadyReleased = CountDownLatch(1).apply { countDown() }

        assertTrue(fence.track(TakeRelease(alreadyReleased)))

        assertFalse("a latch that reached zero before stop() is already confirmed", fence.hasUnreleasedCleanup())
    }

    @Test
    fun unreleasedTakeCannotBeOverwrittenByANewerTake() {
        val fence = GpuTakeAdmissionFence()
        val old = TakeRelease()
        val newer = TakeRelease(CountDownLatch(1).apply { countDown() })

        assertTrue(fence.track(old))
        assertFalse("a stale unreleased take keeps ownership", fence.track(newer))
        assertTrue("a newer released take cannot clear the old owner", fence.hasUnreleasedCleanup())

        old.releaseResources()

        assertFalse(fence.hasUnreleasedCleanup())
        assertTrue(fence.track(newer))
    }

    @Test
    fun neverSignalledCleanupKeepsRefusingWithoutBlockingOrOverwriting() {
        val fence = GpuTakeAdmissionFence()
        val stuck = TakeRelease()
        assertTrue(fence.track(stuck))

        repeat(100) {
            assertTrue("admission stays closed while the signal is missing", fence.hasUnreleasedCleanup())
        }
        assertFalse(fence.track(TakeRelease()))

        stuck.releaseResources()
        assertFalse(fence.hasUnreleasedCleanup())
    }

    private class TakeRelease(
        private val released: CountDownLatch = CountDownLatch(1),
        var resultCancelled: Boolean = false,
        var failed: Boolean = false
    ) : GpuTakeAdmissionFence.CleanupRelease {
        override fun isReleased(): Boolean = released.count == 0L

        fun releaseResources() = released.countDown()
    }
}
