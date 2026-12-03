package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechException
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechPartial
import com.beykus.beygram.data.speech.SpeechPcm
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.speech.SpeechTranscript
import com.beykus.beygram.data.speech.captureDictation
import com.beykus.beygram.data.speech.encodeDictationVoice
import com.beykus.beygram.data.speech.readDictationPcm
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.playback.CoexistenceAction
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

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

internal data class ChatDictation(val isOpen: Boolean, val start: (() -> Unit)?)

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
    val owner = remember { Any() }
    var isOpen by remember { mutableStateOf(false) }
    var permissionPending by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionPending = false
        if (!granted) onPermissionDenied()
        else if (enabled && !microphoneBusy) isOpen = true
    }
    LaunchedEffect(enabled) {
        if (!enabled) isOpen = false
    }
    if (enabled && isOpen) {
        DictationDialog(
            service = service,
            language = language,
            secure = secure,
            onRecording = { active ->
                PlaybackEngine.updateRecording(context, owner, CoexistenceAction.RecordVoice.takeIf { active })
            },
            onText = {
                onText(it)
                isOpen = false
            },
            onVoice = {
                onVoice(it)
                isOpen = false
            },
            onClose = { isOpen = false },
        )
    }

    val start: (() -> Unit)? = if (enabled) {
        {
            if (!isOpen && !microphoneBusy && !permissionPending) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    isOpen = true
                } else {
                    AppLockManager.get(context).expectExternalActivity()
                    permissionPending = true
                    permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    } else null
    ChatDictation(enabled && isOpen, start)
}

@Composable
private fun DictationDialog(
    service: SpeechService,
    language: SpeechLanguage,
    secure: Boolean,
    onRecording: (Boolean) -> Unit,
    onText: (String) -> Unit,
    onVoice: (OutgoingMedia) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var checked by remember(language) { mutableStateOf(false) }
    var ready by remember(language) { mutableStateOf(false) }
    var startCapture by remember(language) { mutableStateOf(false) }
    var error by remember(language) { mutableStateOf<Int?>(null) }
    var progress by remember(language) { mutableStateOf(0f) }
    var download by remember(language) { mutableStateOf<Job?>(null) }
    val model = remember(service, language) {
        service.models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }
    }
    LaunchedEffect(service, language) {
        error = when {
            !service.isSupported() -> R.string.bg_speech_unsupported
            model == null -> R.string.bg_speech_model_missing
            else -> null
        }
        ready = error == null && model?.id in service.models.installed()
        startCapture = ready
        checked = true
    }
    if (!checked) return
    if (ready && startCapture) {
        ActiveDictationDialog(service, language, secure, onRecording, onText, onVoice, onClose)
        return
    }

    val downloading = download?.isActive == true
    val downloadSize = model?.downloadMiB
    val failure = error
    DictationSetupDialog(
        state = DictationSetupUi(
            modelAvailable = model != null,
            modelSizeMiB = downloadSize,
            downloading = downloading,
            progress = progress,
            failure = failure,
            readyToStart = ready,
        ),
        secure = secure,
        onDownload = {
            progress = 0f
            error = null
            download = scope.launch {
                try {
                    service.models.download(checkNotNull(model), service.settings.settings.value.unmeteredOnly) { progress = it }
                    ready = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: SpeechException) {
                    error = when (failure.reason) {
                        SpeechError.Network, SpeechError.MeteredNetwork -> R.string.bg_speech_network
                        SpeechError.Storage -> R.string.bg_speech_storage
                        SpeechError.Integrity, SpeechError.ModelIncompatible -> R.string.bg_speech_corrupt
                        else -> R.string.bg_speech_download_error
                    }
                } catch (_: Exception) {
                    error = R.string.bg_speech_download_error
                } finally {
                    download = null
                }
            }
        },
        onStart = { startCapture = true },
        onCancel = {
            download?.cancel()
            onClose()
        },
    )
}

