package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.domain.model.ChatActivity
import com.beykus.beygram.domain.model.MessageDraft
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.domain.repository.ConversationRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.beykus.beygram.playback.CoexistenceAction
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.screens.settings.SpeechSettingsScreen
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@Composable
internal fun rememberRecordingPlaybackPolicy(ownerKey: Long): (CoexistenceAction?) -> Unit {
    val context = LocalContext.current
    return remember(context, ownerKey) {
        val owner = Any()
        val policy: (CoexistenceAction?) -> Unit = { action -> PlaybackEngine.updateRecording(context, owner, action) }
        policy
    }
}

@Composable
internal fun ApplyRecordingPlaybackPolicy(
    policy: (CoexistenceAction?) -> Unit,
    action: CoexistenceAction?,
) {
    LaunchedEffect(policy, action) { policy(action) }
    DisposableEffect(policy) {
        onDispose { policy(null) }
    }
}

internal data class DictationSetupUi(
    val modelAvailable: Boolean,
    val modelSizeMiB: Long?,
    val downloading: Boolean,
    val progress: Float,
    val failure: Int?,
    val readyToStart: Boolean,
)

@Composable
internal fun DictationSetupDialog(
    state: DictationSetupUi,
    secure: Boolean,
    onDownload: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val unavailable = state.failure == R.string.bg_speech_unsupported || !state.modelAvailable
    BeyGramDialog(
        title = stringResource(if (state.readyToStart) R.string.bg_speech_ready_title else R.string.bg_speech_dictation),
        message = when {
            state.failure != null -> stringResource(state.failure)
            state.readyToStart -> stringResource(R.string.bg_speech_ready_to_start)
            state.downloading -> stringResource(R.string.bg_speech_downloading_model)
            state.modelSizeMiB != null -> stringResource(R.string.bg_speech_first_download, state.modelSizeMiB)
            else -> null
        },
        secure = secure,
        onDismissRequest = onCancel,
        content = if (state.downloading) {
            { LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth()) }
        } else null,
        confirmText = stringResource(when {
            unavailable -> R.string.common_cancel
            state.readyToStart -> R.string.bg_speech_start
            else -> R.string.bg_speech_download
        }),
        confirmEnabled = !state.downloading,
        onConfirm = when {
            unavailable -> onCancel
            state.readyToStart -> onStart
            else -> onDownload
        },
        dismissText = if (unavailable) null else stringResource(R.string.common_cancel),
        onDismiss = onCancel,
    )
}

/**
 * The composer retains a single current draft source and recording scope. Keep this non-inline:
 * ChatScreen is already close to the JVM bytecode limit, and this binding does not own the timeline.
 */
