package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ChatMessage

/**
 * Where the chat list was, by message rather than by row index. Row indexes shift when messages arrive or history loads,
 * so the restored position follows the message that was on screen.
 */
internal data class ChatScrollAnchor(
    val key: String,
    val messageId: Long,
    val offset: Int,
    val atBottom: Boolean,
    val savedAtMs: Long
)

internal const val CHAT_SCROLL_ANCHOR_TTL_MS = 30L * 60 * 1000
/** A message sent from this device follows the bottom only within this window after the send started. */
internal const val LOCAL_SEND_FOLLOW_WINDOW_MS = 15_000L

internal fun ChatScrollAnchor.isFresh(nowMs: Long): Boolean = nowMs - savedAtMs in 0..CHAT_SCROLL_ANCHOR_TTL_MS

/**
 * Index in [items] where the anchor should be restored. The list is newest-first, so index 0 is the bottom.
 * Returns null when the anchor is at the bottom (the caller scrolls to 0), when the list is empty, or when the anchor
 * has no message id to fall back on.
 */
internal fun resolveAnchorIndex(items: List<ChatMessageListItem>, anchor: ChatScrollAnchor): Int? {
    if (items.isEmpty() || anchor.atBottom) return null
    val sameKey = items.indexOfFirst { it.key == anchor.key }
    if (sameKey >= 0) return sameKey
    if (anchor.messageId == 0L) return null
    val containing = items.indexOfFirst { item -> item.messages.any { it.id == anchor.messageId } }
    if (containing >= 0) return containing
    // The anchor message is gone: the nearest older row is the first one whose newest real message is older than it.
    val olderNeighbour = items.indexOfFirst { item ->
        val newestRealId = item.messages.filter { it.id > 0L }.maxOfOrNull { it.id }
        newestRealId != null && newestRealId < anchor.messageId
    }
    if (olderNeighbour >= 0) return olderNeighbour
    return items.lastIndex
}

/**
 * Anchor for the measured bottom-most visible row. [firstIndex] and [offset] describe the last layout; the newer
 * [items] snapshot may already have inserted rows before that index. Never pair that offset with a different key.
 * Null when there is no measured row or its key is no longer available.
 */
internal fun chatScrollAnchorOf(
    items: List<ChatMessageListItem>,
    measuredKey: String?,
    firstIndex: Int,
    offset: Int,
    bottomThresholdPx: Int,
    nowMs: Long,
): ChatScrollAnchor? {
    val item = measuredKey?.let { key -> items.firstOrNull { it.key == key } } ?: return null
    return ChatScrollAnchor(
        key = item.key,
        messageId = item.messages.maxOfOrNull { it.id } ?: 0L,
        offset = offset,
        atBottom = firstIndex == 0 && offset <= bottomThresholdPx,
        savedAtMs = nowMs
    )
}

/**
 * The saved message is older than every loaded row, so an older page may still contain it. A missing message inside
 * the loaded id range was deleted; it must fall back to a neighbour instead of paging through the whole history.
 */
internal fun isAnchorOlderThanLoadedWindow(items: List<ChatMessageListItem>, anchor: ChatScrollAnchor): Boolean =
    isAnchorOlderThanLoadedMessages(items.flatMap { it.messages }, anchor)

internal fun isAnchorOlderThanLoadedMessages(messages: List<ChatMessage>, anchor: ChatScrollAnchor): Boolean =
    isAnchorOlderThanLoadedId(oldestLoadedMessageId(messages), anchor)

/** The oldest real loaded id is the page edge: it changes exactly when an older page extends the window. */
internal fun oldestLoadedMessageId(messages: List<ChatMessage>): Long? =
    messages.asSequence().filter { it.id > 0L }.minOfOrNull { it.id }

internal fun isAnchorOlderThanLoadedId(oldestLoadedId: Long?, anchor: ChatScrollAnchor): Boolean =
    !anchor.atBottom && anchor.messageId > 0L && oldestLoadedId != null && anchor.messageId < oldestLoadedId

/** Index 0 can still belong to the layout before a skipped arrival. Accept only a known bottom row. */
internal fun isMeasuredBottomForArrival(
    atBottomPosition: Boolean,
    arrived: Boolean,
    measuredFirstKey: String?,
    previousTimelineBottomKey: String?,
    currentTimelineBottomKey: String?,
): Boolean = atBottomPosition && (!arrived || (measuredFirstKey != null &&
    (measuredFirstKey == previousTimelineBottomKey || measuredFirstKey == currentTimelineBottomKey)))

/**
 * Use the measured row key when lazy layout has already preserved the previous bottom row at a nonzero index.
 * While our own follow animation runs, the measured row is transient: it can still be the row before the follow
 * target, the follow target itself ([followingToBottomKey]), or an earlier burst row that the animation has not
 * passed yet ([inFollowingBottomRegion], computed against the row indexes in the current timeline). A burst arrival
 * that cancels the animation therefore still counts as at the bottom, without accepting an unrelated measured row:
 * a jump target matches none of these while no follow marker survives, and a reader takeover clears the marker.
 */
