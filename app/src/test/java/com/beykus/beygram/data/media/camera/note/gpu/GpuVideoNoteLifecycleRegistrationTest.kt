package com.beykus.beygram.data.media.camera.note.gpu

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class GpuVideoNoteLifecycleRegistrationTest {
    private class Owner(started: Boolean = true) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
        init {
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            if (started) lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
    }

    @Test fun registrationIsCreatedOnMainAndWorkerReleasePostsRemovalToMainOnce() {
        val owner = Owner()
        val registration = GpuVideoNoteLifecycleRegistration(owner)
        val closes = AtomicInteger()
        val session = AutoCloseable { closes.incrementAndGet() }
        registration.attach(session)

        val worker = Thread { registration.release(session) }
        worker.start()
        worker.join(1_000)
        assertFalse("release must not wait for main", worker.isAlive)
        assertEquals(0, closes.get())
        assertTrue(registration.isClosed)
        ShadowLooper.idleMainLooper()

        // A released observer does not react to later lifecycle transitions.
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertEquals(0, closes.get())
    }

    @Test fun stopClosesAttachedSessionOnceAndCancelsInFlightRegistration() {
        val owner = Owner()
        val ended = AtomicInteger()
        val registration = GpuVideoNoteLifecycleRegistration(owner) { ended.incrementAndGet() }
        val closes = AtomicInteger()
        registration.attach(AutoCloseable { closes.incrementAndGet() })

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        registration.cancel()

        assertTrue(registration.isClosed)
        assertTrue(registration.hasLifecycleEnded)
        assertEquals(1, closes.get())
        assertEquals(1, ended.get())
    }

    @Test fun cancellationBeforeWorkerAttachRejectsAndClosesLateSession() {
        val owner = Owner()
        val registration = GpuVideoNoteLifecycleRegistration(owner)
        registration.cancel()
        val closes = AtomicInteger()
        val lateSession = AutoCloseable { closes.incrementAndGet() }

        val failure = runCatching { registration.attach(lateSession) }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(1, closes.get())
    }

    @Test fun lateGpuStartIsRejectedBeforePreparingWhenOwnerHasNotStarted() {
        val owner = Owner(started = false)

        assertFalse(canStartGpuVideoNote(owner.lifecycle.currentState))
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        assertTrue(canStartGpuVideoNote(owner.lifecycle.currentState))
    }

    @Test fun staleLifecycleCallbackCannotCancelTheNextTake() {
        val previousTake = Any()
        val nextTake = Any()
        var nextJobCancelled = false

        if (isCurrentGpuVideoNoteLifecycleCallback(4, 5, previousTake, nextTake)) {
            nextJobCancelled = true
        }

        assertFalse(nextJobCancelled)
        assertTrue(isCurrentGpuVideoNoteLifecycleCallback(5, 5, nextTake, nextTake))
    }
}
