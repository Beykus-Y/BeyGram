package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ChatMessage
import org.junit.Assert.*
import org.junit.Test

class SavedAnchorOpeningTest {
    private val saved = ChatScrollAnchor("message:80", 80L, 17, false, 1_000L)
    private fun rows(ids: LongProgression) = ids.map { id ->
        ChatMessageListItem("message:$id", listOf(ChatMessage(id, 71L, "fixture", "12:00", false)))
    }
    private fun decision(
        rows: List<ChatMessageListItem>,
        edge: Long = rows.last().messages.single().id,
        loading: Boolean = false,
        older: Boolean = true,
        error: Boolean = false,
        abandoned: Boolean = false,
    ) = savedAnchorOpening(rows, saved, edge, loading, older, error, abandoned)

    @Test fun pageTransitionsKeepNewestFirstUntilExactAnchorAndOffsetAreAvailable() {
        val budget = SavedAnchorPageBudget()
        val latest = rows(200L downTo 121L)
        assertEquals(SavedAnchorOpening.RequestOlder, decision(latest))
        val firstEdge = requireNotNull(savedAnchorRequestEdge(121, saved, false, true, false))
        assertTrue(budget.request(firstEdge))
        assertEquals(SavedAnchorOpening.RequestOlder, decision(latest, loading = true))
        assertNull(savedAnchorRequestEdge(121, saved, true, true, false))
        val onePage = latest + rows(120L downTo 81L)
        assertEquals(SavedAnchorOpening.RequestOlder, decision(onePage))
        val nextEdge = requireNotNull(savedAnchorRequestEdge(81, saved, false, true, false))
        assertTrue(budget.request(nextEdge))
        val twoPages = onePage + rows(80L downTo 41L)
        val result = decision(twoPages)
        assertEquals(SavedAnchorOpening.Scroll(120, 17), result)
        assertEquals("message:80", twoPages[(result as SavedAnchorOpening.Scroll).index].key)
        assertEquals("message:200", twoPages.first().key)
        assertNull(savedAnchorRequestEdge(41, saved, false, true, false))
        assertEquals(2, budget.requests)
    }

    @Test fun unchangedEdgeOrDeletionCannotRestartPaging() {
        val budget = SavedAnchorPageBudget()
        val latest = rows(200L downTo 121L)
        assertEquals(SavedAnchorOpening.RequestOlder, decision(latest))
        assertTrue(budget.request(121))
        assertFalse(budget.request(121))
        assertFalse(budget.request(122))
        assertEquals(SavedAnchorOpening.Scroll(0, 0), decision(latest, abandoned = true))
        assertEquals(1, budget.requests)
    }

    @Test fun terminalHistorySettlesWithoutAnItemsOrLoadingChange() {
        val latest = rows(200L downTo 121L)
        assertEquals(SavedAnchorOpening.RequestOlder, decision(latest))
        val fallback = SavedAnchorOpening.Scroll(latest.lastIndex, 17)
        assertEquals(fallback, decision(latest, older = false))
        assertEquals(fallback, decision(latest, error = true))
        assertNull(savedAnchorRequestEdge(121, saved, false, false, false))
        assertNull(savedAnchorRequestEdge(121, saved, false, true, true))
    }

    @Test fun finitePageBudgetStopsEvenIfTheOlderEdgeKeepsProgressing() {
        val budget = SavedAnchorPageBudget()
        (121L downTo 114L).forEach { assertTrue(budget.request(it)) }
        assertFalse(budget.request(113))
        assertEquals(8, budget.requests)
    }
}
