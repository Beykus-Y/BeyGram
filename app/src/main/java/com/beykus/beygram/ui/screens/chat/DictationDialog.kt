package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.playback.CoexistenceAction
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.components.BeyGramDialog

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

/** One inline dictation session for the current chat/topic/language; the composer owns the visible controls. */
internal class ChatDictation(
    val ui: State<DictationUiState>,
    val start: (() -> Unit)?,
    val pause: () -> Unit,
    val resume: () -> Unit,
    val finish: () -> Unit,
    val cancel: () -> Unit,
    val sendVoice: () -> Unit,
    val insertPartial: () -> Unit,
)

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
    onText: (String) -> Unit,
    onVoice: (OutgoingMedia) -> Unit,
): ChatDictation = key(accountId, chatId, topicId, language) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val owner = remember { Any() }
    val currentOnText by rememberUpdatedState(onText)
    val currentOnVoice by rememberUpdatedState(onVoice)
    val session = remember(service, language) {
        DictationSession(
            context = context,
            scope = scope,
            service = service,
            language = language,
            onRecording = { active ->
                PlaybackEngine.updateRecording(context, owner, CoexistenceAction.RecordVoice.takeIf { active })
            },
            onText = { currentOnText(it) },
            onVoice = { currentOnVoice(it) },
        )
    }
    var permissionPending by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionPending = false
        if (!granted) onPermissionDenied()
        else if (enabled && !microphoneBusy) session.start()
    }
    LaunchedEffect(enabled) {
        if (!enabled) session.cancel()
    }
    DisposableEffect(lifecycle, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) session.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            PlaybackEngine.updateRecording(context, owner, null)
            session.dispose()
        }
    }
    val setup = session.setup.value
    if (setup != null) {
        DictationSetupDialog(
            state = setup,
            secure = secure,
            onDownload = session::download,
            onStart = session::confirmStart,
            onCancel = session::dismissSetup,
        )
    }
    val start: (() -> Unit)? = if (enabled) {
        {
            if (!session.ui.value.isActive && !microphoneBusy && !permissionPending) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    session.start()
                } else {
                    AppLockManager.get(context).expectExternalActivity()
                    permissionPending = true
                    permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    } else null
    ChatDictation(
        ui = session.ui,
        start = start,
        pause = session::pause,
        resume = session::resume,
        finish = session::finish,
        cancel = session::cancel,
        sendVoice = session::sendVoice,
        insertPartial = session::commitPartial,
    )
}
