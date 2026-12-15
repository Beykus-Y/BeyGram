package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraProviderStartupTest {
    @Test
    fun failedInitializationCanRetryExactlyOnceAndReachReady() {
        val owner = FakeOwner()
        owner.startup.start()
        owner.startup.start()
        assertEquals(1, owner.attempts.size)

        owner.attempts[0](Result.failure(IllegalStateException("camera unavailable")))
        assertEquals(listOf("failed"), owner.states)
        assertEquals(emptyList<String>(), owner.binds)

        owner.startup.start()
        owner.startup.start()
        assertEquals(2, owner.attempts.size)
        owner.attempts[0](Result.success("stale"))
        owner.attempts[1](Result.success("retried"))
        owner.attempts[1](Result.success("duplicate"))
        owner.startup.start()

        assertEquals(2, owner.attempts.size)
        assertEquals(listOf("failed", "ready"), owner.states)
        assertEquals(listOf("retried"), owner.binds)
    }

    @Test
    fun closingDuringRetryDropsItsCallbacksWithoutBlockingTheReopenedCamera() {
        val old = FakeOwner()
        old.startup.start()
        old.attempts[0](Result.failure(IllegalStateException("camera unavailable")))
        old.startup.start()
        old.startup.close()
        old.startup.start()

        val reopened = FakeOwner()
        reopened.startup.start()
        old.attempts[1](Result.success("closed"))
        old.attempts[1](Result.failure(IllegalStateException("late failure")))
        reopened.attempts[0](Result.success("reopened"))

        assertEquals(2, old.attempts.size)
        assertEquals(listOf("failed"), old.states)
        assertEquals(emptyList<String>(), old.binds)
        assertEquals(listOf("reopened"), reopened.binds)
    }

    private class FakeOwner {
        val attempts = mutableListOf<(Result<String>) -> Unit>()
        val states = mutableListOf<String>()
        val binds = mutableListOf<String>()
        val startup = CameraProviderStartup<String>(
            request = { attempts += it },
            onReady = { provider ->
                states += "ready"
                binds += provider
            },
            onFailure = { states += "failed" },
        )
    }
}
