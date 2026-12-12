package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScrollAnchorTest {
    private fun message(id: Long, outgoing: Boolean = false) = ChatMessage(id = id, chatId = 1L, text = "", time = "", isOutgoing = outgoing)
    private fun row(id: Long) = ChatMessageListItem("message:$id", listOf(message(id)))
    private fun anchor(key: String, messageId: Long, offset: Int = 0, atBottom: Boolean = false, savedAtMs: Long = 1_000L) =
        ChatScrollAnchor(key, messageId, offset, atBottom, savedAtMs)

    // Newest first: index 0 is the bottom.
    private val items = listOf(row(50), row(40), row(30), row(20))

    @Test fun sameKeyWinsOverMessageId() {
        assertEquals(2, resolveAnchorIndex(items, anchor("message:30", 30)))
    }

    @Test fun goneKeyResolvesToItemContainingMessageId() {
        val album = ChatMessageListItem("album:9", listOf(message(35), message(36)), 9L)
        val list = listOf(row(50), album, row(20))
        assertEquals(1, resolveAnchorIndex(list, anchor("message:36", 36)))
    }

    @Test fun deletedAnchorFallsBackToNearestOlderNeighbour() {
        // Message 35 was deleted: the nearest older row is message 30, at index 2.
        assertEquals(2, resolveAnchorIndex(items, anchor("message:35", 35)))
    }

    @Test fun nothingOlderFallsBackToLastIndex() {
        // Anchor 5 is older than every row, so the oldest row is the closest one.
        assertEquals(items.lastIndex, resolveAnchorIndex(items, anchor("message:5", 5)))
    }

    @Test fun atBottomAnchorReturnsNull() {
        assertNull(resolveAnchorIndex(items, anchor("message:50", 50, atBottom = true)))
    }

    @Test fun emptyItemsReturnNull() {
        assertNull(resolveAnchorIndex(emptyList(), anchor("message:50", 50)))
    }

    @Test fun keyWithoutMessageIdReturnsNullInsteadOfOldest() {
        val separatorAnchor = anchor(UNREAD_SEPARATOR_KEY, 0L)
        assertNull(resolveAnchorIndex(items, separatorAnchor))
    }

    @Test fun pendingRowsWithNegativeIdsAreNotTakenAsOlderNeighbours() {
        val pending = ChatMessageListItem("pending-text:1", listOf(message(-1)))
        val list = listOf(pending, row(40), row(30))
        assertEquals(2, resolveAnchorIndex(list, anchor("message:35", 35)))
    }

    @Test fun freshnessBoundaries() {
        val saved = anchor("message:1", 1, savedAtMs = 1_000L)
        assertTrue(saved.isFresh(1_000L))
        assertTrue(saved.isFresh(1_000L + CHAT_SCROLL_ANCHOR_TTL_MS))
        assertFalse(saved.isFresh(1_000L + CHAT_SCROLL_ANCHOR_TTL_MS + 1))
        // A clock that moved backwards is not trusted.
        assertFalse(saved.isFresh(999L))
    }

    @Test fun anchorOfFirstRowAtBottomThreshold() {
        val atEdge = chatScrollAnchorOf(items, "message:50", 0, 48, bottomThresholdPx = 48, nowMs = 7L)
        assertTrue(atEdge!!.atBottom)
        assertEquals("message:50", atEdge.key)
        assertEquals(50L, atEdge.messageId)
        assertEquals(7L, atEdge.savedAtMs)

        assertFalse(chatScrollAnchorOf(items, "message:50", 0, 49, bottomThresholdPx = 48, nowMs = 7L)!!.atBottom)
        assertFalse(chatScrollAnchorOf(items, "message:40", 1, 0, bottomThresholdPx = 48, nowMs = 7L)!!.atBottom)
    }

    @Test fun anchorOfAlbumUsesNewestMemberId() {
        val album = ChatMessageListItem("album:9", listOf(message(35), message(36)), 9L)
        val anchor = chatScrollAnchorOf(listOf(album), album.key, 0, 120, bottomThresholdPx = 48, nowMs = 0L)!!
        assertEquals(36L, anchor.messageId)
        assertFalse(anchor.atBottom)
    }

    @Test fun anchorOfMissingRowIsNull() {
        assertNull(chatScrollAnchorOf(emptyList(), "message:50", 0, 0, bottomThresholdPx = 48, nowMs = 0L))
        assertNull(chatScrollAnchorOf(items, null, 9, 0, bottomThresholdPx = 48, nowMs = 0L))
    }

    @Test fun missingAnchorOlderThanTheLoadedWindowWaitsForTheNextPage() {
        // The visit was left at message 10, but the latest window starts at message 20. A neighbour must not settle it.
        val anchor = anchor("message:10", 10)
        assertTrue(isAnchorOlderThanLoadedWindow(items, anchor))

        val olderPage = listOf(row(19), row(10)) + items
        assertFalse(isAnchorOlderThanLoadedWindow(olderPage, anchor))
        assertEquals(1, resolveAnchorIndex(olderPage, anchor))
    }

    @Test fun missingAnchorInsideOrNewerThanTheWindowFallsBack() {
        // A deleted message inside the loaded range, a newer anchor and a separator have no older page to load.
        assertFalse(isAnchorOlderThanLoadedWindow(items, anchor("message:30", 30)))
        assertFalse(isAnchorOlderThanLoadedWindow(items, anchor("message:60", 60)))
        assertFalse(isAnchorOlderThanLoadedWindow(items, anchor(UNREAD_SEPARATOR_KEY, 0L)))
        assertFalse(isAnchorOlderThanLoadedWindow(items, anchor("pending-text:-1", -1L)))
        assertFalse(isAnchorOlderThanLoadedWindow(items, anchor("message:10", 10L, atBottom = true)))
        assertFalse(isAnchorOlderThanLoadedWindow(emptyList(), anchor("message:10", 10)))
    }

    @Test fun receivedMessageBetweenLayoutAndLeavingRestoresTheMeasuredMessage() {
        // The last layout still has message 30 at index 2; state already includes two incoming rows at the tail.
        val nextSnapshot = listOf(row(70), row(60)) + items
        val saved = chatScrollAnchorOf(
            nextSnapshot, measuredKey = items[2].key, firstIndex = 2,
            offset = 19, bottomThresholdPx = 48, nowMs = 7L,
        )!!
        assertEquals("message:30", saved.key)
        assertEquals(30L, saved.messageId)
        assertEquals(19, saved.offset)
        assertFalse(saved.atBottom)
        assertEquals(4, resolveAnchorIndex(nextSnapshot, saved))
    }

    @Test fun missingMeasuredKeyIsNotReplacedByTheRowAtItsOldIndex() {
        assertNull(chatScrollAnchorOf(items, "message:999", 2, 19, bottomThresholdPx = 48, nowMs = 7L))
    }

    @Test fun incomingBurstFollowsMeasuredPreviousBottomDespiteAnotherInsertion() {
        val previousBottom = row(50)
        val measured = listOf(row(60), previousBottom, row(40))
        val nextSnapshot = listOf(row(70)) + measured
        val visibleIndex = 1

        // This is the row the old implementation tested, even though layout still shows message 50.
        assertFalse(nextSnapshot[visibleIndex].key == previousBottom.key)
        val wasAtBottom = wasAtChatBottomForArrival(false, true, measured[visibleIndex].key, previousBottom.key)
        assertTrue(shouldFollowNewest(wasAtBottom, userScrolling = false, newestOutgoing = false,
            localSendPending = false, hasNewerMessages = false))
    }

    @Test fun nextIncomingDoesNotFollowTheBottomThatWasSkippedWhileScrolling() {
        val original = row(50)
        val skipped = row(60)
        val stillVisible = original.key // Layout has preserved it at index 1.
        val wasAtBottom = wasAtChatBottomForArrival(false, true, stillVisible, original.key)
        assertTrue(wasAtBottom)
        val followed = shouldFollowNewest(wasAtBottom, userScrolling = true, newestOutgoing = false,
            localSendPending = false, hasNewerMessages = false)
        assertFalse(followed)
        val carry = chatBottomKeyAfterArrival(followed, false, stillVisible, skipped.key)
        val next = row(70)
        // C can run before or after the lazy list has applied B. Neither stale index should qualify.
        for (staleIndexZero in listOf(false, true)) {
            val measuredBottom = isMeasuredBottomForArrival(staleIndexZero, true, stillVisible, skipped.key, next.key)
            val nextWasAtBottom = wasAtChatBottomForArrival(measuredBottom, true, stillVisible, carry)
            assertFalse(shouldFollowNewest(nextWasAtBottom, userScrolling = false, newestOutgoing = false,
                localSendPending = false, hasNewerMessages = false))
        }
        // Even before remeasure we must not save the new row as if it were already measured.
        assertNull(chatBottomKeyAfterArrival(followed, true, original.key, skipped.key))
    }

    @Test fun measuredReturnToBottomResumesFollowAcrossTwoIncomingRows() {
        val returned = row(60)
        val first = row(70)
        val measuredBottom = isMeasuredBottomForArrival(true, true, returned.key, returned.key, first.key)
        val wasAtBottom = wasAtChatBottomForArrival(measuredBottom, true, returned.key, null)
        val followedFirst = shouldFollowNewest(wasAtBottom, userScrolling = false, newestOutgoing = false,
            localSendPending = false, hasNewerMessages = false)
        assertTrue(followedFirst)
        // The first follow advanced the marker; the next remeasure keeps that row visible as another arrives.
        val afterFirst = chatBottomKeyAfterArrival(followedFirst, false, returned.key, first.key)
        val secondWasAtBottom = wasAtChatBottomForArrival(false, true, first.key, afterFirst)
        assertTrue(shouldFollowNewest(secondWasAtBottom, userScrolling = false, newestOutgoing = false,
            localSendPending = false, hasNewerMessages = false))
    }

    @Test fun unmeasuredOrScrolledPastPreviousBottomDoesNotMatch() {
        assertFalse(wasAtChatBottomForArrival(false, true, null, "message:50"))
        assertFalse(wasAtChatBottomForArrival(false, true, "message:40", "message:50"))
        assertFalse(wasAtChatBottomForArrival(false, false, "message:50", "message:50"))
    }

    @Test fun programmaticScrollIsNotReaderScroll() {
        // A scroll in progress with no drag behind it is ours (restore, jump, or a follow animation).
        assertFalse(userScrollInProgressAfter(previous = false, dragging = false, anyScrollInProgress = true))
        assertFalse(userScrollInProgressAfter(previous = false, dragging = false, anyScrollInProgress = false))
    }

    @Test fun dragAndItsFlingStayReaderScrollUntilTheListSettles() {
        assertTrue(userScrollInProgressAfter(previous = false, dragging = true, anyScrollInProgress = false))
        assertTrue(userScrollInProgressAfter(previous = false, dragging = true, anyScrollInProgress = true))
        // Finger released, momentum still running: still the reader's scroll.
        assertTrue(userScrollInProgressAfter(previous = true, dragging = false, anyScrollInProgress = true))
        assertFalse(userScrollInProgressAfter(previous = true, dragging = false, anyScrollInProgress = false))
    }

    @Test fun burstArrivalDuringOwnFollowAnimationKeepsTheBottom() {
        // The first burst message was followed, so its row is the bottom marker. Mid-animation that row is first
        // visible with the remaining animation distance as its offset, which is not a reader scrolling past it.
        val wasAtBottom = wasAtChatBottomForArrival(
            atBottomPosition = false, nearBottomOffset = false,
            measuredFirstKey = "message:60", previousBottomKey = "message:60", followingToBottom = true,
        )
        assertTrue(wasAtBottom)
        assertTrue(shouldFollowNewest(wasAtBottom, userScrollInProgressAfter(false, false, true),
            newestOutgoing = false, localSendPending = false, hasNewerMessages = false))
        // Without our animation in flight the same layout is a reader who scrolled past the old bottom.
        assertFalse(wasAtChatBottomForArrival(false, false, "message:60", "message:60"))
        // A different first row (a jump target) never counts as the bottom, animated follow or not.
        assertFalse(wasAtChatBottomForArrival(false, false, "message:40", "message:60", followingToBottom = true))
        assertFalse(wasAtChatBottomForArrival(false, true, null, "message:60", followingToBottom = true))
    }

    @Test fun burstArrivalMatchesTheFollowTargetRowMidAnimation() {
        // The previous bottom marker still names the row before the burst (the follow updates it only when the
        // animation completes), but the measured row is already the row being followed to.
        val wasAtBottom = wasAtChatBottomForArrival(
            atBottomPosition = false, nearBottomOffset = false,
            measuredFirstKey = "message:201", previousBottomKey = "message:200",
            followingToBottom = true, followingToBottomKey = "message:201",
        )
        assertTrue(wasAtBottom)
        assertTrue(shouldFollowNewest(wasAtBottom, readerScrollBlocksFollow(false, true, true),
            newestOutgoing = false, localSendPending = false, hasNewerMessages = false))
        // The same layout with no follow in flight is a reader who scrolled past the old bottom.
        assertFalse(wasAtChatBottomForArrival(false, false, "message:201", "message:200", followingToBottomKey = "message:201"))
    }

    @Test fun burstChainMatchesAnyRowInTheFollowingBottomRegion() {
        // Third burst row arrives while the second follow is still running: the measured row can be the first burst
        // row, which is neither the previous bottom marker nor the current follow target.
        assertTrue(wasAtChatBottomForArrival(
            atBottomPosition = false, nearBottomOffset = false,
            measuredFirstKey = "message:201", previousBottomKey = "message:200",
            followingToBottom = true, followingToBottomKey = "message:202", inFollowingBottomRegion = true,
        ))
        // Outside the following region, an unrelated measured row (a jump target) never counts as the bottom.
        assertFalse(wasAtChatBottomForArrival(
            atBottomPosition = false, nearBottomOffset = false,
            measuredFirstKey = "message:201", previousBottomKey = "message:200",
            followingToBottom = true, followingToBottomKey = "message:202", inFollowingBottomRegion = false,
        ))
    }

    @Test fun readerScrollBlocksFollowUnlessItIsOurOwnFollowAnimation() {
        // Tracked reader drag/fling.
        assertTrue(readerScrollBlocksFollow(userScrollInProgress = true, anyScrollInProgress = false, followingToBottom = false))
        // An accessibility scroll or other non-follow scroll in progress when the arrival lands.
        assertTrue(readerScrollBlocksFollow(userScrollInProgress = false, anyScrollInProgress = true, followingToBottom = false))
        // Our own follow animation still running: a burst arrival must not be read as the reader leaving.
        assertFalse(readerScrollBlocksFollow(userScrollInProgress = false, anyScrollInProgress = true, followingToBottom = true))
        assertFalse(readerScrollBlocksFollow(userScrollInProgress = false, anyScrollInProgress = false, followingToBottom = false))
    }

    @Test fun incomingWhileReadingHistoryDoesNotFollow() {
        assertFalse(shouldFollowNewest(wasAtBottom = false, userScrolling = false, newestOutgoing = false, localSendPending = false, hasNewerMessages = false))
    }

    @Test fun outgoingFromAnotherDeviceWhileReadingHistoryDoesNotFollow() {
        assertFalse(shouldFollowNewest(wasAtBottom = false, userScrolling = false, newestOutgoing = true, localSendPending = false, hasNewerMessages = false))
    }

    @Test fun localSendFollowsEvenWhenReadingHistory() {
        assertTrue(shouldFollowNewest(wasAtBottom = false, userScrolling = false, newestOutgoing = true, localSendPending = true, hasNewerMessages = false))
    }

    @Test fun incomingAtBottomFollows() {
        assertTrue(shouldFollowNewest(wasAtBottom = true, userScrolling = false, newestOutgoing = false, localSendPending = false, hasNewerMessages = false))
    }

    @Test fun atBottomButUserScrollingDoesNotFollow() {
        assertFalse(shouldFollowNewest(wasAtBottom = true, userScrolling = true, newestOutgoing = false, localSendPending = false, hasNewerMessages = false))
    }

    @Test fun newerMessagesNeverFollow() {
        assertFalse(shouldFollowNewest(wasAtBottom = true, userScrolling = false, newestOutgoing = true, localSendPending = true, hasNewerMessages = true))
    }
}
