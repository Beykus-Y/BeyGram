package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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
        val anchorBudget = SavedAnchorPageBudget()
        snapshotFlow {
            val pendingAnchor = scrollPosition.anchor
            val anchorOwnsOpening = scrollPosition.anchorPagingAllowed && !scrollPosition.anchorRestored
            val edge = if (anchorOwnsOpening && !scrollPosition.anchorPagingAbandoned &&
                pendingAnchor != null && pendingAnchor.isFresh(System.currentTimeMillis())) {
                savedAnchorRequestEdge(
                    rawEdge, pendingAnchor, autoLoadHistory.isLoading,
                    autoLoadHistory.hasOlderMessages, autoLoadHistory.error != null,
                )
            } else null
            OlderHistoryLoadRequest(
                shouldLoad = edge != null || (!anchorOwnsOpening && shouldAutoLoadOlderMessages(
                    lastVisibleItemIndex = listState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1,
                    loadedItemCount = autoLoadRowCount,
                    hasOlderMessages = autoLoadHistory.hasOlderMessages,
                    isLoading = autoLoadHistory.isLoading,
                    hasError = autoLoadHistory.error != null,
                    // Don't turn a bounded opening fallback into another automatic request.
                    openingSettled = scrollPosition.anchorRestored && scrollPosition.readBoundaryChecked &&
                        (!scrollPosition.anchorPagingAbandoned || listState.firstVisibleItemIndex > 0)
                )),
                anchorEdge = edge,
            )
        }.distinctUntilChanged().collect { request ->
            if (!request.shouldLoad) return@collect
            val edge = request.anchorEdge
            if (edge != null) {
                if (!anchorBudget.request(edge)) {
                    scrollPosition.anchorPagingAbandoned = true
                    return@collect
                }
                if (anchorBudget.requests == 1) launch {
                    // A fast no-progress response can conflate the loading toggle; don't wait indefinitely for it.
                    delay(ANCHOR_RESTORE_SEARCH_TIMEOUT_MS)
                    if (scrollPosition.anchorPagingAllowed && !scrollPosition.anchorRestored) {
                        scrollPosition.anchorPagingAbandoned = true
                    }
                }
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
    // Transient follow/reader ownership belongs to this list instance. Disposal (chat info keeps the ViewModel but
    // drops the list) ends it through the guarded cleanup; a burst on the same list never disposes, so its marker
    // survives for the next arrival. Visit/anchor data in the ViewModel is deliberately left untouched.
    DisposableEffect(listState, scrollPosition) {
        onDispose { scrollPosition.clearTransientScrollOwnedBy(listState) }
    }
    // Появление кружка в ленте прокручивает к низу, как и исходящее сообщение.
    LaunchedEffect(listState, scrollPosition, pendingRecording) {
        if (pendingRecording != null) listState.scrollToItemRespectingMotion(0, motionInstant = listScrollInstant)
    }
    // A real drag takes the opening away from the saved anchor, including after the finger is released.
    // Fling/programmatic scroll state is not a request from the reader to skip restoration.
    val restoreIsPending = !scrollPosition.anchorRestored && scrollPosition.anchor != null
    LaunchedEffect(listState, scrollPosition, restoreIsPending) {
        if (!restoreIsPending) return@LaunchedEffect
        listState.interactionSource.interactions.first { it is DragInteraction.Start }
        // Settling here clears anchorPagingAllowed. In-flight repository pages can still update the
        // list, but neither a late match nor the search timeout may move the viewport.
        if (!scrollPosition.anchorRestored) scrollPosition.anchorRestored = true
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
        when (val action = savedAnchorOpening(
            items, anchor, rawEdge, history.isLoading, history.hasOlderMessages, history.error != null, abandoned,
        )) {
            SavedAnchorOpening.RequestOlder -> scrollPosition.anchorPagingAllowed = true
            SavedAnchorOpening.AwaitCurrentLoad -> scrollPosition.anchorPagingAllowed = false
            is SavedAnchorOpening.Scroll -> {
                listState.scrollToItem(action.index, action.offset)
                scrollPosition.anchorRestored = true
            }
        }
    }
    // Reader-owned scrolling (a drag, then its fling until the list settles) as opposed to programmatic scrolls.
    // Only the reader's own movement may stop the timeline from following a new arrival: isScrollInProgress also
    // covers our own follow animation, and mistaking that for the reader would cancel the follow on a burst arrival
    // and lose the bottom marker for the arrivals after it.
    LaunchedEffect(listState, scrollPosition) {
        // A replacement list must not inherit reader ownership from the disposed list that preceded it.
        scrollPosition.discardTransientScrollFromOtherList(listState)
        var dragging = false
        fun publishUserScroll(value: Boolean) {
            scrollPosition.userScrollInProgress = value
            scrollPosition.userScrollOwner = listState
        }
        val dragTracker = launch {
            listState.interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is DragInteraction.Start -> {
                        dragging = true
                        // A drag interaction that arrives while our own follow animation runs is not by itself the
                        // reader taking over: the follow scroll surfaces on the interaction source too, and clearing
                        // the marker for it would expire the bottom on the next burst arrival. A real reader drag
                        // cancels the follow animation, which clears the marker in the arrival effect below, and the
                        // synchronous scroll-in-progress check at arrival time blocks following while it lasts.
                        if (!scrollPosition.isFollowingToBottom(listState)) {
                            publishUserScroll(
                                userScrollInProgressAfter(
                                    scrollPosition.userScrollInProgress, dragging, listState.isScrollInProgress,
                                )
                            )
                        }
                    }
                    is DragInteraction.Stop, is DragInteraction.Cancel -> {
                        dragging = false
                        publishUserScroll(
                            userScrollInProgressAfter(
                                scrollPosition.userScrollInProgress, dragging, listState.isScrollInProgress,
                            )
                        )
                    }
                    else -> Unit
                }
            }
        }
        try {
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                publishUserScroll(
                    userScrollInProgressAfter(
                        scrollPosition.userScrollInProgress, dragging, scrolling,
                    )
                )
            }
        } finally {
            dragTracker.cancel()
        }
    }
    LaunchedEffect(listState, scrollPosition, newest?.id) {
        // Synchronously drop follow/reader markers owned by a previous list before reading them: the replacement
        // list must not move without a new arrival just because the disposed list was mid-follow. A burst arrival
        // on this same list keeps its marker, because the owner is still this listState.
        scrollPosition.discardTransientScrollFromOtherList(listState)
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
        // While our follow animation is running the measured row is transient. It still belongs to the bottom region
        // when it sits at or after the previous bottom row in this timeline (indexes only grow by the burst rows
        // inserted ahead of it), even if it is neither the previous bottom row nor the row being followed to yet.
        val followingToBottom = scrollPosition.isFollowingToBottom(listState)
        val inFollowingBottomRegion = followingToBottom && measuredFirstKey != null &&
            scrollPosition.previousFirstKey != null && items.indexOfFirst { it.key == measuredFirstKey }.let { measuredIndex ->
                measuredIndex >= 0 && items.indexOfFirst { it.key == scrollPosition.previousFirstKey }
                    .let { previousIndex -> previousIndex >= 0 && measuredIndex <= previousIndex }
            }
        val wasAtBottom = wasAtChatBottomForArrival(
            isMeasuredBottomForArrival(atBottomPosition, arrived, measuredFirstKey, previousTimelineBottomKey, newestRowKey),
            nearBottomOffset, measuredFirstKey, scrollPosition.previousFirstKey,
            followingToBottom = followingToBottom,
            followingToBottomKey = scrollPosition.followingToBottomKey.takeIf { followingToBottom },
            inFollowingBottomRegion = inFollowingBottomRegion,
        )
        val follow = newest != null && shouldFollowNewest(
            wasAtBottom,
            readerScrollBlocksFollow(scrollPosition.userScrollInProgress, listState.isScrollInProgress, followingToBottom),
            newest.isOutgoing, localSend, history.hasNewerMessages
        )
        if (follow) {
            scrollPosition.followingToBottom = true
            scrollPosition.followingToBottomKey = newestRowKey
            scrollPosition.followingToBottomOwner = listState
            var completed = false
            val followJob = currentCoroutineContext()[Job]
            try {
                listState.scrollToItemRespectingMotion(0, motionInstant = listScrollInstant)
                completed = true
            } catch (cancelled: CancellationException) {
                // A newer burst arrival cancels this effect (this job is no longer active) and follows again,
                // keeping the marker. A reader drag, an accessibility scroll or another programmatic scroll that
                // takes the list over cancels only the animation while this job stays active: drop the marker
                // so the next arrival does not resume a follow the reader has taken away from. Whole-list
                // disposal also lands here with an inactive job; the DisposableEffect above ends that ownership,
                // and the key guard keeps either cleanup from clearing a newer burst follow on the same list.
                if (followJob?.isActive == true) {
                    scrollPosition.clearFollowingToBottom(listState, newestRowKey)
                }
                throw cancelled
            } finally {
                // A newer burst arrival cancels this effect and follows again; only a finished scroll clears the marker.
                if (completed) {
                    scrollPosition.clearFollowingToBottom(listState, newestRowKey)
                }
            }
            if (localSend) scrollPosition.consumeLocalSend()
        } else {
            scrollPosition.clearFollowingToBottom(listState)
        }
        scrollPosition.previousFirstKey = chatBottomKeyAfterArrival(
            followed = follow,
            atBottomPosition = atBottomPosition,
            measuredFirstKey = measuredFirstKey,
            newestRowKey = newestRowKey,
        )
    }
}
