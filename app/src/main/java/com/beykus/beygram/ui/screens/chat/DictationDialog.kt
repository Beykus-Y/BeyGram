package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.R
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
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
internal fun DictationDialog(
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
    val paused = remember { AtomicBoolean() }
    val finish = remember { AtomicBoolean() }
    var pausedUi by remember { mutableStateOf(false) }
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
            if (rawAudio == null) temporary?.deleteRecursively()
        }
    }

    val directory = rawAudio?.parentFile
    DisposableEffect(directory) {
        onDispose { directory?.deleteRecursively() }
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
                    if (raw.length() < 96_000L) throw IllegalArgumentException("Recording is too short")
                    check(target.parentFile?.mkdirs() == true)
                    encodeDictationVoice(raw, target)
                }
                onVoice(OutgoingMedia(target.absolutePath, MediaKind.Voice, target.name, "audio/ogg",
                    durationSeconds = (elapsed / 1000).toInt().coerceAtLeast(1)))
                handedOff = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure = R.string.bg_speech_voice_encode_error
            } finally {
                if (!handedOff) target.parentFile?.deleteRecursively()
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
