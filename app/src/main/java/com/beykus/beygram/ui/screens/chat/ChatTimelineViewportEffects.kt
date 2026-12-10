package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.beykus.beygram.domain.model.ChatHistory
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.motion.scrollToItemRespectingMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val MAX_ANCHOR_RESTORE_PAGE_REQUESTS = 8
private const val ANCHOR_RESTORE_SEARCH_TIMEOUT_MS = 12_000L

/**
 * [anchorEdge] changes with every older page while the saved anchor is still below the loaded window. A plain boolean
 * would stay `true` after such a page and `distinctUntilChanged` would stop the next request.
 */
private data class OlderHistoryLoadRequest(val shouldLoad: Boolean, val anchorEdge: Long?)

@Composable
internal fun ChatOlderHistoryEffect(
    conversation: ConversationRepository,
    chatId: Long,
    forumTopicId: Long,
    listState: LazyListState,
    scrollPosition: ChatScrollPositionViewModel,
    history: ChatHistory,
    rowCount: Int
) {
    // LaunchedEffect lives across recompositions; rememberUpdatedState keeps the collector on fresh history/row counts.
    val autoLoadHistory by rememberUpdatedState(history)
    val autoLoadRowCount by rememberUpdatedState(rowCount)
    val rawEdge by rememberUpdatedState(remember(history.messages) { oldestLoadedMessageId(history.messages) })
    // Reverse LazyColumn: larger visible indexes are OLDER messages. Prefetch when the user approaches
    // the loaded edge, but wait for the unread/focused opening to settle, and stop on errors until retry.
    // beginLoad() in the repository also prevents duplicate in-flight requests.
    LaunchedEffect(chatId, forumTopicId, conversation, listState, scrollPosition) {
        var anchorRequests = 0
        var lastRequestedEdge: Long? = null
        snapshotFlow {
            val pendingAnchor = scrollPosition.anchor
            val anchorOwnsOpening = scrollPosition.anchorPagingAllowed && !scrollPosition.anchorRestored
            val edge = rawEdge?.takeIf {
                anchorOwnsOpening && !scrollPosition.anchorPagingAbandoned && pendingAnchor != null &&
                    pendingAnchor.isFresh(System.currentTimeMillis()) && autoLoadHistory.hasOlderMessages &&
                    !autoLoadHistory.isLoading && autoLoadHistory.error == null &&
                    isAnchorOlderThanLoadedId(it, pendingAnchor)
            }
            OlderHistoryLoadRequest(
                shouldLoad = edge != null || (!anchorOwnsOpening && shouldAutoLoadOlderMessages(
                    lastVisibleItemIndex = listState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1,
                    loadedItemCount = autoLoadRowCount,
                    hasOlderMessages = autoLoadHistory.hasOlderMessages,
                    isLoading = autoLoadHistory.isLoading,
                    hasError = autoLoadHistory.error != null,
                    // Don't turn a bounded opening fallback into another automatic request.
                    openingSettled = scrollPosition.readBoundaryChecked &&
                        (!scrollPosition.anchorPagingAbandoned || listState.firstVisibleItemIndex > 0)
                )),
                anchorEdge = edge,
            )
        }.distinctUntilChanged().collect { request ->
            if (!request.shouldLoad) return@collect
            val edge = request.anchorEdge
            if (edge != null) {
                if (anchorRequests >= MAX_ANCHOR_RESTORE_PAGE_REQUESTS || edge == lastRequestedEdge) {
                    scrollPosition.anchorPagingAbandoned = true
                    return@collect
                }
                if (anchorRequests == 0) launch {
                    // A fast no-progress response can conflate the loading toggle; don't wait indefinitely for it.
                    delay(ANCHOR_RESTORE_SEARCH_TIMEOUT_MS)
                    if (scrollPosition.anchorPagingAllowed && !scrollPosition.anchorRestored) {
                        scrollPosition.anchorPagingAbandoned = true
                    }
                }
                anchorRequests++
                lastRequestedEdge = edge
            }
            if (forumTopicId > 0L) conversation.loadOlderForumTopicMessages(chatId, forumTopicId)
            else conversation.loadOlderMessages(chatId)
        }
    }
}

