package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.model.ChatHistory
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.repository.ConversationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Exercises the production opening effects with the same reverse, stable-key LazyColumn contract as ChatTimelineList.
 * A saved message outside the latest window must page towards that message instead of settling on the oldest loaded row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ChatTimelineViewportRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun deletedAnchorInsideTheWindowFallsBackWithoutPaging() {
        val pageRequests = mutableIntStateOf(0)
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override fun loadOlderMessages(chatId: Long) {
                pageRequests.intValue++
            }
        }
        val rows = mutableStateOf(items(200L downTo 121L).filterNot { it.key == "message:150" })
        val history = mutableStateOf(ChatHistory(messages = rows.value.flatMap { it.messages }, hasOlderMessages = true))
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchor = ChatScrollAnchor(
                key = "message:150", messageId = 150L, offset = 0, atBottom = false,
                savedAtMs = System.currentTimeMillis()
            )
        }
        var listState by mutableStateOf<LazyListState?>(null)
        compose.setContent {
            AnchorHarness(rows.value, history.value, repository, position) { listState = it }
        }
        compose.waitUntil(timeoutMillis = 5_000) { position.anchorRestored }
        compose.runOnIdle {
            assertTrue(listState?.layoutInfo?.visibleItemsInfo?.any { it.key == "message:149" } == true)
            assertEquals(0, pageRequests.intValue)
        }
    }

    @Test
    fun hiddenOldestRawRowDoesNotLeaveRestoreWaiting() {
        val rows = items(200L downTo 160L) + item(140)
        val history = ChatHistory(messages = rows.flatMap { it.messages } + item(121).messages, hasOlderMessages = true)
        val requests = mutableIntStateOf(0)
        val position = positionFor(130).apply { readBoundaryChecked = false }
        val repository = countingRepository(requests)
        compose.setContent { AnchorHarness(rows, history, repository, position) {} }
        compose.waitUntil(5_000) { position.anchorRestored }
        compose.runOnIdle { assertEquals(0, requests.intValue) }
    }

    @Test
    fun savedBottomReopensAtLatestWithoutAnchorPaging() {
        val rows = items(200L downTo 121L)
        val history = ChatHistory(messages = rows.flatMap { it.messages }, hasOlderMessages = true)
        val requests = mutableIntStateOf(0)
        val position = positionFor(100, atBottom = true)
        val repository = countingRepository(requests)
        var listState by mutableStateOf<LazyListState?>(null)
        compose.setContent { AnchorHarness(rows, history, repository, position) { listState = it } }
        compose.waitUntil(5_000) { position.anchorRestored && listState?.firstVisibleItemIndex == 0 }
        compose.runOnIdle { assertEquals(0, requests.intValue) }
    }

    @Test
    fun terminalHistoryPublishedByRepositorySettlesTheOpening() {
        val rows = items(200L downTo 121L)
        val states = MutableStateFlow(ChatHistory(messages = rows.flatMap { it.messages }, hasOlderMessages = true))
        val requests = mutableIntStateOf(0)
        val position = positionFor(100L)
        val repository = object : ConversationRepository by countingRepository(requests) {
            override fun observeChatHistory(chatId: Long) = states
        }
        compose.setContent {
            val history by repository.observeChatHistory(71L).collectAsState()
            AnchorHarness(rows, history, repository, position) {}
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, requests.intValue)
            assertFalse(position.anchorRestored)
        }

        // Publish the exact kind of terminal StateFlow update that the production history store emits.
        states.value = states.value.copy(hasOlderMessages = false)
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(position.anchorRestored)
            assertEquals(1, requests.intValue)
        }
    }

    @Test
    fun manualDragKeepsItsViewportWhenSecondAnchorPageArrivesLate() {
        val states = MutableStateFlow(ChatHistory(messages = items(200L downTo 121L).flatMap { it.messages }))
        val requests = mutableIntStateOf(0)
        val position = positionFor(80L).apply { firstVisibleItemIndex = 15 }
        val repository = object : ConversationRepository by countingRepository(requests) {
            override fun observeChatHistory(chatId: Long) = states
        }
        lateinit var list: LazyListState
        compose.setContent {
            val history by repository.observeChatHistory(71L).collectAsState()
            val rows = remember(history.messages) {
                history.messages.map { ChatMessageListItem("message:${it.id}", listOf(it)) }
            }
            AnchorHarness(rows, history, repository, position) { list = it }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, requests.intValue)
            assertFalse(position.anchorRestored)
        }

        // A genuine older page preserves the newest key but does not yet include the target.
        states.value = states.value.copy(messages = states.value.messages + items(120L downTo 81L).flatMap { it.messages })
        compose.waitForIdle()
        val beforeDrag = compose.runOnIdle {
            assertEquals(2, requests.intValue)
            assertFalse(position.anchorRestored)
            list.firstVisibleItemIndex
        }
        states.value = states.value.copy(isLoading = true)
        compose.waitForIdle()
        compose.onNodeWithTag(ANCHOR_VIEWPORT).performTouchInput {
            swipeDown(startY = height * 0.25f, endY = height * 0.55f, durationMillis = 600L)
        }
        compose.waitForIdle()
        val afterDrag = compose.runOnIdle {
            assertTrue(position.anchorRestored)
            assertFalse(position.anchorPagingAllowed)
            assertTrue(list.firstVisibleItemIndex != beforeDrag)
            assertTrue(list.firstVisibleItemIndex > 0)
            list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        }

        compose.mainClock.advanceTimeBy(12_100L)
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(afterDrag, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        }

        // Same requested page now completes after release and contains the exact saved message.
        states.value = states.value.copy(
            messages = states.value.messages + items(80L downTo 41L).flatMap { it.messages },
            isLoading = false,
        )
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(160, list.layoutInfo.totalItemsCount)
            assertEquals(afterDrag, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
            assertFalse(list.layoutInfo.visibleItemsInfo.any { it.key == "message:80" })
            assertEquals(2, requests.intValue)
        }
    }

    @Test
    fun burstArrivalDuringFollowAnimationStillEndsAtNewest() {
        val rowsState = mutableStateOf(items(200L downTo 121L))
        val historyState = mutableStateOf(
            ChatHistory(messages = rowsState.value.flatMap { it.messages }, hasOlderMessages = true)
        )
        fun publish(newRows: List<ChatMessageListItem>) {
            rowsState.value = newRows
            historyState.value = ChatHistory(messages = newRows.flatMap { it.messages }, hasOlderMessages = true)
        }
        val requests = mutableIntStateOf(0)
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchorRestored = true
        }
        val repository = countingRepository(requests)
        lateinit var list: LazyListState
        compose.setContent {
            AnchorHarness(rowsState.value, historyState.value, repository, position) { list = it }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, list.firstVisibleItemIndex)
            assertTrue(list.layoutInfo.visibleItemsInfo.any { it.key == "message:200" })
        }

        fun followState() = "following=${position.followingToBottom} key=${position.followingToBottomKey} " +
            "prevFirst=${position.previousFirstKey} userScroll=${position.userScrollInProgress} " +
            "isScroll=${list.isScrollInProgress} first=${list.firstVisibleItemIndex}/${list.firstVisibleItemScrollOffset} " +
            "visible=${list.layoutInfo.visibleItemsInfo.map { it.key }}"
        // Publish on the UI thread and let the composition apply it (raw clock advances alone do not pump this
        // harness), then step frames until the arrival effect has entered its follow branch for the burst row, so
        // the next row is published while that follow animation is genuinely still running.
        fun publishMidFollow(newRows: List<ChatMessageListItem>, key: String) {
            compose.runOnUiThread { publish(newRows) }
            compose.waitForIdle()
            var attempts = 0
            while (position.followingToBottomKey != key && attempts < 10) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                attempts++
            }
            assertTrue("no mid-animation follow for $key: ${followState()}", position.followingToBottomKey == key)
            // Let the animation actually travel a few frames (it cannot settle in three), so the measured row has
            // moved off the pre-burst row before the next burst row lands.
            repeat(3) { compose.mainClock.advanceTimeByFrame() }
            compose.waitForIdle()
        }

        compose.mainClock.autoAdvance = false
        // First burst message: the arrival effect follows it with an animated scroll to the bottom.
        publishMidFollow(listOf(item(201L)) + rowsState.value, "message:201")
        // The bottom marker still names 200 until the animation completes.
        assertEquals("message:200", position.previousFirstKey)
        // Second burst message lands while our own follow scroll is still running. That is not the reader
        // scrolling away, so the follow must restart towards the new bottom instead of expiring.
        publishMidFollow(listOf(item(202L)) + rowsState.value, "message:202")
        // A third burst row lands while the second follow is still running: the measured row can now be the first
        // burst row, which is neither the bottom marker nor the current follow target.
        publishMidFollow(listOf(item(203L)) + rowsState.value, "message:203")
        compose.mainClock.autoAdvance = true
        compose.waitUntil(timeoutMillis = 5_000) {
            list.firstVisibleItemIndex == 0 &&
                list.layoutInfo.visibleItemsInfo.any { it.key == "message:203" }
        }
        compose.runOnIdle {
            assertEquals(203L, rowsState.value.first().messages.first().id)
            assertFalse(position.followingToBottom)
            assertNull(position.followingToBottomKey)
            assertEquals("message:203", position.previousFirstKey)
        }
    }

    @Test
    fun leavingMidFollowDoesNotLetReplacementListFollowWithoutNewArrival() {
        val rowsState = mutableStateOf(items(200L downTo 121L))
        val historyState = mutableStateOf(
            ChatHistory(messages = rowsState.value.flatMap { it.messages }, hasOlderMessages = true)
        )
        fun publish(newRows: List<ChatMessageListItem>) {
            rowsState.value = newRows
            historyState.value = ChatHistory(messages = newRows.flatMap { it.messages }, hasOlderMessages = true)
        }
        val requests = mutableIntStateOf(0)
        val savedAnchor = ChatScrollAnchor(
            key = "message:150", messageId = 150L, offset = 0, atBottom = false,
            savedAtMs = System.currentTimeMillis()
        )
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchorRestored = true
            anchor = savedAnchor
        }
        val repository = countingRepository(requests)
        lateinit var list: LazyListState
        var showList by mutableStateOf(true)
        var disposedList: LazyListState? = null
        compose.setContent {
            AnchorHarness(
                rowsState.value, historyState.value, repository, position,
                showList = showList, onListDisposed = { disposedList = it },
            ) { list = it }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, list.firstVisibleItemIndex)
            assertTrue(list.layoutInfo.visibleItemsInfo.any { it.key == "message:200" })
        }
        val firstList = compose.runOnIdle { list }

        compose.mainClock.autoAdvance = false
        // First burst message: the arrival effect follows it, and stays mid-animation for the leave below.
        compose.runOnUiThread { publish(listOf(item(201L)) + rowsState.value) }
        compose.waitForIdle()
        var attempts = 0
        while (position.followingToBottomKey != "message:201" && attempts < 10) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            attempts++
        }
        assertEquals("message:201", position.followingToBottomKey)
        assertSame(firstList, position.followingToBottomOwner)

        // Leave for chat info: the same ViewModel survives, the list subtree (effects included) is disposed.
        compose.runOnUiThread {
            assertTrue("Leave while the original list still owns a follow", position.isFollowingToBottom(firstList))
            showList = false
        }
        // With autoAdvance disabled, waitForIdle does not drive pending recomposition.
        // Allow the invalidation and its recomposition frame, then verify that the list actually left composition.
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag(ANCHOR_VIEWPORT).assertDoesNotExist()
        compose.runOnIdle {
            assertSame("The original list must actually dispose before testing ownership", firstList, disposedList)
            // Transient ownership ended with the disposed list; visit/anchor data did not.
            assertFalse(position.followingToBottom)
            assertNull(position.followingToBottomKey)
            assertNull(position.followingToBottomOwner)
            assertFalse(position.userScrollInProgress)
            assertNull(position.userScrollOwner)
            assertEquals(savedAnchor, position.anchor)
            assertEquals(201L, position.seenNewestId)
            assertTrue(position.readBoundaryChecked)
            assertTrue(position.anchorRestored)
            // ChatScreen saves the transient index/offset on dispose and the replacement list restores from the
            // ViewModel. Use a position just into the interrupted animation: row 200 still first, 20px scrolled, so
            // only the inherited follow marker could classify this list as being at the bottom.
            position.firstVisibleItemIndex = 1
            position.firstVisibleItemScrollOffset = 20
        }

        // Return with a fresh list and the same newest message: no new arrival, so nothing may move the viewport.
        compose.mainClock.autoAdvance = true
        compose.runOnUiThread { showList = true }
        compose.waitForIdle()
        compose.runOnIdle {
            assertNotSame(firstList, list)
            assertEquals(1, list.firstVisibleItemIndex)
            assertEquals(20, list.firstVisibleItemScrollOffset)
            assertEquals("message:200", firstVisibleIndexAndKey(list).second)
            assertFalse(position.followingToBottom)
            assertNull(position.followingToBottomKey)
            assertNull(position.followingToBottomOwner)
            assertEquals(201L, position.seenNewestId)
            assertEquals(savedAnchor, position.anchor)
        }
    }

    @Test
    fun readerDragAwayFromBottomStopsArrivalFollow() {
        val rowsState = mutableStateOf(items(200L downTo 121L))
        val historyState = mutableStateOf(
            ChatHistory(messages = rowsState.value.flatMap { it.messages }, hasOlderMessages = true)
        )
        fun publish(newRows: List<ChatMessageListItem>) {
            rowsState.value = newRows
            historyState.value = ChatHistory(messages = newRows.flatMap { it.messages }, hasOlderMessages = true)
        }
        val requests = mutableIntStateOf(0)
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchorRestored = true
        }
        val repository = countingRepository(requests)
        lateinit var list: LazyListState
        compose.setContent {
            AnchorHarness(rowsState.value, historyState.value, repository, position) { list = it }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, list.firstVisibleItemIndex)
        }

        // The reader drags away from the newest row, toward older history.
        compose.onNodeWithTag(ANCHOR_VIEWPORT).performTouchInput {
            swipeUp(startY = height * 0.55f, endY = height * 0.25f, durationMillis = 600L)
        }
        compose.waitForIdle()
        var away = compose.runOnIdle { firstVisibleIndexAndKey(list) }
        if (away.first == 0) {
            compose.onNodeWithTag(ANCHOR_VIEWPORT).performTouchInput {
                swipeDown(startY = height * 0.25f, endY = height * 0.55f, durationMillis = 600L)
            }
            compose.waitForIdle()
            away = compose.runOnIdle { firstVisibleIndexAndKey(list) }
        }
        assertTrue("reader drag did not move the viewport: $away", away.first > 0)

        publish(listOf(item(201L)) + rowsState.value)
        compose.waitForIdle()
        compose.runOnIdle {
            // The same row stays first visible (its index shifted by the inserted row): the arrival must not
            // pull a reader who scrolled away back to the bottom.
            assertEquals(away.first + 1, list.firstVisibleItemIndex)
            assertEquals(away.second, firstVisibleIndexAndKey(list).second)
            assertFalse(list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.key == "message:201")
            assertFalse(position.followingToBottom)
            assertNull(position.followingToBottomKey)
        }
    }

    @Test
    fun accessibilityScrollAwayStopsArrivalFollow() {
        val rowsState = mutableStateOf(items(200L downTo 121L))
        val historyState = mutableStateOf(
            ChatHistory(messages = rowsState.value.flatMap { it.messages }, hasOlderMessages = true)
        )
        fun publish(newRows: List<ChatMessageListItem>) {
            rowsState.value = newRows
            historyState.value = ChatHistory(messages = newRows.flatMap { it.messages }, hasOlderMessages = true)
        }
        val requests = mutableIntStateOf(0)
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchorRestored = true
        }
        val repository = countingRepository(requests)
        lateinit var list: LazyListState
        compose.setContent {
            AnchorHarness(rowsState.value, historyState.value, repository, position) { list = it }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, list.firstVisibleItemIndex)
        }

        // An accessibility scroll (the action TalkBack dispatches on the list) moves the reader away from the bottom.
        // The sign that moves away depends on the reverse layout clamp at the bottom, so try the other way if needed.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, 600f) }
        compose.waitForIdle()
        var away = compose.runOnIdle { firstVisibleIndexAndKey(list) }
        if (away.first == 0) {
            compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, -600f) }
            compose.waitForIdle()
            away = compose.runOnIdle { firstVisibleIndexAndKey(list) }
        }
        assertTrue("accessibility scroll did not move the viewport: $away", away.first > 0)

        publish(listOf(item(201L)) + rowsState.value)
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(away.first + 1, list.firstVisibleItemIndex)
            assertEquals(away.second, firstVisibleIndexAndKey(list).second)
            assertFalse(position.followingToBottom)
            assertNull(position.followingToBottomKey)
        }
    }

    private fun firstVisibleIndexAndKey(list: LazyListState): Pair<Int, Any?> {
        val index = list.firstVisibleItemIndex
        return index to list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key
    }

    private fun positionFor(id: Long, atBottom: Boolean = false) = ChatScrollPositionViewModel().apply {
        readBoundaryChecked = true
        seenNewestId = 200L
        anchor = ChatScrollAnchor("message:$id", id, 0, atBottom, System.currentTimeMillis())
    }

    private fun countingRepository(requests: MutableIntState) =
        object : ConversationRepository by UnavailableTelegramRepository() {
            override fun loadOlderMessages(chatId: Long) {
                assertEquals(71L, chatId)
                requests.intValue++
            }
        }

    private fun items(ids: LongProgression): List<ChatMessageListItem> = ids.map(::item)

    private fun item(id: Long) = ChatMessageListItem(
        key = "message:$id",
        messages = listOf(ChatMessage(id = id, chatId = 71L, text = "Message $id", time = "12:00", isOutgoing = false))
    )
}

