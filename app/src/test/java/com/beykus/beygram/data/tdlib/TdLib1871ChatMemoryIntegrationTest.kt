package com.beykus.beygram.data.tdlib

import com.beykus.beygram.data.chatmemory.ChatMemoryChatFacts
import com.beykus.beygram.data.chatmemory.ChatMemoryRecorder
import com.beykus.beygram.data.chatmemory.ChatMemoryStore
import com.beykus.beygram.data.chatmemory.MemoryObservation
import com.beykus.beygram.data.chatmemory.MemorySnapshot
import com.beykus.beygram.data.settings.ChatMemorySettingsStore
import com.beykus.beygram.domain.model.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TdLib1871ChatMemoryIntegrationTest {
    private val context = RuntimeEnvironment.getApplication()
    private val accountId = "tdlib1871-cm-${UUID.randomUUID()}"
    private val settings = ChatMemorySettingsStore.forAccount(context, accountId)
    private val recorder = ChatMemoryRecorder(
        context = context,
        accountId = accountId,
        settings = settings,
        factsOf = { ChatMemoryChatFacts(isSecret = false, hasProtectedContent = false, hasAutoDeleteTimer = false) },
        onVersionsKept = {}
    )

    @After
    fun tearDown() {
        ChatMemoryStore.deleteAccountFiles(context, accountId)
        ChatMemorySettingsStore.releaseAccount(accountId)
    }

    @Test
    fun `offscreen update is fail closed`() = runBlocking {
        settings.update { it.copy(enabled = true) }
        val chatId = 500L
        val messageId = 10L

        // Pre-seed an earlier saved version in real ChatMemoryStore; UI stores remain EMPTY (off-screen!).
        recorder.recordSeen(
            listOf(
                MemoryObservation(
                    chatId = chatId,
                    messageId = messageId,
                    isOutgoing = false,
                    dateSeconds = 1_700_000_000L,
                    senderId = 7L,
                    senderName = "Anna",
                    snapshot = MemorySnapshot("initial version", hasAttachment = false)
                )
            )
        )
        recorder.trimAndWait()
        assertEquals(1, recorder.usage().messages)
        assertEquals(0, recorder.versions(chatId, messageId).size)

        val mainStore = MessageHistoryStore()
        val forumStore = MessageHistoryStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var nextFetch: suspend (Long, Long) -> TdApi.Message = { _, _ -> throw RuntimeException("boom") }
        var recordedCalls = 0

        try {
            val coordinator = TdEphemeralMessageCoordinator(
                gate = TdEphemeralMutationGate(),
                scope = scope,
                updateStores = { cId, mId, transform ->
                    mainStore.update(cId, mId, transform)
                    forumStore.update(cId, mId, transform)
                },
                fetchMessage = { cId, mId -> nextFetch(cId, mId) },
                mapMessage = { msg ->
                    ChatMessage(
                        id = msg.id,
                        chatId = msg.chatId,
                        text = (msg.content as TdApi.MessageText).text.text,
                        time = "12:00",
                        isOutgoing = false,
                        canBeSaved = msg.effectiveCanBeSaved()
                    )
                },
                snapshotOf = { content ->
                    val text = (content as? TdApi.MessageText)?.text?.text
                    text?.let { MemorySnapshot(it, hasAttachment = false) }
                },
                keepsChatMemory = { recorder.keeps(it) },
                recordChatMemoryChange = { cId, mId, snap ->
                    recordedCalls++
                    recorder.recordChange(cId, mId, snap)
                }
            )

            // 1. Authoritative fetch fails -> fail-closed (must NOT record!)
            coordinator.onMessageContent(
                chatId = chatId,
                messageId = messageId,
                newContentTransform = { it },
                snapshot = MemorySnapshot("error edit", hasAttachment = false)
            )
            recorder.trimAndWait()
            assertEquals(0, recorder.versions(chatId, messageId).size)

            // 2. Authoritative fetch returns canBeSaved = false -> must NOT record!
            nextFetch = { cId, mId ->
                TdApi.Message().apply {
                    id = mId
                    this.chatId = cId
                    canBeSaved = false
                    content = TdApi.MessageText(TdApi.FormattedText("restricted", emptyArray()), null, null)
                }
            }
            coordinator.onMessageContent(
                chatId = chatId,
                messageId = messageId,
                newContentTransform = { it },
                snapshot = MemorySnapshot("restricted", hasAttachment = false)
            )
            recorder.trimAndWait()
            assertEquals(0, recorder.versions(chatId, messageId).size)

            // 3. Authoritative fetch returns ephemeral overlay -> must NOT record!
            nextFetch = { cId, mId ->
                TdApi.Message().apply {
                    id = mId
                    this.chatId = cId
                    canBeSaved = true
                    content = TdApi.MessageText(TdApi.FormattedText("base", emptyArray()), null, null)
                    ephemeralContent = TdApi.EphemeralMessageContent(
                        false,
                        true,
                        TdApi.MessageText(TdApi.FormattedText("ephemeral", emptyArray()), null, null),
                        null
                    )
                }
            }
            coordinator.onMessageContent(
                chatId = chatId,
                messageId = messageId,
                newContentTransform = { it },
                snapshot = MemorySnapshot("ephemeral", hasAttachment = false)
            )
            recorder.trimAndWait()
            assertEquals(0, recorder.versions(chatId, messageId).size)

            // 4. Authoritative fetch confirms normal savable message -> DOES record authoritative snapshot!
            nextFetch = { cId, mId ->
                TdApi.Message().apply {
                    id = mId
                    this.chatId = cId
                    canBeSaved = true
                    content = TdApi.MessageText(TdApi.FormattedText("authoritative normal edit", emptyArray()), null, null)
                }
            }
            coordinator.onMessageContent(
                chatId = chatId,
                messageId = messageId,
                newContentTransform = { it },
                snapshot = MemorySnapshot("older snapshot", hasAttachment = false)
            )
            recorder.trimAndWait()
            assertEquals(1, recordedCalls)
            val versions = recorder.versions(chatId, messageId)
            assertEquals(1, versions.size)
            assertEquals("initial version", versions.single().text)

            // 5. Controlled interleaving: off-screen fetch in flight -> delete/overlay/reset invalidates -> must NOT enqueue!
            val inFlight1 = kotlinx.coroutines.CompletableDeferred<TdApi.Message>()
            nextFetch = { _, _ -> inFlight1.await() }
            coordinator.onMessageContent(
                chatId = chatId,
                messageId = messageId,
                newContentTransform = { it },
                snapshot = MemorySnapshot("raced edit", hasAttachment = false)
            )
            coordinator.onDeleteMessages(chatId, listOf(messageId))
            inFlight1.complete(TdApi.Message().apply {
                id = messageId
                this.chatId = chatId
                canBeSaved = true
                content = TdApi.MessageText(TdApi.FormattedText("raced edit", emptyArray()), null, null)
            })
            kotlinx.coroutines.yield()
            recorder.trimAndWait()
            assertEquals(1, recordedCalls)

            val inFlight2 = kotlinx.coroutines.CompletableDeferred<TdApi.Message>()
            nextFetch = { _, _ -> inFlight2.await() }
            coordinator.onMessageContent(
                chatId = chatId,
                messageId = messageId,
                newContentTransform = { it },
                snapshot = MemorySnapshot("raced overlay", hasAttachment = false)
            )
            coordinator.onEphemeralOverlay(chatId, messageId) { it.copy(isEphemeral = true, hasEphemeralOverlay = true, canBeSaved = false) }
            inFlight2.complete(TdApi.Message().apply {
                id = messageId
                this.chatId = chatId
                canBeSaved = true
                content = TdApi.MessageText(TdApi.FormattedText("raced overlay", emptyArray()), null, null)
            })
            kotlinx.coroutines.yield()
            recorder.trimAndWait()
            assertEquals(1, recordedCalls)
        } finally {
            scope.cancel()
        }
    }
}
