package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageDraft
import com.beykus.beygram.domain.model.OutgoingMedia
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceRecordingSendQueueTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun firstSendFailsAfterSecondWasAcceptedAndEachTakeThenNeedsItsOwnDecision() = runTest {
        val queue = VoiceRecordingSendQueue(this)
        val first = take("first", topic = 10, reply = 100)
        val second = take("second", topic = 20, reply = 200)
        val firstResult = CompletableDeferred<Result<Unit>>()
        val sent = mutableListOf<VoiceRecordingTake>()
        val errors = mutableListOf<Throwable>()
        val ownerFeed = VoiceRecordingClaim("account-a", 1, null)
        val ownerFirst = VoiceRecordingClaim("account-a", 1, 10)
        val ownerSecond = VoiceRecordingClaim("account-a", 1, 20)
        val otherChat = VoiceRecordingClaim("account-a", 2, null)
        val otherAccount = VoiceRecordingClaim("account-b", 1, null)

        val send: suspend (VoiceRecordingTake) -> Result<Unit> = {
            sent += it
            if (sent.size == 1) firstResult.await() else Result.success(Unit)
        }
        val draftReplies = mutableMapOf<Long, Long?>(0L to 100L, 10L to 100L, 20L to 200L)
        val clearOriginReply: (VoiceRecordingTake) -> Unit = {
            if (draftReplies[it.destination.topicId] == it.destination.replyId) draftReplies[it.destination.topicId] = null
        }
        queue.accept(first, previewFirst = false, send, clearOriginReply) { errors += it }
        runCurrent()
        assertTrue(queue.sending.value)
        assertEquals(listOf(first), sent)
        queue.accept(second, previewFirst = false, send, clearOriginReply) { errors += it }
        assertTrue(queue.previews.value.isEmpty())

        val outage = IllegalStateException("fixture send failure")
        firstResult.complete(Result.failure(outage))
        runCurrent()

        assertFalse(queue.sending.value)
        assertEquals(listOf(outage), errors)
        assertEquals(listOf(first), sent)
        assertEquals(listOf(first, second), queue.previews.value.filter(ownerFeed::matches))
        assertEquals(listOf(first), queue.previews.value.filter(ownerFirst::matches))
        assertEquals(listOf(second), queue.previews.value.filter(ownerSecond::matches))
        assertTrue(queue.previews.value.none(otherAccount::matches))
        assertTrue(queue.previews.value.none(otherChat::matches))
        assertFalse(queue.retry(first, ownerSecond, send, { errors += it }))
        assertFalse(queue.retry(first, otherAccount, send, { errors += it }))
        assertFalse(queue.discard(second, otherChat))
        assertFalse(queue.discard(second, ownerFeed)) // Feed is still showing the first take.

        // Retry from the all-messages feed, which has its own draft replying to the same message.
        assertTrue(queue.retry(first, ownerFeed, send) { errors += it })
        assertFalse(queue.retry(first, ownerFeed, send) { errors += it })
        runCurrent()
        assertEquals(listOf(first, first), sent)
        assertEquals(VoiceRecordingDestination("account-a", 1, 10, 100), sent.last().destination)
        assertEquals(mapOf(0L to 100L, 10L to 100L, 20L to 200L), draftReplies)
        assertEquals(listOf(second), queue.previews.value)
        assertFalse(queue.discard(first, ownerFeed)) // A stale dialog must never delete the next take.
        assertTrue(java.io.File(first.media.path).exists())
        assertTrue(java.io.File(second.media.path).exists())

        assertTrue(queue.discard(second, ownerSecond))
        assertFalse(java.io.File(second.media.path).exists())
        assertTrue(java.io.File(first.media.path).exists()) // Same parent proves deletion wasn't recursive.
        assertTrue(queue.previews.value.isEmpty())
    }

    @Test
    fun autoSuccessDoesNotDismissAnIndependentlyCapturedPreview() = runTest {
        val queue = VoiceRecordingSendQueue(this)
        val first = take("sending", topic = 10, reply = 100)
        val second = take("preview", topic = 10, reply = 200)
        val finished = CompletableDeferred<Result<Unit>>()
        val sent = mutableListOf<VoiceRecordingTake>()
        val send: suspend (VoiceRecordingTake) -> Result<Unit> = { sent += it; finished.await() }
        val automaticAccepted = mutableListOf<VoiceRecordingTake>()
        queue.accept(first, previewFirst = false, send, { automaticAccepted += it }) { throw it }
        runCurrent()
        queue.accept(second, previewFirst = true, send, { automaticAccepted += it }) { throw it }
        finished.complete(Result.success(Unit))
        runCurrent()
        assertEquals(listOf(first), sent)
        assertEquals(listOf(first), automaticAccepted)
        assertEquals(listOf(second), queue.previews.value)
    }

    @Test
    fun acceptedSendCompletesAfterDisposalWithoutClearingTheReopenedComposersIdenticalReply() = runTest {
        val queue = VoiceRecordingSendQueue(this)
        val take = take("before-rotation", topic = 10, reply = 100)
        val owner = VoiceRecordingDraftOwner()
        val finished = CompletableDeferred<Result<Unit>>()
        var completed = false
        var attemptedDraftUpdates = 0
        var current = MessageDraft(text = "Before closing", replyToMessageId = 100)
        queue.accept(
            take, previewFirst = false,
            send = { finished.await().also { completed = it.isSuccess } },
            onAutomaticSent = {
                owner.clearMatchingReply(it.destination.replyId) { transform ->
                    attemptedDraftUpdates++
                    current = transform(current)
                }
            },
        ) { throw it }
        runCurrent()
        assertTrue(queue.sending.value)
        owner.dispose()
        val reopened = MessageDraft(text = "Replacement draft", replyToMessageId = 100)
        current = reopened
        finished.complete(Result.success(Unit))
        runCurrent()

        assertTrue(completed)
        assertFalse(queue.sending.value)
        assertTrue(queue.previews.value.isEmpty())
        assertEquals(0, attemptedDraftUpdates)
        assertEquals(reopened, current)
    }

    @Test
    fun liveComposerComparesTheActualReplyInsideTheUpdateBeforeClearing() {
        val owner = VoiceRecordingDraftOwner()
        val changed = MessageDraft(text = "Keep edited draft", replyToMessageId = 101)
        owner.clearMatchingReply(100) { update ->
            assertEquals(changed, update(changed))
            assertEquals(changed.copy(replyToMessageId = null), update(changed.copy(replyToMessageId = 100)))
        }
    }

    private fun take(name: String, topic: Long, reply: Long): VoiceRecordingTake {
        val file = folder.newFile("$name.ogg").apply { writeBytes(byteArrayOf(1)) }
        val media = OutgoingMedia(
            path = file.path, fileName = file.name, mimeType = "audio/ogg", kind = MediaKind.Voice, durationSeconds = 1,
        )
        return VoiceRecordingTake(media, VoiceRecordingDestination("account-a", 1, topic, reply))
    }
}