private const val ANCHOR_VIEWPORT = "anchor-viewport"

@Composable
private fun AnchorHarness(
    rows: List<ChatMessageListItem>,
    history: ChatHistory,
    repository: ConversationRepository,
    position: ChatScrollPositionViewModel,
    showList: Boolean = true,
    onListDisposed: (LazyListState) -> Unit = {},
    onListState: (LazyListState) -> Unit
) {
    // Hiding the list disposes the whole subtree, effects included, like leaving for chat info; showing it again
    // creates a fresh LazyListState restored from the ViewModel fields, exactly as ChatScreen does on return.
    if (showList) {
        val listState = rememberLazyListState(position.firstVisibleItemIndex, position.firstVisibleItemScrollOffset)
        LaunchedEffect(listState) { onListState(listState) }
        DisposableEffect(listState) {
            onDispose { onListDisposed(listState) }
        }
        val instant = remember { mutableStateOf(false) }
        ChatOlderHistoryEffect(repository, 71L, 0L, listState, position, history, rows.size)
        ChatTimelineOpeningEffects(
            listState = listState,
            scrollPosition = position,
            items = rows,
            history = history,
            newest = rows.firstOrNull()?.messages?.maxByOrNull { it.id },
            unreadCount = 0,
            focusMessageId = 0L,
            hasPendingJump = { false },
            pendingRecording = null,
            bottomThresholdPx = 1,
            listScrollInstant = instant
        )
        LazyColumn(state = listState, reverseLayout = true, modifier = Modifier.fillMaxSize().testTag(ANCHOR_VIEWPORT)) {
            items(rows, key = { it.key }, contentType = { "message" }) { row ->
                Box(Modifier.fillMaxWidth().height(40.dp)) { Text(row.key) }
            }
        }
    }
}
