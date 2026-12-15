package com.beykus.beygram.ui.screens.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beykus.beygram.domain.model.MessageDraft
import com.beykus.beygram.domain.model.OutgoingMedia
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The destination captured for one voice file. A later composer or retry must not retarget it. */
internal data class VoiceRecordingDestination(
    val accountId: String,
    val chatId: Long,
    val topicId: Long,
    val replyId: Long?,
)

internal class VoiceRecordingTake(val media: OutgoingMedia, val destination: VoiceRecordingDestination)

internal data class VoiceRecordingClaim(val accountId: String, val chatId: Long, val topicId: Long?) {
    fun matches(take: VoiceRecordingTake): Boolean = take.destination.let {
        it.accountId == accountId && it.chatId == chatId && (topicId == null || it.topicId == topicId)
    }
}

/** Main-thread token for optional draft cleanup, deliberately shorter-lived than an accepted send. */
internal class VoiceRecordingDraftOwner {
    private var active = true

    fun dispose() { active = false }

    fun clearMatchingReply(replyId: Long?, updateDraft: ((MessageDraft) -> MessageDraft) -> Unit) {
        if (!active || replyId == null) return
        updateDraft { draft ->
            if (active && draft.replyToMessageId == replyId) draft.copy(replyToMessageId = null) else draft
        }
    }
}

/** Main-thread-owned FIFO; kept outside composition so accepted takes survive rotation. */
internal class VoiceRecordingSendQueue(private val scope: CoroutineScope) {
    private class Attempt(
        val take: VoiceRecordingTake,
        val send: suspend (VoiceRecordingTake) -> Result<Unit>,
        val onFailure: (Throwable) -> Unit,
        val retry: Boolean = false,
        val onAutomaticSent: (VoiceRecordingTake) -> Unit = {},
    )

    private val pending = ArrayDeque<Attempt>()
    private val _previews = MutableStateFlow<List<VoiceRecordingTake>>(emptyList())
    val previews = _previews.asStateFlow()
    private val _sending = MutableStateFlow(false)
    val sending = _sending.asStateFlow()

    fun accept(
        take: VoiceRecordingTake,
        previewFirst: Boolean,
        send: suspend (VoiceRecordingTake) -> Result<Unit>,
        onAutomaticSent: (VoiceRecordingTake) -> Unit,
        onFailure: (Throwable) -> Unit,
    ) {
        val destination = take.destination
        val topic = VoiceRecordingClaim(destination.accountId, destination.chatId, destination.topicId)
        if (previewFirst || _previews.value.any(topic::matches)) {
            _previews.value += take
            return
        }
        pending.addLast(Attempt(take, send, onFailure, onAutomaticSent = onAutomaticSent))
        start()
    }

    fun retry(
        take: VoiceRecordingTake,
        claim: VoiceRecordingClaim,
        send: suspend (VoiceRecordingTake) -> Result<Unit>,
        onFailure: (Throwable) -> Unit,
    ): Boolean {
        if (_sending.value || !ownsPreview(take, claim)) return false
        pending.addLast(Attempt(take, send, onFailure, retry = true))
        start()
        return true
    }

    fun discard(take: VoiceRecordingTake, claim: VoiceRecordingClaim): Boolean {
        if (_sending.value || !ownsPreview(take, claim)) return false
        val file = File(take.media.path)
        if (file.exists() && !file.delete()) return false
        file.parentFile?.delete() // Only prune an empty directory; never delete another take.
        _previews.value = _previews.value.filterNot { it === take }
        return true
    }

    private fun ownsPreview(take: VoiceRecordingTake, claim: VoiceRecordingClaim): Boolean =
        claim.matches(take) && _previews.value.firstOrNull(claim::matches) === take

    private fun start() {
        if (_sending.value) return
        _sending.value = true
        scope.launch {
            try {
                while (pending.isNotEmpty()) {
                    val attempt = pending.removeFirst()
                    val failure = try {
                        attempt.send(attempt.take).exceptionOrNull()
                    } catch (cancelled: CancellationException) {
                        // Never turn structured cancellation of the owner into a reported send error.
                        // A request-level cancellation while the owner is alive is still recoverable.
                        currentCoroutineContext().ensureActive()
                        cancelled
                    } catch (error: Exception) {
                        error
                    }
                    if (failure != null) {
                        // A failed send is the only one attempted. Keep each later take with its own
                        // destination and require a new explicit Send or Discard, not an implicit replay.
                        val waiting = pending.map { it.take }
                        pending.clear()
                        _previews.value = if (attempt.retry) _previews.value + waiting
                        else listOf(attempt.take) + waiting + _previews.value
                        attempt.onFailure(failure)
                        return@launch
                    }
                    if (attempt.retry) {
                        // A recovered send can be triggered by the all-messages feed or another
                        // composer instance. Completion never edits that composer's draft.
                        _previews.value = _previews.value.filterNot { it === attempt.take }
                    } else {
                        attempt.onAutomaticSent(attempt.take)
                    }
                }
            } finally {
                _sending.value = false
            }
        }
    }
}

/** Owns finalized voice files while the chat composition is recreated. */
internal class ChatRecordingRecoveryViewModel : ViewModel() {
    val processingScope: CoroutineScope get() = viewModelScope
    val voiceSends = VoiceRecordingSendQueue(viewModelScope)
}