@Composable
internal fun rememberComposerDictation(
    service: SpeechService,
    language: SpeechLanguage,
    owner: DictationDraftOwner,
    featureEnabled: Boolean,
    composerAvailable: Boolean,
    microphoneBusy: Boolean,
    ordinaryVoiceActive: Boolean,
    secure: Boolean,
    cursor: ComposerCursor,
    draft: StateFlow<MessageDraft>,
    updateDraft: ((MessageDraft) -> MessageDraft) -> Unit,
    conversation: ConversationRepository,
    onError: (Int) -> Unit,
    onDraftAccepted: () -> Unit,
    onVoice: (OutgoingMedia) -> Unit,
    onDictationActive: () -> Unit,
): ChatDictation {
    var captureUnavailable by remember(owner.accountId, owner.chatId, owner.topicId) { mutableStateOf(false) }
    // Changing language recreates only the idle capture session, not this window or the chat draft.
    val speechSettingsOpen = remember(owner.accountId, owner.chatId, owner.topicId) { mutableStateOf(false) }
    LaunchedEffect(featureEnabled) { captureUnavailable = false }
    LaunchedEffect(composerAvailable, microphoneBusy) {
        if (!composerAvailable || microphoneBusy) speechSettingsOpen.value = false
    }
    val session = rememberChatDictation(
        service = service,
        language = language,
        accountId = owner.accountId,
        chatId = owner.chatId,
        topicId = owner.topicId,
        enabled = featureEnabled && !captureUnavailable,
        microphoneBusy = microphoneBusy,
        secure = secure,
        composerAvailable = composerAvailable,
        speechSettingsOpen = speechSettingsOpen,
        onPermissionDenied = { onError(R.string.voice_recorder_permission_denied) },
        onCaptureUnavailable = {
            captureUnavailable = true
            onError(R.string.voice_recorder_start_failed)
        },
        onStartRequested = {
            val current = draft.value
            if (current.replyToMessageId == owner.replyToMessageId) {
                cursor.captureDictationTarget(owner, current.text)
            } else cursor.clearDictationTarget()
        },
        onTargetAbandoned = cursor::clearDictationTarget,
        onText = { recognized ->
            val accepted = composerAvailable && cursor.commitDictationDraft(
                owner = owner,
                recognized = recognized,
                readDraft = { draft.value },
                onDraftChanged = { conversation.startChatActivity(owner.chatId, ChatActivity.Typing) },
                updateDraft = updateDraft,
            )
            if (accepted) onDraftAccepted()
            accepted
        },
        canHandOffVoice = {
            composerAvailable && cursor.matchesDictationOwner(owner) && draft.value.replyToMessageId == owner.replyToMessageId
        },
        onVoice = {
            cursor.clearDictationTarget()
            onVoice(it)
        },
    )
    if (speechSettingsOpen.value && composerAvailable && !microphoneBusy) {
        val close = { speechSettingsOpen.value = false }
        Dialog(
            onDismissRequest = close,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
            ),
        ) {
            SpeechSettingsScreen(onBack = close, openLanguageOnEntry = true, secure = secure)
        }
    }
    val dictationMicActive = session.ui.value.phase == DictationPhase.Listening
    LaunchedEffect(session.ui.value.isActive) {
        if (session.ui.value.isActive) onDictationActive()
    }
    DisposableEffect(conversation, owner.chatId, ordinaryVoiceActive, dictationMicActive) {
        val chatId = owner.chatId
        val recording = ordinaryVoiceActive || dictationMicActive
        if (recording) conversation.startChatActivity(chatId, ChatActivity.RecordingVoice)
        onDispose { if (recording) conversation.endChatActivity(chatId, ChatActivity.RecordingVoice) }
    }
    return session
}

/** One inline dictation session for the current chat/topic/language; the composer owns the visible controls. */
internal class ChatDictation(
    val ui: State<DictationUiState>,
    /** Voice-note capture sharing its one PCM source with TinyASR; available only when the model is ready. */
    val startVoiceNote: (() -> Unit)?,
    val pause: () -> Unit,
    val resume: () -> Unit,
    val finish: () -> Unit,
    val cancel: () -> Unit,
    val sendVoice: () -> Unit,
    val insertPartial: () -> Unit,
    val editText: (String) -> Unit = {},
    val acceptText: () -> Boolean = { false },
    val openSettings: (() -> Unit)? = null,
)

internal fun mayOpenDictationSettings(ui: DictationUiState, setupOpen: Boolean, permissionPending: Boolean): Boolean =
    !ui.isActive && !setupOpen && !permissionPending

internal class DictationChatBack(
    val back: () -> Unit,
    val afterSuccessfulAction: (suspend () -> Boolean) -> Unit,
)

private class DictationExitRequest(val beforeLeave: (suspend () -> Boolean)?)

/**
 * The shared capture is owned by this composer. Pause and stay unless explicitly told to discard and leave.
 * An action such as mark unread runs once, after confirmation, and a failed action preserves the take and route.
 */
