package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.design.ComposerVariant
import com.beykus.beygram.ui.design.signatureChrome
import com.beykus.beygram.ui.design.HairlineEdge
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateContentSize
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
import androidx.compose.material.icons.rounded.GraphicEq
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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

/**
 * Immutable snapshot of what the bottom composer reads from ChatScreen. Writes go through the event lambdas
 * of [ChatComposerSection]; the object-typed fields are the same instances ChatScreen owns.
 */
internal data class ChatComposerSectionState(
    val chat: ChatPreview,
    val info: ProfileInfo?,
    val history: ChatHistory,
    val messages: List<ChatMessage>,
    val conversation: ConversationRepository,
    val accountId: String,
    val forumTopicId: Long,
    val sendForumTopicId: Long,
    val feedSendTarget: ForumFeedSendTarget?,
    val observeFile: (Int) -> StateFlow<MediaFileState>,
    val onDownloadFile: (Int) -> Unit,
    val allowViewOnce: Boolean,
    val replyId: Long?,
    val replyFocusRequest: Int,
    val draft: String,
    val draftEntities: List<MessageTextEntity>,
    val quoteState: ChatQuoteState,
    val editDraft: ChatMessageEditDraft?,
    val editMessage: ChatMessage?,
    val editLimit: Int,
    val editError: String?,
    val editBusy: Boolean,
    val hidingComposerForLaunch: Boolean,
    val sending: Boolean,
    val inlineSending: Boolean,
    val textQueueWriting: Boolean,
    val attachments: AttachmentState,
    val limits: MessageLimits,
    val secretChatClosed: Boolean,
    val canPostHere: Boolean,
    val stickerPanelOpen: Boolean,
    val stickerPanelKeyboardHeight: Float,
    val botCommandMenu: BotCommandMenu?,
    val botKeyboard: BotKeyboard?,
    val typingNames: List<String>,
    val deleting: Boolean,
    val searching: Boolean,
    val selectionMode: Boolean,
    val actionMessage: ChatMessage?,
    val messageActions: ChatMessageActionsState,
    val scope: CoroutineScope,
    val composerCursor: ComposerCursor,
    val composerLaunch: ComposerLaunchState,
    val composerSend: ChatComposerSendController,
    val sendGuard: StealthSendGuard,
    val delayed: DelayedSendController,
    val audioNote: AudioNoteRecorder,
    val videoNote: VideoNoteRecorder,
    val recordingSettings: VideoMessageSettingsStore,
    val recordingMode: ComposerRecordingMode
)

