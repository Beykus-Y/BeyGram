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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatHistory
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.repository.ConversationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun savedAnchorOlderThanTheLatestWindowPagesUntilItIsRestored() {
        val pageRequests = mutableIntStateOf(0)
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override fun loadOlderMessages(chatId: Long) {
                assertEquals(71L, chatId)
                pageRequests.intValue++
            }
        }
        val rows = mutableStateOf(items(200L downTo 121L))
        val history = mutableStateOf(ChatHistory(messages = rows.value.flatMap { it.messages }, hasOlderMessages = true))
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchor = ChatScrollAnchor(
                key = "message:80", messageId = 80L, offset = 17, atBottom = false,
                savedAtMs = System.currentTimeMillis()
            )
        }
        var listState by mutableStateOf<LazyListState?>(null)
        compose.setContent {
            AnchorHarness(rows.value, history.value, repository, position) { listState = it }
        }
        compose.waitUntil(timeoutMillis = 5_000) { listState?.layoutInfo?.totalItemsCount == 80 }

        // Message 80 is older than the loaded edge: restore waits and asks for the next page.
        compose.waitUntil(timeoutMillis = 5_000) { pageRequests.intValue == 1 }
        compose.runOnIdle { assertFalse(position.anchorRestored) }

        // The page 120..81 arrives without the anchor, so the next page is requested.
        compose.runOnIdle {
            rows.value += items(120L downTo 81L)
            history.value = ChatHistory(messages = rows.value.flatMap { it.messages }, hasOlderMessages = true)
        }
        compose.waitUntil(timeoutMillis = 5_000) { pageRequests.intValue == 2 }
        compose.runOnIdle { assertFalse(position.anchorRestored) }

        // The page 80..41 contains the saved message: restore to its stable key and saved offset.
        compose.runOnIdle {
            rows.value += items(80L downTo 41L)
            history.value = ChatHistory(messages = rows.value.flatMap { it.messages }, hasOlderMessages = true)
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            position.anchorRestored && listState?.layoutInfo?.visibleItemsInfo?.any { it.key == "message:80" } == true
        }
        compose.runOnIdle {
            val visible = requireNotNull(listState).layoutInfo.visibleItemsInfo.first { it.key == "message:80" }
            assertEquals(17, visible.offset)
            assertEquals(2, pageRequests.intValue)
            assertEquals(200L, position.seenNewestId)
        }
    }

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
    fun exhaustedHistorySettlesWithoutAnItemsOrLoadingChange() =
        verifyTerminalHistory { it.copy(hasOlderMessages = false) }

    @Test
    fun errorSettlesWithoutAnItemsOrLoadingChange() =
        verifyTerminalHistory { it.copy(error = UiText.Res(R.string.err_chat_history_load_failed)) }

    @Test
    fun unchangedEdgeAfterLoadingDoesNotRequestAnotherPage() {
        val rows = items(200L downTo 121L)
        val history = mutableStateOf(ChatHistory(messages = rows.flatMap { it.messages }, hasOlderMessages = true))
        val requests = mutableIntStateOf(0)
        val position = positionFor(100)
        val repository = countingRepository(requests)
        compose.setContent { AnchorHarness(rows, history.value, repository, position) {} }
        compose.waitUntil(5_000) { requests.intValue == 1 }
        compose.runOnIdle { history.value = history.value.copy(isLoading = true) }
        compose.waitForIdle()
        compose.runOnIdle { history.value = history.value.copy(isLoading = false) }
        compose.waitUntil(5_000) { position.anchorRestored }
        compose.runOnIdle {
            assertTrue(position.anchorPagingAbandoned)
            assertEquals(1, requests.intValue)
        }
    }

    private fun verifyTerminalHistory(terminal: (ChatHistory) -> ChatHistory) {
        val rows = items(200L downTo 121L)
        val history = mutableStateOf(ChatHistory(messages = rows.flatMap { it.messages }, hasOlderMessages = true))
        val requests = mutableIntStateOf(0)
        val position = positionFor(100)
        val repository = countingRepository(requests)
        compose.setContent { AnchorHarness(rows, history.value, repository, position) {} }
        compose.waitUntil(5_000) { requests.intValue == 1 }
        compose.runOnIdle { history.value = terminal(history.value) }
        compose.waitUntil(5_000) { position.anchorRestored }
        compose.runOnIdle { assertEquals(1, requests.intValue) }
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

@Composable
private fun AnchorHarness(
    rows: List<ChatMessageListItem>,
    history: ChatHistory,
    repository: ConversationRepository,
    position: ChatScrollPositionViewModel,
    onListState: (LazyListState) -> Unit
) {
    val listState = rememberLazyListState(position.firstVisibleItemIndex, position.firstVisibleItemScrollOffset)
    LaunchedEffect(listState) { onListState(listState) }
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
    LazyColumn(state = listState, reverseLayout = true, modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.key }, contentType = { "message" }) { row ->
            Box(Modifier.fillMaxWidth().height(40.dp)) { Text(row.key) }
        }
    }
}
