package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.design.ComposerVariant
import com.beykus.beygram.ui.design.signatureChrome
import com.beykus.beygram.ui.design.HairlineEdge
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.*
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.SurfaceTreatment
import com.beykus.beygram.ui.design.TopBarVariant
import com.beykus.beygram.ui.design.GlassEdge
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.components.noticeIconTint
import com.beykus.beygram.ui.components.NoticeTone
import com.beykus.beygram.ui.components.GlassNotice
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.design.squareSendButton
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.ChatTopPanelLayout
import com.beykus.beygram.data.appearance.MessageAnimationConfig
import com.beykus.beygram.data.appearance.MessageAnimationPreset
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.deeplink.copyableMessageLinks
import com.beykus.beygram.domain.model.*
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.domain.search.appendDistinctBy
import com.beykus.beygram.domain.search.isCurrentChatSearch
import com.beykus.beygram.domain.search.nextChatSearchCursor
import com.beykus.beygram.data.media.VideoMessageSettingsStore
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.data.settings.AppLocale
import com.beykus.beygram.data.settings.ChatOverridesStore
import com.beykus.beygram.data.settings.ForumNavigationMode
import com.beykus.beygram.data.settings.TranslationSettingsStore
import com.beykus.beygram.data.settings.translationTargetLanguage
import com.beykus.beygram.playback.CoexistenceAction
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackQueueSource
import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.ui.screens.music.AddToPlaylistSheet
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.components.LocalWindowLayout
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.motionEntrance
import com.beykus.beygram.ui.motion.fadeEnter
import com.beykus.beygram.ui.motion.fadeExit
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.motion.rememberMotionInstant
import com.beykus.beygram.ui.motion.scrollToItemRespectingMotion
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import com.beykus.beygram.ui.screens.playback.PlayerExpansion
import com.beykus.beygram.ui.screens.playback.receiptsAllowedOf
import com.beykus.beygram.ui.text.resolve
import com.beykus.beygram.ui.text.userMessage
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The composer's send path, moved out of ChatScreen (#1238 A-1). The logic is the same as the local functions it
 * replaces: a send checks paid text, takes the stealth and delay routes, queues the text or sends it, and clears the draft
 * only if it is still the one sent. The screen's state is passed in: [MutableState] holders are written here, and
 * reads that the old closures made live go through providers. A controller is built on each composition, so values that
 * were plain captures stay the composition's own, as they were for the local functions.
 */
