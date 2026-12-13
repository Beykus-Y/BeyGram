package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/**
 * Keeps the message list position across chat info and other short detours. The ViewModel lives as long as the activity,
 * so the unread state of one visit is cleared by [endVisit] when the user leaves the chat.
 */
internal class ChatScrollPositionViewModel : ViewModel() {
    var firstVisibleItemIndex = 0
    var firstVisibleItemScrollOffset = 0
    /** Read boundary of the current visit; the separator is drawn after it. */
    var readBoundaryId by mutableStateOf<Long?>(null)
    /** Set once the opening position of the visit is decided. Until then read marks are held back, so the boundary cannot move. */
    var readBoundaryChecked by mutableStateOf(false)
    var readBoundaryWindowRequested = false
    /** Set when the visit opens on a message from outside the chat (profile media). That message owns the opening position. */
    var focusClaimed = false
    /** Newest message seen by the list scroll, so a message that arrives later is told apart from the first load. */
    var seenNewestId = 0L
    /** Set when the chat hands over to chat info, so leaving the screen for it does not end the visit. */
    var visitContinues = false
    /** Message-based position, kept across visits within [CHAT_SCROLL_ANCHOR_TTL_MS]; index and offset above are the fallback. */
    var anchor: ChatScrollAnchor? = null
    /** Set once the anchor has been applied, or decided not to apply, for the current composition of the list. */
    private var restoredAnchor by mutableStateOf(false)
    var anchorRestored: Boolean
        get() = restoredAnchor
        set(value) {
            restoredAnchor = value
            anchorPagingAllowed = false
            if (!value) anchorPagingAbandoned = false
        }
    /** Granted only by the opening owner, never ahead of a focus, jump or unread separator. */
    var anchorPagingAllowed by mutableStateOf(false)
    /** A bounded automatic search with no confirmed position ends for this visit. */
    var anchorPagingAbandoned by mutableStateOf(false)
    /** Time of the last send started from this device; zero when none is waiting for its message. */
    var localSendAtMs = 0L
    /** True while the reader owns the scroll (active drag or its fling); programmatic scrolls do not set it. */
    var userScrollInProgress = false
    /** List that set [userScrollInProgress]. Transient reader ownership ends with that list, not with this ViewModel. */
    var userScrollOwner: LazyListState? = null
    /** True while a follow-to-bottom scroll started by the arrival effect is running, or was cancelled by a newer arrival. */
    var followingToBottom = false
    /** Row key the running follow scroll is heading to; kept with [followingToBottom] so a burst arrival can recognise the transient layout. */
    var followingToBottomKey: String? = null
    /** List whose arrival follow set [followingToBottom]; a replacement list reusing this ViewModel must not inherit it. */
    var followingToBottomOwner: LazyListState? = null

    fun isFollowingToBottom(state: LazyListState): Boolean =
        followingToBottom && followingToBottomOwner === state

    /** Drops transient markers left by a disposed list; markers owned by [state] itself (a burst on the same list) survive. */
    fun discardTransientScrollFromOtherList(state: LazyListState) {
        if (userScrollOwner != null && userScrollOwner !== state) {
            userScrollInProgress = false
            userScrollOwner = null
        }
        if (followingToBottomOwner != null && followingToBottomOwner !== state) {
            followingToBottom = false
            followingToBottomKey = null
            followingToBottomOwner = null
        }
    }

    /** Clears transient markers only while [state] still owns them, so a late cleanup cannot clear a replacement list's follow. */
    fun clearTransientScrollOwnedBy(state: LazyListState) {
        if (userScrollOwner === state) {
            userScrollInProgress = false
            userScrollOwner = null
        }
        if (followingToBottomOwner === state) {
            followingToBottom = false
            followingToBottomKey = null
            followingToBottomOwner = null
        }
    }

    /** Clears the follow marker owned by [state]; with [key], only that follow instance, never a newer burst follow. */
    fun clearFollowingToBottom(state: LazyListState, key: String? = null) {
        if (followingToBottomOwner != null && followingToBottomOwner !== state) return
        if (key != null && followingToBottomKey != key) return
        followingToBottom = false
        followingToBottomKey = null
        followingToBottomOwner = null
    }

    /** Key of the row that was at the bottom of the list before the last arrival, to tell whether the list was at the bottom. */
    var previousFirstKey: String? = null
    /** Bottom of the last handled timeline, even when its arrival did not move the viewport. */
    var lastArrivalRowKey: String? = null

    fun markLocalSend(nowMs: Long) {
        localSendAtMs = nowMs
    }

    fun localSendPending(nowMs: Long): Boolean =
        localSendAtMs != 0L && nowMs - localSendAtMs in 0..LOCAL_SEND_FOLLOW_WINDOW_MS

    fun consumeLocalSend() {
        localSendAtMs = 0L
    }

    fun endVisit() {
        readBoundaryId = null
        readBoundaryChecked = false
        readBoundaryWindowRequested = false
        focusClaimed = false
        seenNewestId = 0L
        anchorRestored = false
        localSendAtMs = 0L
        userScrollInProgress = false
        userScrollOwner = null
        followingToBottom = false
        followingToBottomKey = null
        followingToBottomOwner = null
        previousFirstKey = null
        lastArrivalRowKey = null
    }
}