internal fun wasAtChatBottomForArrival(
    atBottomPosition: Boolean,
    nearBottomOffset: Boolean,
    measuredFirstKey: String?,
    previousBottomKey: String?,
    followingToBottom: Boolean = false,
    followingToBottomKey: String? = null,
    inFollowingBottomRegion: Boolean = false,
): Boolean = atBottomPosition ||
    (measuredFirstKey != null && measuredFirstKey == previousBottomKey && (nearBottomOffset || followingToBottom)) ||
    (followingToBottom && measuredFirstKey != null &&
        (measuredFirstKey == followingToBottomKey || inFollowingBottomRegion))

/**
 * Whether a reader scroll blocks following a new arrival, read synchronously at arrival time. The tracked drag/fling
 * state covers touch drags; any other scroll in progress that is not our own follow animation (an accessibility
 * scroll, a fling the tracker has not seen yet, or a programmatic jump/restore moving the viewport) also blocks it,
 * because the measured position is not settled at the bottom while something else is moving the list.
 */
internal fun readerScrollBlocksFollow(
    userScrollInProgress: Boolean,
    anyScrollInProgress: Boolean,
    followingToBottom: Boolean,
): Boolean = userScrollInProgress || (anyScrollInProgress && !followingToBottom)

/**
 * Reader-owned scrolling: an active drag, or the fling it started, until the list settles. A programmatic scroll
 * (anchor restore, jump, or following a new arrival) never sets it, so an arrival during our own scroll is not
 * mistaken for the reader leaving the bottom. [previous] carries the state across the drag-to-fling handover.
 */
internal fun userScrollInProgressAfter(previous: Boolean, dragging: Boolean, anyScrollInProgress: Boolean): Boolean =
    dragging || (previous && anyScrollInProgress)

/** Decide if a newly arrived newest message should move the list to the bottom. */
internal fun shouldFollowNewest(wasAtBottom: Boolean, userScrolling: Boolean, newestOutgoing: Boolean, localSendPending: Boolean, hasNewerMessages: Boolean): Boolean =
    !hasNewerMessages && ((newestOutgoing && localSendPending) || (wasAtBottom && !userScrolling))

/**
 * A skipped arrival only carries a bottom marker when the new bottom itself was measured.
 * Keeping the previous row after user scrolling would make the next arrival pull the reader back down.
 */
internal fun chatBottomKeyAfterArrival(
    followed: Boolean,
    atBottomPosition: Boolean,
    measuredFirstKey: String?,
    newestRowKey: String?,
): String? = newestRowKey.takeIf { followed || (atBottomPosition && measuredFirstKey == newestRowKey) }

/** Scroll and paging must agree on the repository's raw oldest ID, even when a row is filtered out. */
internal fun mayLoadSavedAnchor(
    rawEdge: Long?,
    anchor: ChatScrollAnchor,
    hasOlder: Boolean,
    hasError: Boolean,
): Boolean = hasOlder && !hasError && isAnchorOlderThanLoadedId(rawEdge, anchor)

internal fun savedAnchorRequestEdge(
    rawEdge: Long?,
    anchor: ChatScrollAnchor,
    isLoading: Boolean,
    hasOlder: Boolean,
    hasError: Boolean,
): Long? = rawEdge?.takeIf { !isLoading && mayLoadSavedAnchor(it, anchor, hasOlder, hasError) }

internal sealed interface SavedAnchorOpening {
    data object RequestOlder : SavedAnchorOpening
    data object AwaitCurrentLoad : SavedAnchorOpening
    data class Scroll(val index: Int, val offset: Int) : SavedAnchorOpening
}

internal fun savedAnchorOpening(
    items: List<ChatMessageListItem>,
    anchor: ChatScrollAnchor,
    rawEdge: Long?,
    isLoading: Boolean,
    hasOlder: Boolean,
    hasError: Boolean,
    abandoned: Boolean,
): SavedAnchorOpening {
    if (anchor.atBottom) return SavedAnchorOpening.Scroll(0, 0)
    val found = items.any { item ->
        item.key == anchor.key || (anchor.messageId > 0L && item.messages.any { it.id == anchor.messageId })
    }
    val searching = !found && mayLoadSavedAnchor(rawEdge, anchor, hasOlder, hasError)
    if (searching && !abandoned) return SavedAnchorOpening.RequestOlder
    if (!found && isLoading && !abandoned && !hasError && hasOlder) {
        return SavedAnchorOpening.AwaitCurrentLoad
    }
    val index = if (searching) null else resolveAnchorIndex(items, anchor)
    return if (index == null) SavedAnchorOpening.Scroll(0, 0)
    else SavedAnchorOpening.Scroll(index, anchor.offset)
}

/** A deleted edge or duplicate page does not constitute progress towards an older anchor. */
internal class SavedAnchorPageBudget(private val limit: Int = 8) {
    var requests: Int = 0
        private set
    private var lastRequestedEdge: Long? = null

    fun request(edge: Long): Boolean {
        if (requests >= limit || lastRequestedEdge?.let { edge >= it } == true) return false
        lastRequestedEdge = edge
        ++requests
        return true
    }
}
