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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.model.ChatHistory
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.repository.ConversationRepository
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Exercises the production viewport effects with the same reverse, stable-key LazyColumn contract as ChatTimelineList.
 * The fixture keeps the rendering rows intentionally small so paging and arrival can be driven deterministically.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ChatTimelineViewportRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun olderPageAndIncomingMessageKeepTheVisibleAnchorAcrossReturnToChat() {
        val pageRequests = mutableStateOf(0)
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override fun loadOlderMessages(chatId: Long) {
                assertEquals(71L, chatId)
                pageRequests.value++
            }
        }
        val rows = mutableStateOf(items(200L downTo 121L))
        val history = mutableStateOf(ChatHistory(messages = rows.value.flatMap { it.messages }, hasOlderMessages = true))
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchorRestored = true
        }
        var mounted by mutableStateOf(true)
        var listState by mutableStateOf<LazyListState?>(null)
        var scrollTo by mutableStateOf<((Int) -> Unit)?>(null)

        compose.setContent {
            if (mounted) {
                ViewportHarness(rows.value, history.value, repository, position, { listState = it }, { scrollTo = it })
            }
        }
        compose.waitUntil(timeoutMillis = 5_000) { listState?.layoutInfo?.totalItemsCount == 80 }
        compose.runOnIdle { scrollTo?.invoke(76) }
        // Reverse layout and viewport size can make the first visible index differ from the requested index.
        // Wait for the production paging effect, then assert its actual visible-range predicate.
        compose.waitUntil(timeoutMillis = 5_000) { pageRequests.value > 0 }
        compose.runOnIdle {
            val state = requireNotNull(listState)
            val lastVisible = state.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
            assertTrue("paging should be requested away from the newest edge", state.firstVisibleItemIndex > 0)
            assertTrue(
                "the visible range must satisfy the production older-page threshold",
                shouldAutoLoadOlderMessages(
                    lastVisibleItemIndex = lastVisible,
                    loadedItemCount = rows.value.size,
                    hasOlderMessages = history.value.hasOlderMessages,
                    isLoading = history.value.isLoading,
                    hasError = history.value.error != null,
                    openingSettled = position.readBoundaryChecked
                )
            )
            assertEquals("one stable visible range should request one older page", 1, pageRequests.value)
        }

        // The load-older request is made at the old edge while the user is away from bottom.
        val before = compose.runOnIdle {
            val state = requireNotNull(listState)
            val row = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == state.firstVisibleItemIndex }
            assertNotNull("anchor row should be visible before page arrival", row)
            row!!.key.toString() to row.offset
        }
        compose.runOnIdle {
            rows.value = items(200L downTo 81L)
            history.value = ChatHistory(messages = rows.value.flatMap { it.messages }, hasOlderMessages = false)
        }
        compose.waitForIdle()

        // A live message arrives while the same older-history region is still in view.
        val incoming = item(201L)
        compose.runOnIdle {
            rows.value = listOf(incoming) + rows.value
            history.value = history.value.copy(messages = rows.value.flatMap { it.messages })
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            listState?.layoutInfo?.visibleItemsInfo?.any { it.key.toString() == before.first } == true
        }
        val afterArrival = compose.runOnIdle {
            val row = requireNotNull(listState).layoutInfo.visibleItemsInfo.first { it.key.toString() == before.first }
            row.offset
        }
        assertEquals("incoming message must not move the visible stable-key anchor", before.second, afterArrival)

        // Mirror ChatScreen's saved index/offset plus message anchor, then dispose and reopen the list.
        compose.runOnIdle {
            val state = requireNotNull(listState)
            position.anchor = chatScrollAnchorOf(
                rows.value, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset,
                bottomThresholdPx = 1, nowMs = System.currentTimeMillis()
            )
            assertNotNull("the current visit should save a message anchor", position.anchor)
            mounted = false
        }
        compose.waitForIdle()
        compose.runOnIdle { position.endVisit(); mounted = true }
        compose.waitUntil(timeoutMillis = 5_000) { position.anchorRestored }
        compose.waitForIdle()
        val afterReturn = compose.runOnIdle {
            val anchor = requireNotNull(position.anchor)
            val row = requireNotNull(listState).layoutInfo.visibleItemsInfo.firstOrNull { it.key.toString() == anchor.key }
            assertNotNull("the same message must be visible after returning", row)
            row!!.offset
        }
        assertTrue("return should restore the saved viewport offset", kotlin.math.abs(afterReturn - before.second) <= 1)
    }

    @Test
    fun incomingMessageAtBottomStillFollowsTheNewestRow() {
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {}
        val rows = mutableStateOf(items(200L downTo 121L))
        val history = mutableStateOf(ChatHistory(messages = rows.value.flatMap { it.messages }))
        val position = ChatScrollPositionViewModel().apply {
            readBoundaryChecked = true
            seenNewestId = 200L
            anchorRestored = true
        }
        var listState by mutableStateOf<LazyListState?>(null)
        var scrollTo by mutableStateOf<((Int) -> Unit)?>(null)
        compose.setContent { ViewportHarness(rows.value, history.value, repository, position, { listState = it }, { scrollTo = it }) }
        compose.waitUntil(timeoutMillis = 5_000) { listState?.layoutInfo?.totalItemsCount == 80 }
        compose.runOnIdle { scrollTo?.invoke(0) }
        compose.waitUntil(timeoutMillis = 5_000) { listState?.firstVisibleItemIndex == 0 }

        compose.runOnIdle {
            rows.value = listOf(item(201L)) + rows.value
            history.value = history.value.copy(messages = rows.value.flatMap { it.messages })
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            listState?.firstVisibleItemIndex == 0 &&
                listState?.layoutInfo?.visibleItemsInfo?.any { it.index == 0 && it.key == "message:201" } == true
        }
    }

    private fun items(ids: LongProgression): List<ChatMessageListItem> = ids.map(::item)

    private fun item(id: Long) = ChatMessageListItem(
        key = "message:$id",
        messages = listOf(ChatMessage(id = id, chatId = 71L, text = "Message $id", time = "12:00", isOutgoing = false))
    )
}

@Composable
private fun ViewportHarness(
    rows: List<ChatMessageListItem>,
    history: ChatHistory,
    repository: ConversationRepository,
    position: ChatScrollPositionViewModel,
    onListState: (LazyListState) -> Unit,
    onScrollTo: ((Int) -> Unit) -> Unit
) {
    val listState = rememberLazyListState(position.firstVisibleItemIndex, position.firstVisibleItemScrollOffset)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    SideEffect {
        onListState(listState)
        onScrollTo { index -> scope.launch { listState.scrollToItem(index) } }
    }
    DisposableEffect(listState) {
        onDispose {
            position.firstVisibleItemIndex = listState.firstVisibleItemIndex
            position.firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset
        }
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
    LazyColumn(state = listState, reverseLayout = true, modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.key }, contentType = { "message" }) { row ->
            Box(Modifier.fillMaxWidth().height(40.dp)) { Text(row.key) }
        }
    }
}