@Composable
internal fun ChatComposerSection(
    state: ChatComposerSectionState,
    setError: (String?) -> Unit,
    setInlineSending: (Boolean) -> Unit,
    setBotCommandMenuOpen: (Boolean) -> Unit,
    setStickerPanelOpen: (Boolean) -> Unit,
    setStickerPanelKeyboardHeight: (Float) -> Unit,
    onReplyFocusRequest: () -> Unit,
    setSendOptionsOpen: (Boolean) -> Unit,
    setPendingSticker: (OutgoingMedia) -> Unit,
    setEditText: (String) -> Unit,
    setEditEntities: (List<MessageTextEntity>) -> Unit,
    typedDraft: (String) -> Unit,
    updateDraft: ((MessageDraft) -> MessageDraft) -> Unit,
    clearReply: () -> Unit,
    closeEdit: () -> Unit,
    onSubmitEdit: () -> Unit,
    startRecording: () -> Unit,
    dictation: ChatDictation,
    requestBotWebApp: (String, Long, Long, BotWebAppSource, String) -> Unit,
    editComposerText: ((String, TextRange) -> ComposerTextEdit) -> Unit,
    closeActions: () -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val chatGlass = design.usesGlassPanels
    val floatingComposer = design.navigationFloating
    val compactChrome = LocalWindowLayout.current.heightCompact
    val context = LocalContext.current
    val imeInsets = WindowInsets.ime
    val imeDensity = LocalDensity.current
    val bottomSystemInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val chat = state.chat
    val info = state.info
    val history = state.history
    val messages = state.messages
    val conversation = state.conversation
    val accountId = state.accountId
    val forumTopicId = state.forumTopicId
    val sendForumTopicId = state.sendForumTopicId
    val feedSendTarget = state.feedSendTarget
    val observeFile = state.observeFile
    val onDownloadFile = state.onDownloadFile
    val allowViewOnce = state.allowViewOnce
    val replyId = state.replyId
    val replyFocusRequest = state.replyFocusRequest
    val draft = state.draft
    val draftEntities = state.draftEntities
    val quoteState = state.quoteState
    val editDraft = state.editDraft
    val editMessage = state.editMessage
    val editLimit = state.editLimit
    val editError = state.editError
    val editBusy = state.editBusy
    val hidingComposerForLaunch = state.hidingComposerForLaunch
    val sending = state.sending
    val inlineSending = state.inlineSending
    val textQueueWriting = state.textQueueWriting
    val attachments = state.attachments
    val limits = state.limits
    val secretChatClosed = state.secretChatClosed
    val canPostHere = state.canPostHere
    val stickerPanelOpen = state.stickerPanelOpen
    val stickerPanelKeyboardHeight = state.stickerPanelKeyboardHeight
    val botCommandMenu = state.botCommandMenu
    val botKeyboard = state.botKeyboard
    val typingNames = state.typingNames
    val deleting = state.deleting
    val searching = state.searching
    val selectionMode = state.selectionMode
    val actionMessage = state.actionMessage
    val messageActions = state.messageActions
    val scope = state.scope
    val composerCursor = state.composerCursor
    val composerLaunch = state.composerLaunch
    val composerSend = state.composerSend
    val sendGuard = state.sendGuard
    val delayed = state.delayed
    val audioNote = state.audioNote
    val videoNote = state.videoNote
    val recordingSettings = state.recordingSettings
    val recordingMode = state.recordingMode
    val dictationUi = dictation.ui.value
    val dictationActive = dictationUi.isActive
    val dictationReview = dictationUi.phase == DictationPhase.Reviewing ||
        (dictationUi.sendingVoice && dictationUi.reviewedText.isNotEmpty())
    val dictationMotion = rememberMotionSpec(MotionToken.MediaExpand)
    val keyboard = LocalSoftwareKeyboardController.current
    var focusDictationReview by remember(accountId, chat.id, forumTopicId) { mutableStateOf(false) }
    val dictationLockedState = remember(accountId, chat.id, forumTopicId) { mutableStateOf(false) }
    val dictationLocked = dictationLockedState.value || dictationUi.handsFree
    val dictationCancelingState = remember(accountId, chat.id, forumTopicId) { mutableStateOf(false) }
    LaunchedEffect(dictationUi.phase) {
        if (dictationUi.phase == DictationPhase.Idle) {
            dictationLockedState.value = false
            dictationCancelingState.value = false
            focusDictationReview = false
        }
    }

    // Keep presence above the entire composer, including any staged attachment tray.
    // Never place it between attachment previews and the caption/keyboard.
    key(chat.id) {
        AnimatedTypingRow(if (!deleting && !searching && !selectionMode) typingNames else emptyList())
    }
    val replyTarget = replyId?.let { id -> messages.firstOrNull { it.id == id } }
    if (deleting && actionMessage != null) {
        ChatMessageDeletePrompt(actionMessage, messageActions, conversation, scope, onDeleted = closeActions)
    } else if (editDraft != null) {
        ChatMessageEditBanner(editDraft, editMessage, editLimit, editError, onClose = closeEdit)
    }
    // The reply strip lives inside the field container, above the text, as one composer unit.
    val replyHeader: (@Composable () -> Unit)? = if (replyId == null) null else ({
        val senderLabel = stringResource(R.string.chat_reply_label) + " · " + (replyTarget?.senderName?.ifBlank { if (replyTarget.isOutgoing) stringResource(R.string.chat_you) else chat.title } ?: stringResource(R.string.chat_message))
        val previewText = quoteState.textFor(replyId)?.let { "«$it»" } ?: replyTarget?.summary() ?: stringResource(R.string.chat_message_unavailable)
        ChatReplyHeaderStrip(senderLabel, previewText, chatGlass, sending, clearReply)
    })
    val editing = editDraft != null
    val busy = sending || inlineSending || editBusy || attachments.sending || textQueueWriting
    val dictationAction: (() -> Unit)? = dictation.start?.takeIf {
        !dictationActive && !busy && !editing && !attachments.active && !hidingComposerForLaunch
    }?.let { start ->
        {
            beginHandsFreeDictation(dictationLockedState, start)
            keyboard?.hide()
            Unit
        }
    }
    val dictationSetupStatus = dictation.entryStatus?.takeUnless { it == R.string.bg_speech_model_ready }
    val fieldHeader: (@Composable () -> Unit)? = if (editing) null else ({ replyHeader?.invoke() })
    val fieldText = editDraft?.text ?: draft
    val fieldEntities = editDraft?.entities ?: draftEntities
    // While the send request is in flight, Composer Launch owns the visual copy. The draft stays in state and is
    // restored if the send fails; hiding it here prevents two simultaneous copies of the same text.
    val displayedFieldText = if (hidingComposerForLaunch && !editing) "" else fieldText
    val displayedFieldEntities = if (hidingComposerForLaunch && !editing) emptyList() else fieldEntities
    val fieldLimit = when { editing -> editLimit; attachments.active && attachments.extra == null -> limits.caption; else -> limits.text }
    val overLimit = fieldText.codePointCount(0, fieldText.length) > fieldLimit
    val canSend = !busy && when {
        editDraft != null -> editDraft.canSave(editMessage)
        attachments.active -> attachments.canSend
        else -> fieldText.isNotBlank()
    }
    val recordingActive = videoNote.active || audioNote.active || dictationActive
    val recordingLocked = when {
        dictationActive -> dictationLocked
        recordingMode == ComposerRecordingMode.Voice -> audioNote.locked
        else -> videoNote.locked
    }
    val recordingCanceling = when {
        dictationActive -> dictationCancelingState.value
        recordingMode == ComposerRecordingMode.Voice -> audioNote.canceling
        else -> videoNote.canceling
    }
    val showRecord = recordingActive || (!editing && !attachments.active && fieldText.isBlank())
    // Exactly one bottom inset owner, including modes without a composer (search, selection, deletion).
    val showBottomComposer = !deleting && !searching && !selectionMode
    DisposableEffect(composerLaunch, showBottomComposer, canPostHere) {
        if (!showBottomComposer || !canPostHere) composerLaunch.composerBounds = null
        onDispose { }
    }
    // Chats the user cannot write to get no composer, only a plain notice, as in Telegram.
    if (showBottomComposer && !canPostHere) ReadOnlyChatBar(
        when {
            secretChatClosed -> stringResource(R.string.secret_chat_closed_composer)
            // The feed needs a reply or a writable General topic; a chat without posting rights keeps the plain notice.
            feedSendTarget == ForumFeedSendTarget.Unavailable && chat.canPost -> stringResource(R.string.forum_all_messages_hint)
            else -> stringResource(R.string.chat_read_only)
        }
    )
    if (showBottomComposer && canPostHere) ChatScreenColumn(Modifier.fillMaxWidth().onGloballyPositioned {
        composerLaunch.composerBounds = it.mediaScreenBounds()
    }.then(
        // Signature keeps the composer on the canvas behind one hairline; the field itself is the only filled plane.
        if (chatGlass || floatingComposer) Modifier
        else if (design.components.composer == ComposerVariant.Signature) Modifier.signatureChrome(palette.screen, palette.divider, HairlineEdge.Top)
        else Modifier.background(palette.surface)
    ).chatBottomInsets(WindowInsets.safeDrawing)) {
    // A bot with no outgoing message in its whole history gets an explicit /start action, independent of inline mode or Mini Apps.
    if (info?.kind == ProfileKind.Bot && !editing && !recordingActive && !attachments.active &&
        !history.isLoading && !history.hasOlderMessages && history.messages.none { it.isOutgoing }
    ) BotStartBar(
        conversation = conversation,
        chatId = chat.id,
        forumTopicId = sendForumTopicId,
        onError = { setError(it.userMessage(context, R.string.chat_bot_start_failed)) }
    )
    if (!recordingActive && !editing && !attachments.active) BotInlineResultsPanel(
        chatId = chat.id,
        text = draft,
        active = !sending && !hidingComposerForLaunch,
        replyToMessageId = replyId,
        forumTopicId = sendForumTopicId,
        conversation = conversation,
        observeFile = observeFile,
        onDownloadFile = onDownloadFile,
        onOpenWebApp = requestBotWebApp,
        onSendingChange = { busy ->
            setInlineSending(busy)
            // The attachment picker would replace the panel whose coroutine is waiting for TDLib.
            if (busy) attachments.menuOpen = false
        },
        onSent = { sentText ->
            updateDraft { if (it.text == sentText) it.copy(text = "", entities = emptyList()) else it }
            if (replyId != null) clearReply()
        }
    )
    delayed.Strip(
        composerEmpty = draft.isEmpty() && replyId == null,
        onRestoreDraft = { restored, restoredQuote ->
            quoteState.restore(restored.replyToMessageId, restoredQuote)
            updateDraft { restored }
        }
    )
    if (!busy && !hidingComposerForLaunch && !recordingActive && !attachments.active &&
        !stickerPanelOpen && !chat.isSecret && !chat.hasProtectedContent
    ) {
        key(accountId, conversation, chat.id, forumTopicId, editDraft?.messageId) {
            val (stickerMode) = rememberStickerSuggestionPreference(accountId)
            ComposerEmojiSuggestions(
                fieldText, fieldEntities, composerCursor, conversation, chat.id, chat.isSavedMessages,
                observeFile, onDownloadFile, editComposerText
            )
            if (!editing) {
                ComposerStickerSuggestions(
                    fieldText, composerCursor, stickerMode, chat.id, conversation, observeFile, onDownloadFile
                ) { sticker ->
                    setPendingSticker(sticker.toOutgoingMedia())
                    setSendOptionsOpen(true)
                }
            }
        }
    }
    if (dictationAction != null && !recordingActive && dictationSetupStatus != null) {
        DictationComposerEntry(dictationSetupStatus, onClick = dictationAction)
    }
    val embeddedAttachments = !editing && attachments.active && !attachments.menuOpen && !stickerPanelOpen
    AttachmentComposerContainer(embeddedAttachments) {
    if (!editing && !stickerPanelOpen) {
        AttachmentPanel(
            state = attachments,
            observeFile = observeFile,
            onDownloadFile = onDownloadFile,
            allowViewOnce = allowViewOnce,
            embedded = embeddedAttachments
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = if (embeddedAttachments) 2.dp else 10.dp, vertical = if (compactChrome || embeddedAttachments) 4.dp else 8.dp), verticalAlignment = Alignment.Bottom) {
        if (!recordingActive) {
            if (!editing) {
                botCommandMenu?.takeIf { it.commands.isNotEmpty() }?.let {
                    BotCommandButton(enabled = !sending && !inlineSending && !attachments.active) { setBotCommandMenuOpen(true) }
                }
                AttachmentButton(attachments, enabled = !sending && !inlineSending, embedded = embeddedAttachments)
                Spacer(Modifier.width(8.dp))
            } else Spacer(Modifier.width(8.dp))
        }
        if (audioNote.active) AudioNoteRecordingDock(audioNote, Modifier.weight(1f), onCancel = audioNote::discardLocked)
        else if (videoNote.active) VideoNoteRecordingDock(videoNote, Modifier.weight(1f), onCancel = videoNote::discardLocked)
        else if (dictationActive) {
            Column(Modifier.weight(1f).then(
                if (dictationMotion.isInstant) Modifier else Modifier.animateContentSize(dictationMotion.animationSpec())
            )) {
                replyHeader?.invoke()
                if (dictationReview) {
                    DictationInlineReview(
                        ui = dictationUi,
                        focusEditor = focusDictationReview,
                        allowCopy = !chat.isSecret && !chat.hasProtectedContent,
                        onEdit = dictation.editText,
                        onAccept = { dictation.acceptText() },
                        onSendVoice = dictation.sendVoice,
                        onCancel = dictation.cancel,
                        externalVoiceSend = true,
                    )
                } else DictationVoiceRecordingDock(
                    ui = dictationUi,
                    locked = dictationLocked,
                    modifier = Modifier.fillMaxWidth(),
                    onPause = dictation.pause,
                    onResume = dictation.resume,
                    onCancel = dictation.cancel,
                    onUseText = {
                        focusDictationReview = true
                        dictation.finish()
                    },
                    canceling = recordingCanceling,
                    onSendVoice = dictation.sendVoice,
                    inlineTranscript = true,
                    externalVoiceSend = true,
                )
            }
        }
        else Column(Modifier.weight(1f)) {
            FormattingTextField(displayedFieldText, displayedFieldEntities,
            onChange = { if (!hidingComposerForLaunch) { if (stickerPanelOpen) setStickerPanelOpen(false); if (editing) setEditText(it) else typedDraft(it) } },
            onEntitiesChange = { if (!hidingComposerForLaunch) { if (editing) setEditEntities(it) else updateDraft { state -> state.copy(entities = it) } } },
            placeholder = if (hidingComposerForLaunch) "" else if (attachments.active && attachments.extra == null) stringResource(R.string.chat_caption_placeholder) else botKeyboard?.placeholder?.takeIf { it.isNotBlank() } ?: stringResource(R.string.chat_message),
            locked = busy || hidingComposerForLaunch, isError = false,
            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused && stickerPanelOpen) setStickerPanelOpen(false) }.onGloballyPositioned { composerLaunch.fieldBounds = it.boundsInWindow() },
            focusRequest = replyFocusRequest, cursor = composerCursor,
            // One entry to Emoji / Stickers / GIF, inside the input and before Record/Send.
            header = fieldHeader,
            embedded = embeddedAttachments,
            trailingAction = if (!editing && !attachments.active) {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (dictationAction != null && dictationSetupStatus == null) {
                            DictationEntryAction(enabled = true, onClick = dictationAction)
                        }
                        StickerPanelEntryButton(
                            open = stickerPanelOpen,
                            enabled = !busy && !attachments.active,
                            onClick = {
                                if (stickerPanelOpen) {
                                    setStickerPanelOpen(false)
                                    onReplyFocusRequest()
                                } else if (!busy && !attachments.active) {
                                    attachments.menuOpen = false
                                    val keyboardHeight = imeInsets.getBottom(imeDensity)
                                    if (keyboardHeight > 0) {
                                        val replacementHeight = chatKeyboardReplacementHeight(keyboardHeight, bottomSystemInsets.getBottom(imeDensity))
                                        setStickerPanelKeyboardHeight(with(imeDensity) { replacementHeight.toDp().value })
                                    }
                                    setStickerPanelOpen(true)
                                }
                            }
                        )
                    }
                }
            } else null)
        }
        Spacer(Modifier.width(8.dp))
        // Keep the original pointer-input node mounted from hold start through release. Only
        // a hands-free, released or reviewing take shows the separate right-hand Send.
        if (dictationActive && (dictationLocked || dictationReview)) {
            DictationPrimaryVoiceSend(ui = dictationUi, blocked = busy || recordingCanceling) {
                if (dictation.ui.value.canSendVoice && !dictationCancelingState.value) dictation.sendVoice()
            }
        } else if (recordingActive && recordingLocked && !dictationActive) Box(
            Modifier.size(ComposerButtonSize)
                .clickable(enabled = !busy, role = androidx.compose.ui.semantics.Role.Button) {
                    if (recordingMode == ComposerRecordingMode.Voice) audioNote.finishLocked() else videoNote.sendLocked()
                }
                .semantics { contentDescription = context.getString(R.string.recorder_send) },
            contentAlignment = Alignment.Center
        ) {
            SendControlFace(busy = busy, canSend = true, editing = false)
        }
        else if (showRecord) RecordingControlButton(
            mode = recordingMode,
            active = recordingActive,
            canceling = recordingCanceling,
            // While held, this face remains a recording indicator and keeps the original gesture alive.
            enabled = !sending && !busy && (!dictationActive || !dictationUi.sendingVoice),
            activeDescription = if (dictationActive) stringResource(R.string.bg_speech_dictation) else null,
            activeIcon = if (dictationActive) Icons.Rounded.GraphicEq else null,
            activeIndicator = dictationActive,
            activeEnabled = if (dictationActive) false else null,
            idleActionLabel = if (dictationAction != null) stringResource(R.string.bg_speech_entry_title) else null,
            onIdleAction = dictationAction,
            idleDictationAvailable = dictationAction != null,
            onTap = {
                if (!recordingActive) recordingSettings.setRecordingMode(if (recordingMode == ComposerRecordingMode.Voice) ComposerRecordingMode.Video else ComposerRecordingMode.Voice)
            },
            onStart = {
                if (!recordingActive) {
                    if (voiceNoteCaptureRoute(
                            mode = recordingMode,
                            dictationEnabled = dictation.startVoiceNote != null,
                            microphonePermissionGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                                context, android.Manifest.permission.RECORD_AUDIO
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED,
                        ) == VoiceNoteCaptureRoute.SharedPcmDictation
                    ) {
                        dictationLockedState.value = false
                        checkNotNull(dictation.startVoiceNote).invoke()
                    } else startRecording()
                }
            },
            // Accessibility activation starts hands-free and locks synchronously.
            // If permission is missing or the camera refuses to start, lock() is a no-op.
            // The user can grant access and activate the control again.
            onAccessibleStart = {
                if (!recordingActive) {
                    if (voiceNoteCaptureRoute(
                            mode = recordingMode,
                            dictationEnabled = dictation.startVoiceNote != null,
                            microphonePermissionGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                                context, android.Manifest.permission.RECORD_AUDIO
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED,
                        ) == VoiceNoteCaptureRoute.SharedPcmDictation
                    ) {
                        beginHandsFreeDictation(dictationLockedState, checkNotNull(dictation.startVoiceNote))
                    } else {
                        startRecording()
                        if (recordingMode == ComposerRecordingMode.Voice) audioNote.lock() else videoNote.lock()
                    }
                }
            },
            onCanceling = {
                if (dictation.ui.value.isActive) dictationCancelingState.value = it
                else if (recordingMode == ComposerRecordingMode.Voice) audioNote.onDrag(it) else videoNote.onDrag(it)
            },
            onLock = {
                if (dictation.ui.value.isActive) dictationLockedState.value = true
                else if (recordingMode == ComposerRecordingMode.Voice) audioNote.lock() else videoNote.lock()
            },
            onRelease = { cancel ->
                if (dictation.ui.value.isActive) {
                    dictationCancelingState.value = false
                    if (cancel) dictation.cancel()
                    else if (!dictationLockedState.value) {
                        // Releasing without the lock gesture pauses and presents explicit text/voice choices.
                        dictationLockedState.value = true
                        dictation.pause()
                    }
                } else if (recordingMode == ComposerRecordingMode.Voice) audioNote.release(cancel) else videoNote.release(cancel)
            }
        )
        else ChatComposerSubmitButton(
            busy = busy,
            canSend = canSend,
            editing = editing,
            onOpenOptions = if (editing || attachments.viewOnce) null else { { setSendOptionsOpen(true) } },
            onClick = {
                if (editing) onSubmitEdit()
                else sendGuard.run { composerSend.sendCurrentDraft(MessageSendOptions()) }
            },
        )
    }
    // The counter is outside the control row: showing it must not shift the buttons below the field.
    if (!recordingActive && !editing && attachments.active && attachments.extra == null) {
        val count = attachmentCaptionLength(draft)
        if (showCaptionCounter(count, limits.caption)) {
            Text(
                "$count / ${limits.caption}",
                color = if (count > limits.caption) palette.danger else palette.textSecondary,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End).padding(end = 18.dp, bottom = 2.dp)
            )
        }
    }
    if (!recordingActive && overLimit) Text(
        stringResource(R.string.chat_truncated_notice, fieldLimit),
        color = palette.warningText, fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
    )
    }
    if (!recordingActive && !editing && !attachments.active && !stickerPanelOpen) BotReplyKeyboard(chat.id, botKeyboard, conversation, sendGuard, requestBotWebApp)
        ChatComposerStickerPanel(
            open = !recordingActive && !editing && !attachments.active && stickerPanelOpen,
            accountId = accountId,
            panelTopicId = forumTopicId,
            keyboardHeightHint = stickerPanelKeyboardHeight.dp,
            attachments = attachments,
            conversation = conversation,
            observeFile = observeFile,
            onDownloadFile = onDownloadFile,
            chatId = chat.id,
            replyId = replyId,
            forumTopicId = sendForumTopicId,
            scope = scope,
            onReplyConsumed = { sentReplyId ->
                if (sentReplyId != null) {
                    updateDraft { current ->
                        if (current.replyToMessageId == sentReplyId) current.copy(replyToMessageId = null) else current
                    }
                }
            },
            onStickerOptions = { sticker ->
                setPendingSticker(sticker)
                setSendOptionsOpen(true)
            },
            onSendError = { message -> setError(message) },
            onInsertEmoji = { emoji -> editComposerText { text, selection -> insertAtSelection(text, selection, emoji) } },
            onInsertCustomEmoji = { emoji ->
                editComposerText { text, selection -> insertCustomEmojiAtSelection(text, selection, emoji) }
            },
            savedMessages = chat.isSavedMessages,
            onDeleteBackward = { editComposerText(::deleteBeforeSelection) },
            onCloseStickerPanel = { setStickerPanelOpen(false) }
        )
    }
    if (!showBottomComposer) Spacer(Modifier.fillMaxWidth().chatBottomInsets(WindowInsets.safeDrawing))
}