@Composable
internal fun dictationBackNavigation(
    dictation: ChatDictation,
    handlesSystemBack: Boolean,
    secure: Boolean,
    onBack: () -> Unit,
): DictationChatBack {
    var pending by remember(dictation.ui) { mutableStateOf<DictationExitRequest?>(null) }
    var actionInProgress by remember(dictation.ui) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val currentSession by rememberUpdatedState(dictation.ui)
    val currentOnBack by rememberUpdatedState(onBack)
    val currentCancel by rememberUpdatedState(dictation.cancel)

    fun leave(request: DictationExitRequest, discard: Boolean) {
        if (actionInProgress || currentSession !== dictation.ui) return
        val beforeLeave = request.beforeLeave
        if (beforeLeave == null) {
            pending = null
            if (discard) currentCancel()
            currentOnBack()
            return
        }
        actionInProgress = true
        scope.launch {
            try {
                val succeeded = beforeLeave()
                currentCoroutineContext().ensureActive()
                if (succeeded && currentSession === dictation.ui) {
                    // With no take at request time, a newly started capture is not covered by this authorization.
                    if (discard || !dictation.ui.value.isActive) {
                        if (discard && dictation.ui.value.isActive) currentCancel()
                        currentOnBack()
                    }
                }
            } finally {
                actionInProgress = false
                pending = null
            }
        }
    }

    fun requestBack(beforeLeave: (suspend () -> Boolean)? = null) {
        if (pending != null || actionInProgress || currentSession !== dictation.ui) return
        val request = DictationExitRequest(beforeLeave)
        if (dictation.ui.value.isActive) {
            pending = request
            dictation.pause()
        } else {
            leave(request, discard = false)
        }
    }

    BackHandler(enabled = handlesSystemBack) { requestBack() }
    pending?.let { request ->
        if (!actionInProgress && !dictation.ui.value.isActive) {
            // A previously explicit Send / Insert may finish before the user answers the confirmation.
            LaunchedEffect(request) { if (pending === request) pending = null }
        } else {
            BeyGramDialog(
                title = stringResource(
                    if (request.beforeLeave == null) R.string.bg_speech_leave_title else R.string.bg_speech_leave_mark_unread_title
                ),
                message = stringResource(R.string.bg_speech_leave_message),
                onDismissRequest = { if (!actionInProgress) pending = null },
                confirmText = stringResource(R.string.bg_speech_leave_discard),
                onConfirm = { if (pending === request) leave(request, discard = true) },
                confirmEnabled = !actionInProgress,
                dismissText = stringResource(R.string.bg_speech_leave_stay),
                dismissEnabled = !actionInProgress,
                dismissOnBackPress = !actionInProgress,
                dismissOnClickOutside = !actionInProgress,
                destructive = true,
                secure = secure,
            )
        }
    }
    return DictationChatBack(
        back = { requestBack() },
        afterSuccessfulAction = { requestBack(it) },
    )
}

