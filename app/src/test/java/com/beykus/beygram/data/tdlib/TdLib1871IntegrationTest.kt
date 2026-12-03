package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.BotButton
import com.beykus.beygram.domain.model.BotButtonKind
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.GiftChatContent
import com.beykus.beygram.domain.model.GiftChatKind
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageSendState
import kotlinx.coroutines.runBlocking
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
    fun `mutation gate drops stale GetMessage refresh after regular content update or new overlay or delete`() {
        val gate = TdEphemeralMutationGate(maxEntries = 3)
        val store = MessageHistoryStore()
        val initial = ChatMessage(id = 10L, chatId = 1L, text = "overlay", time = "12:00", isOutgoing = false, isEphemeral = true, hasEphemeralOverlay = true)
        store.put(initial)

        // 1. Clear -> delayed GetMessage(old A) -> UpdateMessageContent(B) -> A arrives -> B preserved
        val clearRev1 = gate.beginClear(1L, 10L) {
            store.update(1L, 10L, ::clearEphemeralProjection)
        }
        gate.mutate(1L, 10L) {
            store.update(1L, 10L) { it.copy(text = "regular B", isEphemeral = false, isEphemeralClearing = false) }
        }
        val staleOldA = ChatMessage(id = 10L, chatId = 1L, text = "stale A", time = "12:00", isOutgoing = false)
        assertFalse(gate.applyRefreshIfCurrent(1L, 10L, clearRev1) {
            store.update(1L, 10L) { staleOldA }
        })
        assertEquals("regular B", store.observe(1L).value.messages.single().text)

        // 2. Clear -> delayed GetMessage -> new overlay C -> delayed refresh dropped
        val clearRev2 = gate.beginClear(1L, 10L) {
            store.update(1L, 10L, ::clearEphemeralProjection)
        }
        gate.mutate(1L, 10L) {
            store.update(1L, 10L) { it.copy(text = "overlay C", isEphemeral = true, hasEphemeralOverlay = true, isEphemeralClearing = false) }
        }
        assertFalse(gate.applyRefreshIfCurrent(1L, 10L, clearRev2) {
            store.update(1L, 10L) { staleOldA }
        })
        assertEquals("overlay C", store.observe(1L).value.messages.single().text)

        // 3. Delete invalidates pending clear
        val clearRev3 = gate.beginClear(1L, 10L) {}
        gate.invalidate(1L, listOf(10L))
        assertFalse(gate.applyRefreshIfCurrent(1L, 10L, clearRev3) {})

        // 4. Bounded eviction
        for (id in 100L..105L) {
            gate.mutate(1L, id) {}
        }
        assertTrue(gate.trackedCount() <= 3)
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
