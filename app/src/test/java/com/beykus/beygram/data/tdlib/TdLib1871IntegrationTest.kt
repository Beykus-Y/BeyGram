package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.BotButton
import com.beykus.beygram.domain.model.BotButtonKind
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.GiftChatContent
import com.beykus.beygram.domain.model.GiftChatKind
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageSendState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TdLib1871IntegrationTest {

    private class SpyTdRequests(
        private val replyTarget: TdApi.Message? = null
    ) : TdRequests({ throw UnsupportedOperationException("No native client in unit test") }) {
        val sentFunctions = mutableListOf<TdApi.Function<*>>()

        override fun handOff(function: TdApi.Function<*>, handler: Client.ResultHandler) {
            sentFunctions += function
            val response: TdApi.Object = when (function) {
                is TdApi.GetChat -> TdApi.Chat().apply {
                    id = function.chatId
                    type = TdApi.ChatTypePrivate(42L)
                }
                is TdApi.GetUser -> TdApi.User().apply {
                    id = function.userId
                    type = TdApi.UserTypeBot()
                    usernames = TdApi.Usernames().apply {
                        activeUsernames = arrayOf("mybot")
                        editableUsername = "mybot"
                    }
                }
                is TdApi.GetUserFullInfo -> TdApi.UserFullInfo().apply {
                    botInfo = TdApi.BotInfo().apply {
                        commands = arrayOf(
                            TdApi.BotCommand("start", "Start", false),
                            TdApi.BotCommand("secret", "Ephemeral", true)
                        )
                    }
                }
                is TdApi.GetMessageProperties -> TdApi.MessageProperties().apply {
                    canBeReplied = true
                    canBeCopied = true
                }
                is TdApi.GetMessage -> replyTarget ?: TdApi.Message().apply {
                    id = function.messageId
                    chatId = function.chatId
                    content = TdApi.MessageText(TdApi.FormattedText("normal", emptyArray()), null, null)
                }
                is TdApi.SendMessage -> TdApi.Message().apply {
                    id = 999L
                    chatId = function.chatId
                    content = TdApi.MessageText(TdApi.FormattedText("ok", emptyArray()), null, null)
                }
                else -> throw UnsupportedOperationException("Unexpected TDLib call: ${function::class.java.simpleName}")
            }
            handler.onResult(response)
        }
    }

    private fun testActions(spy: SpyTdRequests): TdConversationActions {
        val store = MessageHistoryStore()
        return TdConversationActions(
            client = { throw UnsupportedOperationException() },
            history = store,
            map = { msg ->
                ChatMessage(
                    id = msg.id,
                    chatId = msg.chatId,
                    text = "ok",
                    time = "12:00",
                    isOutgoing = true,
                    sendState = MessageSendState.Sent
                )
            },
            request = spy
        )
    }

    @Test
    fun `manual ephemeral bot commands never dispatch ordinary SendMessage`() = runBlocking {
        for (cmdText in listOf("/secret", "/secret arg", "/secret@mybot")) {
            val spy = SpyTdRequests()
            val actions = testActions(spy)
            val result = actions.sendText(chatId = 100L, text = cmdText, replyId = null)
            assertTrue("Expected failure for $cmdText", result.isFailure)
            assertFalse(
                "SendMessage must NOT be called for $cmdText",
                spy.sentFunctions.any { it is TdApi.SendMessage }
            )
        }

        val okSpy = SpyTdRequests()
        val okActions = testActions(okSpy)
        val okResult = okActions.sendText(chatId = 100L, text = "/start", replyId = null)
        assertTrue(okResult.isSuccess)
        assertTrue(okSpy.sentFunctions.any { it is TdApi.SendMessage })
    }

    @Test
    fun `replies to standalone or overlay ephemeral targets never dispatch SendMessage`() = runBlocking {
        val standaloneTarget = TdApi.Message().apply {
            id = 50L
            chatId = 100L
            receiverId = TdApi.MessageSenderUser(42L)
            content = TdApi.MessageText(TdApi.FormattedText("standalone", emptyArray()), null, null)
        }
        val spy1 = SpyTdRequests(replyTarget = standaloneTarget)
        val res1 = testActions(spy1).sendText(chatId = 100L, text = "hi", replyId = 50L)
        assertTrue(res1.isFailure)
        assertFalse(spy1.sentFunctions.any { it is TdApi.SendMessage })

        val overlayTarget = TdApi.Message().apply {
            id = 51L
            chatId = 100L
            content = TdApi.MessageText(TdApi.FormattedText("base", emptyArray()), null, null)
            ephemeralContent = TdApi.EphemeralMessageContent(
                false,
                false,
                TdApi.MessageText(TdApi.FormattedText("overlay", emptyArray()), null, null),
                null
            )
        }
        val spy2 = SpyTdRequests(replyTarget = overlayTarget)
        val res2 = testActions(spy2).sendText(chatId = 100L, text = "button text", replyId = 51L)
        assertTrue(res2.isFailure)
        assertFalse(spy2.sentFunctions.any { it is TdApi.SendMessage })

        val normalSpy = SpyTdRequests()
        val res3 = testActions(normalSpy).sendText(chatId = 100L, text = "reply", replyId = 52L)
        assertTrue(res3.isSuccess)
        assertTrue(normalSpy.sentFunctions.any { it is TdApi.SendMessage })
    }

    @Test
    fun `clearEphemeralProjection clears all content-derived fields and preserves standalone restriction`() {
        val msg = ChatMessage(
            id = 1L,
            chatId = 2L,
            text = "overlay text",
            time = "12:00",
            isOutgoing = false,
            serviceText = "service",
            gift = GiftChatContent(GiftChatKind.Stars, stickerFileId = 10, starCount = 100L),
            isCallEvent = true,
            serviceUserId = 77L,
            expiredMediaKind = MediaKind.Photo,
            inlineKeyboard = listOf(listOf(BotButton("Act", BotButtonKind.Callback))),
            isEphemeral = true,
            hasEphemeralOverlay = true,
            isStandaloneEphemeral = true,
            canBeSaved = true,
            canViewReactionParticipants = true
        )
        val cleared = clearEphemeralProjection(msg)
        assertEquals("", cleared.text)
        assertNull(cleared.serviceText)
        assertNull(cleared.gift)
        assertFalse(cleared.isCallEvent)
        assertEquals(0L, cleared.serviceUserId)
        assertNull(cleared.expiredMediaKind)
        assertTrue(cleared.inlineKeyboard.isEmpty())
        assertTrue(cleared.isStandaloneEphemeral)
        assertTrue(cleared.isEphemeralClearing)
        assertTrue(cleared.isEphemeral)
        assertFalse(cleared.hasEphemeralOverlay)
        assertFalse(cleared.canBeSaved)
        assertFalse(cleared.canViewReactionParticipants)
    }

    @Test
    fun `mutation gate prevents ABA token reuse across eviction, invalidate, clearAll, and apply`() {
        val gate = TdEphemeralMutationGate(maxEntries = 1)
        val store = MessageHistoryStore()
        store.put(ChatMessage(id = 10L, chatId = 1L, text = "overlay", time = "12:00", isOutgoing = false, isEphemeral = true, hasEphemeralOverlay = true))

        // 1. Eviction ABA: beginClear(A) -> mutate(B) evicts A -> beginClear(A) -> stale A token must NOT match
        val tokenA1 = gate.beginClear(1L, 10L) {}
        gate.mutate(1L, 20L) {} // evicts (1L, 10L) because maxEntries = 1
        assertFalse(gate.isCurrent(1L, 10L, tokenA1))
        val tokenA2 = gate.beginClear(1L, 10L) {}
        assertTrue(tokenA2 > tokenA1)
        assertFalse(gate.applyRefreshIfCurrent(1L, 10L, tokenA1) {})
        assertTrue(gate.applyRefreshIfCurrent(1L, 10L, tokenA2) {})

        // 2. Invalidate ABA: beginClear(A) -> invalidate(A) -> beginClear(A) -> old token rejected
        val tokenA3 = gate.beginClear(1L, 10L) {}
        gate.invalidate(1L, listOf(10L))
        val tokenA4 = gate.beginClear(1L, 10L) {}
        assertTrue(tokenA4 > tokenA3)
        assertFalse(gate.applyRefreshIfCurrent(1L, 10L, tokenA3) {})
        assertTrue(gate.applyRefreshIfCurrent(1L, 10L, tokenA4) {})

        // 3. clearAll ABA: beginClear(A) -> clearAll() -> beginClear(A) -> old token rejected
        val tokenA5 = gate.beginClear(1L, 10L) {}
        gate.clearAll()
        val tokenA6 = gate.beginClear(1L, 10L) {}
        assertTrue(tokenA6 > tokenA5)
        assertFalse(gate.applyRefreshIfCurrent(1L, 10L, tokenA5) {})
        assertTrue(gate.applyRefreshIfCurrent(1L, 10L, tokenA6) {})
    }

    @Test
    fun `production coordinator recovers clearing message across regular content, edit, and transient GetMessage error`() = runBlocking {
        val mainStore = MessageHistoryStore()
        val forumStore = MessageHistoryStore()
        val initial = ChatMessage(
            id = 10L,
            chatId = 1L,
            text = "overlay",
            time = "12:00",
            isOutgoing = false,
            isEphemeral = true,
            hasEphemeralOverlay = true,
            canBeSaved = false
        )
        mainStore.put(initial)
        forumStore.put(initial)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val firstFetch = CompletableDeferred<TdApi.Message>()
            val secondFetch = CompletableDeferred<TdApi.Message>()
            var fetchCalls = 0
            val coordinator = TdEphemeralMessageCoordinator(
                gate = TdEphemeralMutationGate(),
                scope = scope,
                updateStores = { chatId, messageId, transform ->
                    mainStore.update(chatId, messageId, transform)
                    forumStore.update(chatId, messageId, transform)
                },
                fetchMessage = { _, _ ->
                    fetchCalls++
                    when (fetchCalls) {
                        1 -> firstFetch.await()
                        else -> secondFetch.await()
                    }
                },
                mapMessage = { msg ->
                    val body = (msg.content as TdApi.MessageText).text.text
                    ChatMessage(
                        id = msg.id,
                        chatId = msg.chatId,
                        text = body,
                        time = "12:01",
                        isOutgoing = false,
                        isEphemeral = msg.isEphemeralMessage(),
                        canBeSaved = msg.effectiveCanBeSaved()
                    )
                },
                snapshotOf = { null },
                keepsChatMemory = { false },
                recordChatMemoryChange = { _, _, _ -> },
                maxRefreshRetries = 1,
                retryDelayMillis = 1L
            )

            // Scenario 1: clear -> UpdateMessageContent(B) arrives while clearing -> late A arrives -> re-armed B recovers both stores
            coordinator.onEphemeralClear(1L, 10L)
            assertTrue(mainStore.observe(1L).value.messages.single().isEphemeralClearing)
            assertFalse(mainStore.observe(1L).value.messages.single().canBeSaved)

            coordinator.onMessageContent(
                chatId = 1L,
                messageId = 10L,
                newContentTransform = { it.copy(text = "should not bypass while clearing") },
                snapshot = null
            )
            // Restrictions stay strict until authoritative GetMessage(B) completes
            assertTrue(mainStore.observe(1L).value.messages.single().isEphemeralClearing)
            assertFalse(mainStore.observe(1L).value.messages.single().canBeSaved)

            // Late A arrives for the invalidated first clear -> ignored
            firstFetch.complete(TdApi.Message().apply {
                id = 10L
                chatId = 1L
                canBeSaved = true
                content = TdApi.MessageText(TdApi.FormattedText("stale A", emptyArray()), null, null)
            })
            yield()
            assertTrue(mainStore.observe(1L).value.messages.single().isEphemeralClearing)

            // Re-armed refresh B arrives -> both mainStore and forumStore recover from blank clearing!
            secondFetch.complete(TdApi.Message().apply {
                id = 10L
                chatId = 1L
                canBeSaved = true
                content = TdApi.MessageText(TdApi.FormattedText("recovered B", emptyArray()), null, null)
            })
            yield()
            assertEquals("recovered B", mainStore.observe(1L).value.messages.single().text)
            assertEquals("recovered B", forumStore.observe(1L).value.messages.single().text)
            assertFalse(mainStore.observe(1L).value.messages.single().isEphemeralClearing)
            assertTrue(mainStore.observe(1L).value.messages.single().canBeSaved)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `production coordinator recovers on UpdateMessageEdited and bounded retry after transient GetMessage failure`() = runBlocking {
        val mainStore = MessageHistoryStore()
        val forumStore = MessageHistoryStore()
        val initial = ChatMessage(
            id = 11L,
            chatId = 1L,
            text = "overlay",
            time = "12:00",
            isOutgoing = false,
            isEphemeral = true,
            hasEphemeralOverlay = true,
            canBeSaved = false
        )
        mainStore.put(initial)
        forumStore.put(initial)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var attempts = 0
            val coordinator = TdEphemeralMessageCoordinator(
                gate = TdEphemeralMutationGate(),
                scope = scope,
                updateStores = { chatId, messageId, transform ->
                    mainStore.update(chatId, messageId, transform)
                    forumStore.update(chatId, messageId, transform)
                },
                fetchMessage = { _, _ ->
                    attempts++
                    if (attempts <= 2) throw RuntimeException("transient TDLib error")
                    TdApi.Message().apply {
                        id = 11L
                        chatId = 1L
                        editDate = 100
                        canBeSaved = true
                        content = TdApi.MessageText(TdApi.FormattedText("edited recovered", emptyArray()), null, null)
                    }
                },
                mapMessage = { msg ->
                    val body = (msg.content as TdApi.MessageText).text.text
                    ChatMessage(
                        id = msg.id,
                        chatId = msg.chatId,
                        text = body,
                        time = "12:02",
                        isOutgoing = false,
                        isEdited = msg.editDate > 0,
                        canBeSaved = msg.effectiveCanBeSaved()
                    )
                },
                snapshotOf = { null },
                keepsChatMemory = { false },
                recordChatMemoryChange = { _, _, _ -> },
                maxRefreshRetries = 2,
                retryDelayMillis = 1L
            )

            coordinator.onEphemeralClear(1L, 11L)
            coordinator.onMessageEdited(1L, 11L, editDate = 100, keyboard = emptyList())
            kotlinx.coroutines.delay(50L)

            assertEquals("edited recovered", mainStore.observe(1L).value.messages.single().text)
            assertEquals("edited recovered", forumStore.observe(1L).value.messages.single().text)
            assertTrue(mainStore.observe(1L).value.messages.single().isEdited)
            assertFalse(mainStore.observe(1L).value.messages.single().isEphemeralClearing)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `chat memory deletion fallback rejects unsavable ordinary, standalone, overlay, and clearing messages`() {
        val base = ChatMessage(id = 1L, chatId = 2L, text = "private", time = "12:00", isOutgoing = false)
        assertNotNull(base.copy(canBeSaved = true).toChatMemoryObservation())
        assertNull(base.copy(canBeSaved = false).toChatMemoryObservation())
        assertNull(base.copy(isStandaloneEphemeral = true).toChatMemoryObservation())
        assertNull(base.copy(hasEphemeralOverlay = true).toChatMemoryObservation())
        assertNull(base.copy(isEphemeralClearing = true).toChatMemoryObservation())
        assertNull(base.copy(isEphemeral = true).toChatMemoryObservation())
    }
}
