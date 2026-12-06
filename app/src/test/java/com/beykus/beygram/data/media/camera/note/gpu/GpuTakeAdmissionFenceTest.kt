package com.beykus.beygram.data.media.camera.note.gpu

import com.beykus.beygram.data.media.camera.CameraUseArbiter
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Admission follows the session's physical release latch, not result cancellation or stop calls.
 * The fence only ever stores that [CountDownLatch], never the session. No Android camera is
 * involved, so each ordering below is deterministic.
 */
class GpuTakeAdmissionFenceTest {
    @Test
    fun throwingCameraCloseDoesNotOpenFenceOrReleaseArbiterLease() {
        val fence = GpuTakeAdmissionFence()
        val signal = GpuResourceReleaseSignal()
        val arbiter = CameraUseArbiter()
        val lease = checkNotNull(arbiter.tryAcquire())
        assertTrue(fence.track(signal.latch))
        lease.retainUntilClean {
            check(!fence.hasUnreleasedCleanup()) { "GPU camera cleanup is still pending" }
        }

        var closeAttempts = 0
        try {
            signal.closeAndConfirm {
                closeAttempts++
                error("synthetic CameraX close failure")
            }
            throw AssertionError("failed close must propagate")
        } catch (_: IllegalStateException) {
            // Expected: the camera still may be owned.
        }
        assertEquals(1L, signal.latch.count)
        assertTrue(fence.hasUnreleasedCleanup())
        assertNull("arbiter retains camera admission after failed close", arbiter.tryAcquire())

        signal.closeAndConfirm { closeAttempts++ }
        assertEquals("an ambiguous close is attempted once", 1, closeAttempts)
        assertEquals(1L, signal.latch.count)
    }

    @Test
    fun successfulCloseConfirmsOnceAndReleasesTheArbiterLease() {
        val fence = GpuTakeAdmissionFence()
        val signal = GpuResourceReleaseSignal()
        val arbiter = CameraUseArbiter()
        val lease = checkNotNull(arbiter.tryAcquire())
        assertTrue(fence.track(signal.latch))
        lease.retainUntilClean { check(!fence.hasUnreleasedCleanup()) }

        var closeAttempts = 0
        signal.closeAndConfirm { closeAttempts++ }
        signal.closeAndConfirm { closeAttempts++ }

        assertEquals(1, closeAttempts)
        assertFalse(fence.hasUnreleasedCleanup())
        val nextLease = checkNotNull(arbiter.tryAcquire())
        nextLease.release()
    }

    @Test
    fun noOwnershipPathDoesNotKeepAdmissionClosed() {
        val fence = GpuTakeAdmissionFence()
        val signal = GpuResourceReleaseSignal()
        val arbiter = CameraUseArbiter()

        signal.confirmNoResources()
        assertTrue(fence.track(signal.latch))
        assertFalse(fence.hasUnreleasedCleanup())
        checkNotNull(arbiter.tryAcquire()).release()
    }

    @Test
    fun confirmedReleaseAdmitsTheNextTakeImmediately() {
        val fence = GpuTakeAdmissionFence()
        val first = CountDownLatch(1)

        assertTrue(fence.track(first))
        assertTrue(fence.hasUnreleasedCleanup())

        first.countDown()

        assertFalse("a confirmed physical release opens admission", fence.hasUnreleasedCleanup())
        assertTrue(fence.track(CountDownLatch(1)))
    }

    @Test
    fun cancelledResultAloneDoesNotReleaseAdmission() {
        val fence = GpuTakeAdmissionFence()
        val release = CountDownLatch(1)
        assertTrue(fence.track(release))

        // Cancelling/discarding a result never touches the physical release latch.
        assertTrue("a cancelled result must not open admission", fence.hasUnreleasedCleanup())
        assertTrue(fence.hasUnreleasedCleanup())

        release.countDown()

        assertFalse("only the physical release opens admission", fence.hasUnreleasedCleanup())
    }

    @Test
    fun failedTakeOpensOnlyAfterItsResourcesAreReallyReleased() {
        val fence = GpuTakeAdmissionFence()
        val release = CountDownLatch(1)
        assertTrue(fence.track(release))

        assertTrue("a failed take may still own CameraX resources", fence.hasUnreleasedCleanup())

        release.countDown()

        assertFalse(fence.hasUnreleasedCleanup())
    }

    @Test
    fun releaseBeforeTheTerminalCheckIsRemembered() {
        val fence = GpuTakeAdmissionFence()
        val alreadyReleased = CountDownLatch(1).apply { countDown() }

        assertTrue(fence.track(alreadyReleased))

        assertFalse("a latch that reached zero before stop() is already confirmed", fence.hasUnreleasedCleanup())
    }

    @Test
    fun unreleasedTakeCannotBeOverwrittenByANewerTake() {
        val fence = GpuTakeAdmissionFence()
        val old = CountDownLatch(1)
        val newer = CountDownLatch(1).apply { countDown() }

        assertTrue(fence.track(old))
        assertFalse("a stale unreleased take keeps ownership", fence.track(newer))
        assertTrue("a newer released take cannot clear the old owner", fence.hasUnreleasedCleanup())

        old.countDown()

        assertFalse(fence.hasUnreleasedCleanup())
        assertTrue(fence.track(newer))
    }

    @Test
    fun neverSignalledCleanupKeepsRefusingWithoutBlockingOrOverwriting() {
        val fence = GpuTakeAdmissionFence()
        val stuck = CountDownLatch(1)
        assertTrue(fence.track(stuck))

        repeat(100) {
            assertTrue("admission stays closed while the signal is missing", fence.hasUnreleasedCleanup())
        }
        assertFalse(fence.track(CountDownLatch(1)))

        stuck.countDown()
        assertFalse(fence.hasUnreleasedCleanup())
    }

    /**
     * Structural check by type and field rather than a flaky GC probe: the fence can only keep a
     * plain JDK latch (which has no back-reference to the session), and it drops that latch once
     * the release is observed.
     */
    @Test
    fun releasedLatchIsDroppedOnReadAndNoSessionIsRetained() {
        val fence = GpuTakeAdmissionFence()
        val release = CountDownLatch(1)
        assertTrue(fence.track(release))

        val tracked = GpuTakeAdmissionFence::class.java.getDeclaredField("tracked").apply { isAccessible = true }
        assertEquals("the fence retains only the JDK release latch", CountDownLatch::class.java, tracked.type)
        assertSame(release, tracked.get(fence))

        release.countDown()
        assertFalse(fence.hasUnreleasedCleanup())
        assertNull("a released latch is dropped as soon as admission observes it", tracked.get(fence))
    }
}