@Composable
internal fun rememberChatDictation(
    service: SpeechService,
    language: SpeechLanguage,
    accountId: String,
    chatId: Long,
    topicId: Long,
    enabled: Boolean,
    microphoneBusy: Boolean,
    secure: Boolean,
    onPermissionDenied: () -> Unit,
    onCaptureUnavailable: () -> Unit = {},
    onStartRequested: () -> Unit = {},
    onTargetAbandoned: () -> Unit = {},
    onText: (String) -> Boolean,
    onVoice: (OutgoingMedia) -> Unit,
    canHandOffVoice: () -> Boolean = { true },
    composerAvailable: Boolean = true,
    speechSettingsOpen: MutableState<Boolean>,
): ChatDictation = key(accountId, chatId, topicId, language) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val owner = remember { Any() }
    val currentOnText by rememberUpdatedState(onText)
    val abandonTarget by rememberUpdatedState(onTargetAbandoned)
    val currentOnVoice by rememberUpdatedState(onVoice)
    val currentCanHandOffVoice by rememberUpdatedState(canHandOffVoice)
    val currentOnCaptureUnavailable by rememberUpdatedState(onCaptureUnavailable)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentMicrophoneBusy by rememberUpdatedState(microphoneBusy || !composerAvailable)
    val currentOwner by rememberUpdatedState(Triple(accountId, chatId, topicId))
    val sessionOwner = remember { Triple(accountId, chatId, topicId) }
    val foreground = remember(lifecycle) { AtomicBoolean(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val captureConditions = remember { AtomicReference(DictationCaptureConditions(
        foreground = foreground.get(), enabled = enabled, ownerMatches = true, competingMicrophone = microphoneBusy || !composerAvailable,
    )) }
    SideEffect {
        captureConditions.set(DictationCaptureConditions(
            foreground = foreground.get(),
            enabled = currentEnabled,
            ownerMatches = currentOwner == sessionOwner,
            competingMicrophone = currentMicrophoneBusy,
        ))
    }
    val canCapture = { mayBeginDictationCapture(captureConditions.get()) }
    val session = remember(service, language) {
        DictationSession(
            context = context,
            scope = scope,
            service = service,
            language = language,
            canCapture = canCapture,
            onRecording = { active ->
                PlaybackEngine.updateRecording(context, owner, CoexistenceAction.RecordVoice.takeIf { active })
            },
            onText = { currentOnText(it) },
            onVoice = { currentOnVoice(it) },
            canHandOffVoice = { currentCanHandOffVoice() },
            onCaptureUnavailable = { currentOnCaptureUnavailable() },
        )
    }
    var permissionPending by remember { mutableStateOf(false) }
    var pendingVoiceNoteStart by remember { mutableStateOf(false) }
    var modelReady by remember(session) { mutableStateOf(false) }
    LaunchedEffect(session, enabled, speechSettingsOpen.value) {
        if (enabled && !speechSettingsOpen.value) {
            // Matching language does not prove that the model stayed installed after visiting settings.
            modelReady = false
            modelReady = session.inspectSetup() == null
        }
    }
    val permissionRequest = remember { PendingDictationPermissionStart() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionPending = false
        val stillCurrent = permissionRequest.consumeResult()
        val voiceNote = pendingVoiceNoteStart
        pendingVoiceNoteStart = false
        if (stillCurrent && granted && canCapture()) {
            if (voiceNote) session.startVoiceNote() else session.startPreparedCapture()
        } else if (stillCurrent) {
            abandonTarget()
            if (!granted) onPermissionDenied()
        }
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            abandonTarget()
            session.cancel()
        }
    }
    LaunchedEffect(composerAvailable) {
        if (!composerAvailable && session.ui.value.phase == DictationPhase.Listening) session.pause()
    }
    DisposableEffect(lifecycle, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                foreground.set(true)
                captureConditions.set(captureConditions.get().copy(foreground = true))
            }
            if (event == Lifecycle.Event.ON_STOP) {
                foreground.set(false)
                captureConditions.set(captureConditions.get().copy(foreground = false))
                permissionPending = false
                pendingVoiceNoteStart = false
                speechSettingsOpen.value = false
                permissionRequest.cancel()
                if (session.ui.value.phase == DictationPhase.Preparing || !session.ui.value.isActive) abandonTarget()
                session.stopForLifecycle()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            PlaybackEngine.updateRecording(context, owner, null)
            abandonTarget()
            session.dispose()
        }
    }
    fun requestMicrophone(voiceNote: Boolean = false) {
        if (!canCapture() || permissionPending || speechSettingsOpen.value) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (voiceNote) session.startVoiceNote() else session.startPreparedCapture()
        } else {
            AppLockManager.get(context).expectExternalActivity()
            pendingVoiceNoteStart = voiceNote
            permissionPending = true
            permissionRequest.begin()
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val setup = session.setup.value
    val ui = session.ui.value
    // A failed session can still offer its own partial text. Only keep the target for
    // that same live recovery action, or for the current setup/permission handoff.
    LaunchedEffect(ui.phase, ui.hasVoice, ui.canInsertPartial, setup != null, permissionPending) {
        if ((ui.phase == DictationPhase.Idle && setup == null && !permissionPending) ||
            (ui.phase == DictationPhase.Failed && !ui.canInsertPartial && !ui.hasVoice)
        ) abandonTarget()
    }
    LaunchedEffect(setup?.readyToStart) {
        if (setup?.readyToStart == true) modelReady = true
    }
    if (setup != null) {
        DictationSetupDialog(
            state = setup,
            secure = secure,
            onDownload = session::download,
            onStart = { session.confirmStart { requestMicrophone() } },
            onCancel = {
                abandonTarget()
                session.dismissSetup()
            },
        )
    }
    fun requestVoiceNote() {
        if (session.ui.value.isActive || setup != null || !canCapture() || permissionPending || speechSettingsOpen.value) return
        onStartRequested()
        requestMicrophone(voiceNote = true)
    }
    val startVoiceNote: (() -> Unit)? = if (enabled && composerAvailable && modelReady) ::requestVoiceNote else null
    val openSettings: (() -> Unit)? = if (
        enabled && composerAvailable && !microphoneBusy && !speechSettingsOpen.value &&
        mayOpenDictationSettings(ui, setup != null, permissionPending)
    ) {
        {
            // Recheck the live session because a popup callback can outlast the idle snapshot.
            if (canCapture() && mayOpenDictationSettings(session.ui.value, session.setup.value != null, permissionPending)) {
                speechSettingsOpen.value = true
            }
        }
    } else null
    ChatDictation(
        ui = session.ui,
        startVoiceNote = startVoiceNote,
        pause = session::pause,
        resume = session::resume,
        finish = session::finish,
        cancel = {
            abandonTarget()
            session.cancel()
        },
        sendVoice = session::sendVoice,
        insertPartial = session::reviewPartial,
        editText = session::editReviewedText,
        acceptText = session::acceptReviewedText,
        openSettings = openSettings,
    )
}