@Composable
internal fun ChatComposerSubmitButton(
    busy: Boolean,
    canSend: Boolean,
    editing: Boolean,
    onOpenOptions: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val sendLabel = stringResource(if (editing) R.string.common_save else R.string.common_send)
    val sendState = if (busy) stringResource(R.string.chat_sending_description) else null
    Box(
        Modifier.size(ComposerButtonSize)
            // A tap must not move focus off the text field, or the keyboard closes.
            .focusProperties { canFocus = false }
            .combinedClickable(
                enabled = canSend,
                onClickLabel = sendLabel,
                role = Role.Button,
                onLongClickLabel = onOpenOptions?.let { stringResource(R.string.chat_send_options) },
                onLongClick = onOpenOptions,
                onClick = onClick,
            )
            .semantics {
                contentDescription = sendLabel
                sendState?.let { stateDescription = it }
            },
        contentAlignment = Alignment.Center,
    ) {
        SendControlFace(busy = busy, canSend = canSend, editing = editing)
    }
}

@Composable
private fun ReadOnlyChatBar(message: String) {
    val palette = beyGramPalette()
    ChatFloatingBarHost {
        Box(Modifier.fillMaxWidth().chatBottomInsets(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
            Text(message, color = palette.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

/** A recorder started without a held pointer must expose the same live preview as a swipe-locked recorder. */
internal fun beginHandsFreeDictation(locked: MutableState<Boolean>, start: () -> Unit) {
    locked.value = true
    start()
}