internal class ChatComposerSendController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val chat: ChatPreview,
    private val conversation: ConversationRepository,
    private val accountId: String,
    private val forumTopicId: Long,
    private val sendForumTopicId: Long,
    private val history: ChatHistory,
    private val messageAnimations: MessageAnimationConfig,
    private val allowViewOnce: Boolean,
    private val secretChatClosed: Boolean,
    private val queueStorageFailureText: String,
    private val composerDraftState: State<MessageDraft>,
    private val sendingState: MutableState<Boolean>,
    private val errorState: MutableState<String?>,
    private val pendingStickerState: MutableState<OutgoingMedia?>,
    private val paidTextConfirmationState: MutableState<PaidTextConfirmation?>,
    private val sendWaitingForDelayState: MutableState<HeldDelayedSend?>,
    private val paidTextContextProvider: () -> Triple<ConversationRepository, Long, Long>,
    private val paidTextDestinationProvider: () -> PaidTextDestination,
    private val isCurrentSendOptions: () -> Boolean,
    private val editIdProvider: () -> Long?,
    private val inlineSendingProvider: () -> Boolean,
    private val botKeyboardProvider: () -> BotKeyboard?,
    private val textLimit: () -> Int,
    private val noteLocalSend: () -> Unit,
    private val updateDraft: ((MessageDraft) -> MessageDraft) -> Unit,
    private val retryLocalTextAttempt: (Long, Boolean) -> Unit,
    private val quoteState: ChatQuoteState,
    private val attachments: AttachmentState,
    private val composerLaunch: ComposerLaunchState,
    private val textSendQueue: TextSendQueue,
    private val textSendScopeKey: TextSendScopeKey,
    private val delayed: DelayedSendController,
) {
    // Accessors keep the moved code reading the way it did when these were ChatScreen locals.
    private val composerDraft: MessageDraft get() = composerDraftState.value
    private val draft: String get() = composerDraft.text
    private val draftEntities get() = composerDraft.entities
    private val replyId get() = composerDraft.replyToMessageId
    private val messages = history.messages
    private val editId: Long? get() = editIdProvider()
    private val inlineSending: Boolean get() = inlineSendingProvider()
    private val botKeyboard: BotKeyboard? get() = botKeyboardProvider()
    private val paidTextContext get() = paidTextContextProvider()
    private val paidTextDestination get() = paidTextDestinationProvider()
    private var sending: Boolean
        get() = sendingState.value
        set(value) { sendingState.value = value }
    private var error: String?
        get() = errorState.value
        set(value) { errorState.value = value }
    private var pendingSticker: OutgoingMedia?
        get() = pendingStickerState.value
        set(value) { pendingStickerState.value = value }
    private var paidTextConfirmation: PaidTextConfirmation?
        get() = paidTextConfirmationState.value
        set(value) { paidTextConfirmationState.value = value }
    private var sendWaitingForDelay: HeldDelayedSend?
        get() = sendWaitingForDelayState.value
        set(value) { sendWaitingForDelayState.value = value }

    /**
     * Sends the current text draft or prepared attachments with [options]. The send-options menu is one-shot:
     * the choice applies to this send only and is not kept for the next one.
     */
    fun sendCurrentDraft(options: MessageSendOptions, priceChecked: Boolean = false) {
        if (secretChatClosed || editId != null || inlineSending || sending || paidTextConfirmation != null || textSendQueue.isComposerWriting(textSendScopeKey)) return
        // Check ordinary private and group text (including explicit forum topics).
        // Other content continues to carry zero Stars authorization.
        if (!priceChecked && com.beykus.beygram.domain.model.supportsPaidTextQuote(chat) &&
            pendingSticker == null && !attachments.active && draft.isNotBlank()) {
            val submitted = composerDraft
            val target = Triple(conversation, chat.id, sendForumTopicId)
            val destination = paidTextDestination
            sending = true
            scope.launch {
                var ordinary = false
                try {
                    // If the read fails, TDLib can still accept a regular message with a zero Stars authorization.
                    // Never translate a failed lookup into permission to spend.
                    val price = conversation.paidTextPrice(chat.id).getOrNull()
                    if (paidTextContext != target || paidTextDestination != destination || composerDraft != submitted || attachments.active || pendingSticker != null) return@launch
                    if (price == null || price <= 0L) {
                        ordinary = true
                    } else {
                        if (options.scheduledAtSeconds != null || conversation.stealthHoldsSends()) {
                            error = context.getString(R.string.stealth_schedule_unavailable_paid)
                            return@launch
                        }
                        val balance = conversation.starBalance().getOrElse {
                            error = it.userMessage(context, R.string.stars_load_error)
                            return@launch
                        }
                        if (paidTextContext != target || paidTextDestination != destination || composerDraft != submitted || attachments.active || pendingSticker != null) return@launch
                        paidTextConfirmation = PaidTextConfirmation(submitted, price, balance, options.disableNotification, destination, options.disableLinkPreview)
                    }
                } finally {
                    sending = false
                }
                if (ordinary && paidTextContext == target && paidTextDestination == destination && composerDraft == submitted && !attachments.active && pendingSticker == null) {
                    sendCurrentDraft(options, priceChecked = true)
                }
            }
            return
        }
        // Everything below sends: text, attachments, stickers and the paid path that came back here after its check.
        noteLocalSend()
        pendingSticker?.let { sticker ->
            pendingSticker = null
            attachments.sendStickerWithOptions(sticker, options, isCurrentSendOptions)
            return
        }
        // View-once is selected in the attachment panel; scheduling or groups silently drop the flag instead of
        // producing a TDLib error, and the composer hides those paths for view-once media.
        val quotedOptions = quoteState.applyTo(options, replyId)
        val effectiveOptions = if (attachments.active) {
            quotedOptions.copy(viewOnce = attachments.viewOnce && ViewOncePolicy.canSend(attachments.pending, isPrivateChat = allowViewOnce, isSecretChat = chat.isSecret, scheduled = quotedOptions.scheduledAtSeconds != null))
        } else quotedOptions
        if (attachments.active) {
            attachments.send(
                draft, draftEntities, replyId, sendForumTopicId, effectiveOptions,
                onCaptionConsumed = { sentCaption -> updateDraft { it.withAttachmentCaptionConsumed(sentCaption) } },
                onReplyConsumed = { sentReplyId ->
                    quoteState.clearFor(sentReplyId)
                    updateDraft { it.withAttachmentReplyConsumed(sentReplyId) }
                }
            )
            return
        }
        val outgoingAnimation = messageAnimations.direction(outgoing = true)
        val outgoing = composerLaunchPayload(draft, draftEntities, textLimit())
        // Stealth mode requires Telegram's scheduled queue (#541). Local delay is separate and is skipped even for
        // an invalid legacy stealth lead, which the repository refuses instead of sending normally.
        val stealthScheduled = stealthWillSchedule(conversation, effectiveOptions)
        val stealthHolds = effectiveOptions.scheduledAtSeconds == null && conversation.stealthHoldsSends()
        // A delayed text is stored first and only then cleared from the composer. A bot's forced reply is always sent directly.
        val delayable = !stealthScheduled && !stealthHolds && !effectiveOptions.sendNowConsent && botKeyboard?.forceReply != true
        when (if (delayable) delayed.route(outgoing.text, effectiveOptions) else DelayedSendRoute.SendNow) {
            // The delay is not read yet: the text waits for it, instead of going out as if no delay were set.
            DelayedSendRoute.Hold -> { sendWaitingForDelay = HeldDelayedSend(effectiveOptions, composerDraft); return }
            DelayedSendRoute.Queue -> {
                // Only the text that was stored leaves the composer: text typed while the write ran stays.
                // Snapshot now: draft is a live derived state, and the callback runs after the write.
                val storedText = draft
                val storedReplyId = replyId
                delayed.enqueue(outgoing.text, outgoing.entities, replyId, sendForumTopicId, effectiveOptions, onQueued = {
                    quoteState.clearFor(storedReplyId)
                    updateDraft { current -> draftAfterDelayedQueue(current, storedText = storedText) }
                })
                return
            }
            DelayedSendRoute.SendNow -> Unit
        }
        if (effectiveOptions.scheduledAtSeconds == null && !stealthScheduled) {
            if (outgoing.text.isBlank()) return
            val replySnapshot = replyId
            val replyPreviewSnapshot = replySnapshot?.let { id ->
                val target = messages.firstOrNull { it.id == id }
                MessageReply(
                    chatId = chat.id,
                    messageId = id,
                    text = target?.text?.takeIf { it.isNotBlank() }?.let { com.beykus.beygram.domain.UiText.Raw(it) }
                        ?: com.beykus.beygram.domain.UiText.Res(R.string.chat_message),
                    senderName = target?.senderName?.ifBlank {
                        if (target.isOutgoing) context.getString(R.string.chat_you) else chat.title
                    } ?: ""
                )
            }
            val forceReplyId = botKeyboard?.takeIf { it.forceReply }?.messageId
            val launch = if (messageAnimations.enabled && outgoingAnimation.preset == MessageAnimationPreset.ComposerLaunch) {
                composerLaunch.start(outgoing, replySnapshot, history.liveArrivalSequence, outgoingAnimation.tuning.speed)
            } else null
            val timeLabel = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            val baselineSeq = history.liveArrivalSequence
            error = null
            val submittedDraft = composerDraft
            textSendQueue.launchComposerWrite(textSendScopeKey) {
                try {
                    val attempt = textSendQueue.enqueue(
                        scopeKey = textSendScopeKey,
                        text = outgoing.text,
                        entities = outgoing.entities,
                        replyToMessageId = replySnapshot,
                        replyPreview = replyPreviewSnapshot,
                        options = effectiveOptions,
                        baselineSequence = baselineSeq,
                        timeLabel = timeLabel,
                        dismissForceReplyMessageId = forceReplyId,
                        // Fixed when the text is queued: a feed text goes to the reply's topic or General, whatever the composer does next.
                        destinationTopicId = sendForumTopicId,
                        execute = { attempt -> executeTextSendAttempt(conversation, attempt) },
                        onSuccess = {
                            launch?.awaitingSend = false
                        },
                        onFailure = { attempt, failure ->
                            launch?.awaitingSend = false
                            launch?.let(composerLaunch::cancel)
                            attachments.stealthFallback.offer(failure) {
                                retryLocalTextAttempt(attempt.attemptId, true)
                            }
                        },
                        formatError = { it.userMessage(context, R.string.err_chat_send_failed) }
                    )
                    launch?.localAttemptId = attempt.attemptId
                    launch?.message = attempt.toChatMessage()
                    launch?.awaitingSend = false
                } catch (_: TextSendStorageException) {
                    launch?.awaitingSend = false
                    launch?.let(composerLaunch::cancel)
                    error = queueStorageFailureText
                    return@launchComposerWrite
                }
                var clearedDraft = false
                updateDraft { current ->
                    if (current == submittedDraft) {
                        clearedDraft = true
                        MessageDraft()
                    } else current
                }
                if (clearedDraft) quoteState.clearFor(replySnapshot)
                launch?.let(composerLaunch::releaseDraft)
            }
            return
        }
        // A scheduled message is not in the chat yet, so it must not run the Composer Launch animation.
        val submitted = composerDraft
        sending = true; error = null
        scope.launch {
            try {
                val result = conversation.sendMessage(
                    chat.id, outgoing.text, replyId, outgoing.entities, forumTopicId = sendForumTopicId,
                    clearDraft = false, options = effectiveOptions
                )
                if (result.isSuccess) {
                    var clearedDraft = false
                    updateDraft { current ->
                        if (current == submitted) {
                            clearedDraft = true
                            MessageDraft()
                        } else current
                    }
                    if (clearedDraft) quoteState.clearFor(submitted.replyToMessageId)
                    botKeyboard?.takeIf { it.forceReply }?.let { conversation.dismissBotKeyboard(chat.id, it.messageId) }
                    if (effectiveOptions.scheduledAtSeconds != null) {
                        Toast.makeText(context, context.getString(R.string.chat_schedule_success), Toast.LENGTH_SHORT).show()
                    } else if (stealthScheduled) {
                        showStealthScheduledNotice(context)
                    }
                } else if (!attachments.stealthFallback.offer(result.exceptionOrNull()) { sendCurrentDraft(effectiveOptions.copy(sendNowConsent = true)) }) {
                    error = result.exceptionOrNull()?.userMessage(context, R.string.err_chat_send_failed)
                }
            } finally {
                sending = false
            }
        }
    }

    /**
     * Runs when the account's delay has been read ([DelayedSendController.ready]). A send held meanwhile goes through
     * [sendCurrentDraft] if the composer still holds the text that was sent. An edit made meanwhile cancels it: nothing
     * else goes out, and the composer keeps what is there.
     */
    fun resumeHeldSendIfReady() {
        val held = sendWaitingForDelay
        if (delayed.ready && held != null) {
            sendWaitingForDelay = null
            if (!heldSendStillMatches(held.draft, composerDraft, attachments.active, pendingSticker != null)) {
                Toast.makeText(context, R.string.delayed_send_edited_while_waiting, Toast.LENGTH_LONG).show()
            } else if (draft.isNotBlank()) {
                sendCurrentDraft(held.options)
            }
        }
    }
}