@Composable
internal fun ChatTimelineOpeningEffects(
    listState: LazyListState,
    scrollPosition: ChatScrollPositionViewModel,
    items: List<ChatMessageListItem>,
    history: ChatHistory,
    newest: ChatMessage?,
    unreadCount: Int,
    focusMessageId: Long,
    hasPendingJump: () -> Boolean,
    pendingRecording: String?,
    bottomThresholdPx: Int,
    listScrollInstant: State<Boolean>
) {
    // Появление кружка в ленте прокручивает к низу, как и исходящее сообщение.
    LaunchedEffect(listState, scrollPosition, pendingRecording) {
        if (pendingRecording != null) listState.scrollToItemRespectingMotion(0, motionInstant = listScrollInstant)
    }
    // Restores the position saved when the chat was left. Another opening owns the position while a jump, a focused message
    // or the unread separator is pending: a restore that ran after the separator was placed would move it.
    val rawEdge = remember(history.messages) { oldestLoadedMessageId(history.messages) }
    val pendingJump = hasPendingJump()
    val unreadOpening = !scrollPosition.readBoundaryChecked && unreadCount > 0
    val abandoned = scrollPosition.anchorPagingAbandoned
    LaunchedEffect(
        listState, scrollPosition, items, rawEdge, history.isLoading, history.hasOlderMessages, history.error,
        focusMessageId, pendingJump, unreadOpening, abandoned,
    ) {
        if (scrollPosition.anchorRestored || items.isEmpty()) return@LaunchedEffect
        val anchor = scrollPosition.anchor
        if (focusMessageId != 0L || scrollPosition.focusClaimed || pendingJump || unreadOpening ||
            anchor == null || !anchor.isFresh(System.currentTimeMillis())) {
            scrollPosition.anchorRestored = true
            return@LaunchedEffect
        }
        if (anchor.atBottom) {
            listState.scrollToItem(0)
            scrollPosition.anchorRestored = true
            return@LaunchedEffect
        }
        val found = items.any { item ->
            item.key == anchor.key || (anchor.messageId > 0L && item.messages.any { it.id == anchor.messageId })
        }
        // Use the same raw edge as the pager; some raw messages have no visible row.
        val mayStillBeOlder = !found && isAnchorOlderThanLoadedId(rawEdge, anchor) &&
            history.hasOlderMessages && history.error == null
        if (mayStillBeOlder && !abandoned) {
            scrollPosition.anchorPagingAllowed = true
            return@LaunchedEffect
        }
        scrollPosition.anchorPagingAllowed = false
        if (!found && history.isLoading && !abandoned) return@LaunchedEffect
        // At the automatic search limit, avoid landing at the prefetch edge. Deleted, exhausted
        // or failed history retains the existing neighbour fallback.
        val index = if (mayStillBeOlder) null else resolveAnchorIndex(items, anchor)
        if (index == null) listState.scrollToItem(0) else listState.scrollToItem(index, anchor.offset)
        scrollPosition.anchorRestored = true
    }
    LaunchedEffect(listState, scrollPosition, newest?.id) {
        // A message sent while the chat opens drops the boundary: the list goes to the bottom and the boundary is not placed.
        val arrived = scrollPosition.seenNewestId != 0L && newest != null && newest.id != scrollPosition.seenNewestId
        scrollPosition.seenNewestId = newest?.id ?: 0L
        val newestRowKey = items.firstOrNull()?.key
        val previousTimelineBottomKey = scrollPosition.lastArrivalRowKey
        scrollPosition.lastArrivalRowKey = newestRowKey
        // The opening position belongs to the restore effect above until it has finished: following here would undo it.
        if (!arrived && !scrollPosition.anchorRestored) return@LaunchedEffect
        val now = System.currentTimeMillis()
        val localSend = scrollPosition.localSendPending(now)
        if (unreadCount > 0 && !scrollPosition.readBoundaryChecked) {
            if (arrived && newest?.isOutgoing == true && localSend) scrollPosition.readBoundaryChecked = true
            else return@LaunchedEffect
        }
        // A new history can arrive before lazy layout catches up. The index and its key must come from the same layout,
        // not from the new timeline snapshot, which may have inserted another row at that index.
        val firstIndex = listState.firstVisibleItemIndex
        val firstOffset = listState.firstVisibleItemScrollOffset
        val nearBottomOffset = firstOffset <= bottomThresholdPx
        val atBottomPosition = firstIndex == 0 && nearBottomOffset
        val measuredFirstKey = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIndex }?.key as? String
        val wasAtBottom = wasAtChatBottomForArrival(
            isMeasuredBottomForArrival(atBottomPosition, arrived, measuredFirstKey, previousTimelineBottomKey, newestRowKey),
            nearBottomOffset, measuredFirstKey, scrollPosition.previousFirstKey
        )
        val follow = newest != null && shouldFollowNewest(
            wasAtBottom, listState.isScrollInProgress, newest.isOutgoing, localSend, history.hasNewerMessages
        )
        if (follow) {
            listState.scrollToItemRespectingMotion(0, motionInstant = listScrollInstant)
            if (localSend) scrollPosition.consumeLocalSend()
        }
        scrollPosition.previousFirstKey = chatBottomKeyAfterArrival(
            followed = follow,
            atBottomPosition = atBottomPosition,
            measuredFirstKey = measuredFirstKey,
            newestRowKey = newestRowKey,
        )
    }
}