@Composable
private fun ActiveDictationDialog(
    service: SpeechService,
    language: SpeechLanguage,
    secure: Boolean,
    onRecording: (Boolean) -> Unit,
    onText: (String) -> Unit,
    onVoice: (OutgoingMedia) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val paused = remember(lifecycle) { AtomicBoolean(!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val finish = remember { AtomicBoolean() }
    var pausedUi by remember { mutableStateOf(paused.get()) }
    var captureComplete by remember { mutableStateOf(false) }
    var textComplete by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    var encoding by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf<SpeechPartial?>(null) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var finalText by remember { mutableStateOf("") }
    var rawAudio by remember { mutableStateOf<File?>(null) }
    var failure by remember { mutableStateOf<Int?>(null) }
    val palette = beyGramPalette()

    fun pause(value: Boolean) {
        paused.set(value)
        pausedUi = value
        onRecording(!value && !captureComplete && !finishing)
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) pause(true)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            onRecording(false)
        }
    }

    LaunchedEffect(language) {
        val channel = Channel<SpeechPcm>(50)
        val overflow = AtomicBoolean()
        var temporary: File? = null
        try {
            val directory = withContext(Dispatchers.IO) {
                Files.createTempDirectory(context.cacheDir.toPath(), "dictation-").toFile()
                    .also { temporary = it }
            }
            val raw = File(directory, "voice.pcm")
            if (!paused.get()) onRecording(true)
            coroutineScope {
                val live = async {
                    try {
                        service.stream(language, channel.receiveAsFlow()) { event ->
                            withContext(Dispatchers.Main.immediate) { partial = event }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
                val frames = withContext(Dispatchers.IO) {
                    captureDictation(raw, paused::get, finish::get) { block, milliseconds ->
                        if (!overflow.get() && channel.trySend(block).isFailure) {
                            overflow.set(true)
                            channel.close()
                        }
                        if (milliseconds / 1000 != elapsed / 1000) elapsed = milliseconds
                    }
                }
                onRecording(false)
                channel.close()
                captureComplete = true
                rawAudio = raw.takeIf { frames > 0 }
                finishing = false
                val result = try {
                    if (frames == 0) null
                    else if (overflow.get()) {
                        live.cancel()
                        live.join()
                        service.recognize(language) { readDictationPcm(raw) }
                    } else {
                        live.await() ?: service.recognize(language) { readDictationPcm(raw) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failure = R.string.bg_speech_recognition_error
                    null
                }
                finalText = result?.text.orEmpty()
                if (finalText.isBlank() && failure == null) failure = R.string.bg_speech_no_words
                textComplete = true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            captureComplete = true
            textComplete = true
            finishing = false
            failure = R.string.voice_recorder_start_failed
        } finally {
            channel.close()
            onRecording(false)
            try {
                if (rawAudio != null) awaitCancellation()
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { temporary?.deleteRecursively() }
            }
        }
    }

    fun sendVoice() {
        val raw = rawAudio ?: return
        if (encoding) return
        encoding = true
        failure = null
        scope.launch {
            val target = File(context.filesDir, "uploads/${UUID.randomUUID()}/voice-note.ogg")
            var handedOff = false
            try {
                withContext(Dispatchers.IO) {
                    check(target.parentFile?.mkdirs() == true)
                    encodeDictationVoice(raw, target)
                }
                onVoice(OutgoingMedia(
                    path = target.absolutePath,
                    fileName = target.name,
                    mimeType = "audio/ogg",
                    kind = MediaKind.Voice,
                    durationSeconds = (elapsed / 1000).toInt().coerceAtLeast(1),
                ))
                handedOff = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure = R.string.bg_speech_voice_encode_error
            } finally {
                if (!handedOff) withContext(NonCancellable + Dispatchers.IO) { target.parentFile?.deleteRecursively() }
                encoding = false
            }
        }
    }

    BeyGramDialog(
        title = stringResource(R.string.bg_speech_dictation),
        onDismissRequest = onClose,
        secure = secure,
        confirmText = stringResource(if (captureComplete) R.string.bg_speech_use_text else R.string.bg_speech_finish),
        confirmEnabled = if (captureComplete) textComplete && finalText.isNotBlank() && !encoding else !finishing,
        onConfirm = {
            if (captureComplete) onText(finalText)
            else {
                finishing = true
                finish.set(true)
            }
        },
        dismissText = stringResource(R.string.common_cancel),
        onDismiss = onClose,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!captureComplete) {
                    Text(duration((elapsed / 1000).toInt()), color = palette.textSecondary)
                    TextButton(onClick = { pause(!pausedUi) }, enabled = !finishing) {
                        Text(stringResource(if (pausedUi) R.string.bg_speech_resume else R.string.bg_speech_pause))
                    }
                }
                val event = partial
                if (!textComplete && event != null) {
                    val stable = SpeechTranscript(language.code, event.committed + event.stable).text
                    val draft = SpeechTranscript(language.code, event.draft).text
                    if (stable.isNotBlank()) Text(stable, color = palette.textPrimary)
                    if (draft.isNotBlank()) Text(draft, color = palette.textSecondary)
                }
                if (textComplete && rawAudio != null) {
                    OutlinedTextField(
                        value = finalText, onValueChange = { finalText = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.bg_speech_dictation)) },
                    )
                }
                if (captureComplete && !textComplete) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                failure?.let { Text(stringResource(it), color = palette.danger) }
                if (captureComplete && rawAudio != null && elapsed >= 1_000L) {
                    TextButton(onClick = ::sendVoice, enabled = !encoding) {
                        Text(stringResource(R.string.bg_speech_send_voice))
                    }
                }
            }
        },
    )
}
