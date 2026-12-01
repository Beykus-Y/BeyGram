package com.beykus.beygram.data.media.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class CameraSessionOwnerTest {
    @Test
    fun replacingABindingReleasesOnlyTheOwnedBindingAndInvalidatesItsCallbacks() {
        val events = mutableListOf<String>()
        val owner = CameraSessionOwner()
        owner.bind(unbind = { events += "close photo" }) { events += "bind photo" }
        val photoGeneration = owner.generation

        owner.bind(unbind = { events += "close video" }) { events += "bind video" }
        assertNotEquals(photoGeneration, owner.generation)
        owner.close()
        owner.close()

        assertEquals(listOf("bind photo", "close photo", "bind video", "close video"), events)
    }

    @Test
    fun bindFailureCleansUpAndPreservesTheCause() {
        val owner = CameraSessionOwner()
        val failure = IllegalArgumentException("unsupported")
        val cleanup = IllegalStateException("busy")
        var releaseAttempts = 0
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            owner.bind(unbind = {
                releaseAttempts++
                if (releaseAttempts == 1) throw cleanup
            }) { throw failure }
        }

        assertSame(failure, thrown)
        assertSame(cleanup, thrown.suppressed.single())
        assertEquals(42, owner.bind(unbind = {}) { 42 })
        assertEquals(2, releaseAttempts)
    }
}
