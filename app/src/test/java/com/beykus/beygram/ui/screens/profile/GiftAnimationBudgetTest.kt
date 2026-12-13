package com.beykus.beygram.ui.screens.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GiftAnimationBudgetTest {
    @Test
    fun budgetEnforcesMaxActiveLimitAndAllowsReacquireAfterRelease() {
        val budget = GiftAnimationBudget(maxActive = 2)
        val a = Any()
        val b = Any()
        val c = Any()

        assertTrue(budget.request(a))
        assertTrue(budget.request(b))
        assertFalse(budget.request(c))
        assertEquals(2, budget.activeCount)
        assertTrue(budget.isActive(a))
        assertFalse(budget.isActive(c))

        // Re-requesting an already active key is idempotent and does not consume a new slot.
        assertTrue(budget.request(a))
        assertEquals(2, budget.activeCount)

        // Releasing frees a slot for the key that was already waiting.
        budget.release(a)
        assertFalse(budget.isActive(a))
        assertTrue(budget.isActive(c))
        assertEquals(2, budget.activeCount)
    }

    @Test
    fun waitingGiftsArePromotedInRequestOrderWhenSlotsFreeUp() {
        val budget = GiftAnimationBudget(maxActive = 2)
        val a = Any()
        val b = Any()
        val c = Any()
        val d = Any()

        assertTrue(budget.request(a))
        assertTrue(budget.request(b))
        assertFalse(budget.request(c))
        assertFalse(budget.request(d))

        budget.release(a)
        assertTrue(budget.isActive(c))
        assertFalse(budget.isActive(d))

        budget.release(b)
        assertTrue(budget.isActive(d))
        assertEquals(2, budget.activeCount)
    }

    @Test
    fun releasingAWaitingKeyDoesNotPromoteItOrConsumeASlot() {
        val budget = GiftAnimationBudget(maxActive = 1)
        val a = Any()
        val b = Any()
        val c = Any()

        assertTrue(budget.request(a))
        assertFalse(budget.request(b))
        assertFalse(budget.request(c))

        budget.release(b)
        assertFalse(budget.isActive(b))
        assertEquals(1, budget.activeCount)
        assertTrue(budget.isActive(a))

        budget.release(a)
        assertTrue(budget.isActive(c))
        assertFalse(budget.isActive(a))
    }
}
