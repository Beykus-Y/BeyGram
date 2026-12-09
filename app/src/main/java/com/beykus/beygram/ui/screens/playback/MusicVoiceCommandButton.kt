package com.beykus.beygram.ui.screens.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.MusicVoiceCaptureException
import com.beykus.beygram.data.speech.MusicVoiceCaptureFailure
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechException
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.speech.recognizeMusicVoiceCommand
import com.beykus.beygram.playback.MusicVoiceCommandTicket
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.supportsMusicVoiceCommands
import com.beykus.beygram.ui.components.TextButton
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal enum class VoicePrompt(val text: Int) {
    Idle(0),
    Preparing(R.string.music_voice_preparing),
    Listening(R.string.music_voice_listening),
    Processing(R.string.music_voice_processing),
    Applied(R.string.music_voice_applied),
    NotUnderstood(R.string.music_voice_not_understood),
    GrantMic(R.string.music_voice_grant_mic),
    Unsupported(R.string.music_voice_unavailable),
    ModelMissing(R.string.music_voice_model_missing),
    Interrupted(R.string.music_voice_interrupted),
}

private fun Context.canRecordMusicCommand(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Explicit foreground entry point. New UI triggers can share this runner, not create another recognizer. */
internal suspend fun runMusicVoiceCommand(
    context: Context,
    service: SpeechService,
    language: SpeechLanguage,
    finished: AtomicBoolean,
    canCapture: () -> Boolean,
    onListening: () -> Unit,
): VoicePrompt {
    if (!supportsMusicVoiceCommands(language.code) || !service.isSupported()) return VoicePrompt.Unsupported
    if (language.modelId !in service.models.installed()) return VoicePrompt.ModelMissing
    if (!canCapture()) return VoicePrompt.Interrupted
    val audio = context.getSystemService(AudioManager::class.java) ?: return VoicePrompt.Unsupported
    if (audio.mode != AudioManager.MODE_NORMAL) return VoicePrompt.Unsupported
    val lease = PlaybackEngine.beginMusicVoiceCommand() ?: return VoicePrompt.Unsupported
    val ticket = MusicVoiceCommandTicket()
    try {
        val transcript = withTimeout(12_000L) {
            recognizeMusicVoiceCommand(
                context, service, language,
                isFinished = finished::get,
                isEligible = {
                    withContext(Dispatchers.Main.immediate) {
                        canCapture() && PlaybackEngine.isMusicVoiceCommandCurrent(lease)
                    }
                },
                onListening = { withContext(Dispatchers.Main.immediate) { onListening() } },
            )
        }
        val current = canCapture() && audio.mode == AudioManager.MODE_NORMAL && !audio.isMusicActive &&
            PlaybackEngine.isMusicVoiceCommandCurrent(lease)
        val command = ticket.acceptFinal(language.code, transcript.text, current)
        if (!current) return VoicePrompt.Interrupted
        if (command == null) return VoicePrompt.NotUnderstood
        return if (PlaybackEngine.finishMusicVoiceCommand(lease, command)) VoicePrompt.Applied
        else VoicePrompt.Unsupported
    } catch (_: TimeoutCancellationException) {
        return VoicePrompt.Interrupted
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: MusicVoiceCaptureException) {
        return if (failure.reason == MusicVoiceCaptureFailure.NoSpeech) VoicePrompt.NotUnderstood else VoicePrompt.Interrupted
    } catch (failure: SpeechException) {
        return if (failure.reason == SpeechError.ModelMissing || failure.reason == SpeechError.Integrity ||
            failure.reason == SpeechError.ModelIncompatible
        ) VoicePrompt.ModelMissing else VoicePrompt.Interrupted
    } catch (_: SecurityException) {
        return VoicePrompt.GrantMic
    } catch (_: IllegalStateException) {
        return VoicePrompt.Interrupted
    } catch (_: IllegalArgumentException) {
        return VoicePrompt.Unsupported
    } finally {
        ticket.cancel()
        PlaybackEngine.finishMusicVoiceCommand(
            lease, null, mayRestore = audio.mode == AudioManager.MODE_NORMAL && !audio.isMusicActive,
        )
    }
}

@Composable
internal fun MusicVoiceCommandButton(occurrenceId: String) {
    val context = LocalContext.current
    val service = remember(context) { SpeechService.get(context) }
    val settings by service.settings.settings.collectAsStateWithLifecycle()
    if (!settings.enabled || !settings.musicVoiceCommands) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var job by remember(occurrenceId) { mutableStateOf<Job?>(null) }
    var prompt by remember(occurrenceId) { mutableStateOf(VoicePrompt.Idle) }
    val finished = remember(occurrenceId) { AtomicBoolean() }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Never start from a permission callback: the trigger, activity or track might be gone.
        prompt = if (granted) VoicePrompt.Idle else VoicePrompt.GrantMic
    }
    DisposableEffect(lifecycle, occurrenceId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                job?.cancel()
                prompt = VoicePrompt.Idle
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            job?.cancel()
        }
    }

    val action = when (prompt) {
        VoicePrompt.Listening -> R.string.music_voice_finish
        VoicePrompt.Preparing, VoicePrompt.Processing -> R.string.music_voice_cancel
        else -> R.string.music_voice_button
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(
            onClick = {
                when (prompt) {
                    VoicePrompt.Listening -> {
                        finished.set(true)
                        prompt = VoicePrompt.Processing
                    }
                    VoicePrompt.Preparing, VoicePrompt.Processing -> {
                        job?.cancel()
                        prompt = VoicePrompt.Idle
                    }
                    else -> if (job?.isActive != true && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        if (!context.canRecordMusicCommand()) {
                            requestMic.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            val language = settings.language
                            finished.set(false)
                            prompt = VoicePrompt.Preparing
                            job = scope.launch {
                                prompt = runMusicVoiceCommand(
                                    context.applicationContext, service, language, finished,
                                    canCapture = {
                                        val current = service.settings.settings.value
                                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                                            context.canRecordMusicCommand() && current.enabled && current.musicVoiceCommands &&
                                            current.language == language &&
                                            PlaybackEngine.state.value.item?.occurrenceId == occurrenceId
                                    },
                                    onListening = { prompt = VoicePrompt.Listening },
                                )
                            }
                        }
                    }
                }
            },
            modifier = Modifier.testTag("music-voice-command"),
        ) {
            Text(stringResource(action))
        }
        if (prompt.text != 0) {
            Text(stringResource(prompt.text), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
