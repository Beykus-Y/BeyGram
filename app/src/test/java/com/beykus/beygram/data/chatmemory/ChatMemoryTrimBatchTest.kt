package com.beykus.beygram.data.chatmemory

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatMemoryTrimBatchTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var store: ChatMemoryStore

    @Before
    fun open() {
        val context = RuntimeEnvironment.getApplication()
        store = ChatMemoryStore(ChatMemoryDatabase(context, File(folder.root, "memory.db").path))
    }

    @After
    fun close() {
        store.close()
    }

    @Test
    fun aSeriesOfBatchesCountsTheBytesItRemoved() {
        observeMessages(1L..9L)
        val initial = store.usage().bytes
        assertEquals(9 * MESSAGE_BYTES, initial)
        var usageReads = 0

        val removed = store.trim(
            limitBytes = initial - 5 * MESSAGE_BYTES,
            batchSize = 2,
            onUsageRead = { usageReads++ }
        )

        assertEquals(5, removed)
        // One read before the first batch, one check before the trim stops: no whole-store aggregate per batch.
        assertEquals(2, usageReads)
        assertEquals(4 * MESSAGE_BYTES, store.usage().bytes)
        (1L..5L).forEach { assertNull(store.memorized(CHAT, it)) }
        (6L..9L).forEach { assertNotNull(store.memorized(CHAT, it)) }
    }

    @Test
    fun batchesKeepTheOldPrioritiesAndStopAtTheExactThreshold() {
        observeMessages(1L..9L)
        store.markDeleted(CHAT, listOf(7L, 8L, 9L), fallback = emptyMap(), nowMillis = 100)
        val initial = store.usage().bytes
        var usageReads = 0

        val removed = store.trim(
            limitBytes = initial - 5 * MESSAGE_BYTES,
            batchSize = 2,
            onUsageRead = { usageReads++ }
        )

        assertEquals(5, removed)
        assertEquals(2, usageReads)
        assertEquals(4, store.usage().messages)
        // Undeleted messages go first, oldest seen first. The newest undeleted one survives at the exact threshold.
        (1L..5L).forEach { assertNull(store.memorized(CHAT, it)) }
        assertNotNull(store.memorized(CHAT, 6L))
        // Messages the other side deleted are untouched, together with their deletion time.
        assertEquals(listOf(7L, 8L, 9L), store.deletedMessages(CHAT, 1L, Long.MAX_VALUE).map { it.messageId })
    }

    @Test
    fun deletedMessagesFollowTheirDeletionOrderAcrossBatches() {
        observeMessages(1L..8L)
        // Three undeleted messages and five deleted ones. Deletions arrive out of id order, so only deleted_at may decide
        // which deleted message goes first.
        store.markDeleted(CHAT, listOf(6L), fallback = emptyMap(), nowMillis = 300)
        store.markDeleted(CHAT, listOf(4L), fallback = emptyMap(), nowMillis = 100)
        store.markDeleted(CHAT, listOf(8L), fallback = emptyMap(), nowMillis = 500)
        store.markDeleted(CHAT, listOf(5L), fallback = emptyMap(), nowMillis = 200)
        store.markDeleted(CHAT, listOf(7L), fallback = emptyMap(), nowMillis = 400)
        val initial = store.usage().bytes
        var usageReads = 0

        // Three undeleted (1..3) and the two oldest deletions (4, then 5) go; 6..8 stay.
        val removed = store.trim(
            limitBytes = initial - 5 * MESSAGE_BYTES,
            batchSize = 2,
            onUsageRead = { usageReads++ }
        )

        assertEquals(5, removed)
        assertEquals(2, usageReads)
        (1L..5L).forEach { assertNull(store.memorized(CHAT, it)) }
        assertEquals(listOf(6L, 7L, 8L), store.deletedMessages(CHAT, 1L, Long.MAX_VALUE).map { it.messageId })
    }

    private fun observeMessages(ids: LongRange) {
        for (id in ids) {
            store.observe(listOf(observation(id)), nowMillis = id)
        }
    }

    private fun observation(messageId: Long) = MemoryObservation(
        chatId = CHAT,
        messageId = messageId,
        isOutgoing = false,
        dateSeconds = 1_700_000_000L + messageId,
        senderId = 7L,
        senderName = "Anna",
        snapshot = MemorySnapshot("m", hasAttachment = false)
    )

    private companion object {
        const val CHAT = 100L
        // ROW_OVERHEAD_BYTES + the one-byte text + "Anna".
        const val MESSAGE_BYTES = 64L + 1L + 4L
    }
}
