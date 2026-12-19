package com.beykus.beygram.ui.screens.contacts

import com.beykus.beygram.domain.model.ContactPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsScreenStateTest {
    @Test
    fun firstSuccessfulEmptyListIsARealSnapshotAndHasTheSameFreshnessAsRows() {
        val state = ContactsScreenState()
        assertFalse(state.hasSnapshot)
        val first = checkNotNull(state.beginRefresh(nowMs = 100L))
        state.accept(first, emptyList(), nowMs = 200L)
        assertTrue(state.finishRefresh(first))
        assertTrue(state.hasSnapshot)
        assertTrue(state.contacts.isEmpty())
        assertNull(state.beginRefresh(nowMs = 200L + CONTACTS_FRESH_FOR_MS - 1))
        assertNotNull(state.beginRefresh(nowMs = 200L + CONTACTS_FRESH_FOR_MS))
    }

    @Test
    fun staleRevalidationAndFailureKeepTheLastSnapshotWithoutMarkingItFresh() {
        val state = ContactsScreenState()
        seed(state)
        val now = 200L + CONTACTS_FRESH_FOR_MS
        val stale = checkNotNull(state.beginRefresh(now))
        assertEquals(listOf(contact), state.contacts)
        assertNull(state.beginRefresh(now))
        assertTrue(state.finishRefresh(stale)) // No accepted result after failure or cancellation.
        assertEquals(listOf(contact), state.contacts)
        assertNotNull(state.beginRefresh(now))
    }

    @Test
    fun mutationForcesRefreshAndSupersedesAnOlderResponse() {
        val state = ContactsScreenState()
        seed(state)
        val background = checkNotNull(state.beginRefresh(200L + CONTACTS_FRESH_FOR_MS))
        state.removeCached(contact.userId)
        val explicit = checkNotNull(state.beginRefresh(200L + CONTACTS_FRESH_FOR_MS, force = true))
        state.accept(background, listOf(contact), nowMs = 400L)
        assertFalse(state.finishRefresh(background))
        assertTrue(state.hasSnapshot)
        assertTrue(state.contacts.isEmpty())
        assertTrue(state.finishRefresh(explicit))
        assertNotNull(state.beginRefresh(401L))
    }

    @Test
    fun cancelledFirstLoadLeavesNoSnapshotAndNextVisitCanRetry() {
        val state = ContactsScreenState()
        val cancelled = checkNotNull(state.beginRefresh(100L))
        assertTrue(state.finishRefresh(cancelled))
        assertFalse(state.hasSnapshot)
        val retry = checkNotNull(state.beginRefresh(101L))
        state.accept(cancelled, emptyList(), nowMs = 105L)
        assertFalse(state.hasSnapshot)
        state.accept(retry, listOf(contact), nowMs = 106L)
        assertTrue(state.finishRefresh(retry))
        assertEquals(listOf(contact), state.contacts)
    }

    @Test
    fun distinctOwnerStateNeverInheritsAnotherSnapshot() {
        val previous = ContactsScreenState()
        seed(previous)
        val next = ContactsScreenState()
        assertFalse(next.hasSnapshot)
        assertTrue(next.contacts.isEmpty())
        assertNotNull(next.beginRefresh(201L))
    }

    private fun seed(state: ContactsScreenState) {
        val first = checkNotNull(state.beginRefresh(100L))
        state.accept(first, listOf(contact), nowMs = 200L)
        assertTrue(state.finishRefresh(first))
    }

    private companion object {
        val contact = ContactPreview(
            userId = 1L, title = "Fixture person", subtitle = "", photo = null, avatarColorArgb = 0xFF42517EL,
        )
    }
}
