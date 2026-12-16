package com.beykus.beygram.ui.screens.chat

import android.content.Context
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextRange
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.DictationCaptureRejected
import com.beykus.beygram.data.speech.BoundedSpeechPcmTap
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
import com.beykus.beygram.ui.speech.downloadFailureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

internal enum class DictationPhase {
    Idle,
    Preparing,
    Listening,
    Paused,
    Finalizing,
    Reviewing,
    Failed,
}

/**
 * Everything the composer needs to draw an inline dictation session. The draft is deliberately absent: the session
 * never edits it until the user finishes, so cancelling preserves the previous draft and any manual edits by design.
 */
internal data class DictationUiState(
    val phase: DictationPhase = DictationPhase.Idle,
    val elapsedMs: Long = 0L,
    val level: Float = 0f,
    val stableText: String = "",
    val draftText: String = "",
    val failure: Int? = null,
    val hasVoice: Boolean = false,
    val sendingVoice: Boolean = false,
    val reviewedText: String = "",
    val handsFree: Boolean = false,
) {
    val isActive: Boolean get() = phase != DictationPhase.Idle
    val canFinish: Boolean get() = phase == DictationPhase.Listening || phase == DictationPhase.Paused
    val canPause: Boolean get() = phase == DictationPhase.Listening
    val canResume: Boolean get() = phase == DictationPhase.Paused
    val canSendVoice: Boolean get() = !sendingVoice && (phase == DictationPhase.Listening ||
        phase == DictationPhase.Paused || ((phase == DictationPhase.Failed || phase == DictationPhase.Reviewing) && hasVoice))
    val canInsertPartial: Boolean get() = phase == DictationPhase.Failed && hasLiveText
    val hasLiveText: Boolean get() = stableText.isNotBlank() || draftText.isNotBlank()
}

/**
 * Owns one microphone/PCM session and the live recognition stream. It is created per chat/topic/language and is
 * disposed with the composition; it never owns the user's draft. `onText` is called exactly once, only after the
 * user explicitly finishes and recognition produced a non-blank result.
 */
internal class DictationSession(
    context: Context,
    private val scope: CoroutineScope,
    private val service: SpeechService,
    private val language: SpeechLanguage,
    private val canCapture: () -> Boolean,
    private val onRecording: (Boolean) -> Unit,
    private val onText: (String) -> Boolean,
    private val onVoice: (OutgoingMedia) -> Unit,
    private val canHandOffVoice: () -> Boolean = { true },
    /** Called only if the opt-in PCM microphone cannot start before it has captured any audio. */
    private val onCaptureUnavailable: () -> Unit = {},
    private val captureAudio: suspend (
        File, () -> Boolean, () -> Boolean, () -> Boolean, (SpeechPcm, Long) -> Unit
    ) -> Int = ::captureDictation,
    private val encodeAudio: suspend (File, File) -> Unit = ::encodeDictationVoice,
    private val deleteUnsentUpload: suspend (File) -> Unit = { it.deleteRecursively() },
    private val recognizeAudio: suspend (File) -> SpeechTranscript = { raw ->
        service.recognize(language) { readDictationPcm(raw) }
    },
    private val prepareCaptureDirectory: suspend (File) -> File = { cacheDirectory ->
        withContext(Dispatchers.IO) {
            Files.createTempDirectory(cacheDirectory.toPath(), "dictation-").toFile()
        }
    },
) {
    private val appContext = context.applicationContext
    private val mutableUi = mutableStateOf(DictationUiState())
    val ui: State<DictationUiState> = mutableUi
    private val mutableSetup = mutableStateOf<DictationSetupUi?>(null)
    val setup: State<DictationSetupUi?> = mutableSetup

    private var sessionJob: Job? = null
    private var preparationJob: Job? = null
    private var downloadJob: Job? = null
    private var temporary: File? = null
    private var rawAudio: File? = null
    private var elapsedMs = 0L
    private var lastElapsedMs = 0L
    private val voiceEncoding = Mutex()
    private var voiceJob: Job? = null
    // Invalidates any capture/encoding coroutine that outlives a cancel or a new session.
    private var runId = 0L
    private var captureTiming: DictationCaptureTiming? = null
    private var reviewTiming: DictationCaptureTiming? = null
    private val paused = AtomicBoolean(false)
    private var applyingResumePolicy = false
    private var recordingPolicyOwner: Long? = null
    private val pauseRequestedDuringPreparation = AtomicBoolean(false)
    private val finishRequested = AtomicBoolean(false)
    private val voiceRequested = AtomicBoolean(false)
    private val overflow = AtomicBoolean(false)

    private val model get() = service.models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }

    /** Read model state before microphone permission, without downloading or capturing. */
    suspend fun inspectSetup(): DictationSetupUi? {
        val supported = runCatching { service.isSupported() }.getOrDefault(false)
        val selected = model
        if (!supported) return DictationSetupUi(false, null, false, 0f, R.string.bg_speech_unsupported, false)
        if (selected == null) return DictationSetupUi(false, null, false, 0f, R.string.bg_speech_model_missing, false)
        val installed = try {
            selected.id in service.models.installed()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        return if (installed) null else DictationSetupUi(true, selected.downloadMiB, false, 0f, null, false)
    }

    fun start(onReady: (() -> Unit)? = null) {
        if (mutableUi.value.phase != DictationPhase.Idle || !canCapture()) return
        val token = ++runId
        mutableUi.value = DictationUiState(phase = DictationPhase.Preparing)
        preparationJob = scope.launch {
            try {
                val setup = inspectSetup()
                if (runId != token) return@launch
                if (!canCapture()) {
                    mutableUi.value = DictationUiState()
                    return@launch
                }
                if (setup != null) presentSetup(setup)
                else if (onReady != null) {
                    mutableUi.value = DictationUiState()
                    onReady()
                } else startPreparedCapture()
            } finally {
                if (runId == token) preparationJob = null
            }
        }
    }

    fun startPreparedCapture() {
        if (!canCapture()) return
        captureTiming = DictationTimingLog.start()
        beginCapture(handsFree = true)
    }

    /**
     * Starts the voice-note/ASR shared capture without requiring an installed TinyASR model first. The capture and
     * OGG/Opus encoder remain useful when ASR is unavailable; the session then exposes the saved voice for explicit
     * sending instead of opening a second microphone or blocking ordinary voice capture on model setup.
     */
    fun startVoiceNote() {
        if (mutableUi.value.phase != DictationPhase.Idle || !canCapture()) return
        captureTiming = DictationTimingLog.start()
        beginCapture(handsFree = false)
    }

    fun download() {
        val selected = model ?: return
        if (downloadJob?.isActive == true) return
        mutableSetup.value = mutableSetup.value?.copy(downloading = true, progress = 0f, failure = null)
        downloadJob = scope.launch {
            try {
                service.models.download(selected, service.settings.settings.value.unmeteredOnly) { progress ->
                    mutableSetup.value = mutableSetup.value?.copy(progress = progress)
                }
                mutableSetup.value = mutableSetup.value?.copy(downloading = false, progress = 1f, readyToStart = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: SpeechException) {
                mutableSetup.value = mutableSetup.value?.copy(downloading = false, failure = downloadFailure(failure.reason))
            } catch (_: Exception) {
                mutableSetup.value = mutableSetup.value?.copy(downloading = false, failure = R.string.bg_speech_download_error)
            } finally {
                downloadJob = null
            }
        }
    }

    fun confirmStart(onReady: () -> Unit = ::startPreparedCapture) {
        if (mutableSetup.value?.readyToStart != true || !canCapture()) return
        mutableSetup.value = null
        onReady()
    }

    fun dismissSetup() {
        downloadJob?.cancel()
        downloadJob = null
        mutableSetup.value = null
        mutableUi.value = DictationUiState()
    }

    fun pause() {
        if (mutableUi.value.phase == DictationPhase.Preparing) {
            // A hold can be released before AudioRecord finishes opening. Remember that release so capture starts
            // paused instead of silently continuing after the user's finger is up.
            pauseRequestedDuringPreparation.set(true)
            return
        }
        if (mutableUi.value.phase != DictationPhase.Listening) return
        paused.set(true)
        mutableUi.value = mutableUi.value.copy(phase = DictationPhase.Paused, level = 0f)
        clearRecordingPolicy(runId)
    }

    /** Lifecycle stop is not a user pause: it invalidates all pending work and never resumes by itself. */
    fun stopForLifecycle() {
        when (dictationLifecycleStopAction(mutableUi.value.phase)) {
            DictationLifecycleStopAction.CancelPending -> {
                val cancelledToken = runId++
                captureTiming = null
                preparationJob?.cancel()
                preparationJob = null
                sessionJob?.cancel()
                sessionJob = null
                mutableUi.value = DictationUiState()
                clearRecordingPolicy(cancelledToken)
            }
            DictationLifecycleStopAction.PauseActive -> pause()
            DictationLifecycleStopAction.None -> Unit
        }
    }

    fun resume() {
        if (applyingResumePolicy || mutableUi.value.phase != DictationPhase.Paused || !canCapture()) return
        val token = runId
        // The PCM worker observes the atomic gate independently. Apply playback policy before it
        // may start recording (including the first frame after a hold released during preparation).
        applyingResumePolicy = true
        val applied = try {
            applyRecordingPolicy(token)
        } finally {
            applyingResumePolicy = false
        }
        if (!applied || runId != token || mutableUi.value.phase != DictationPhase.Paused) return
        if (!canCapture()) {
            rollbackRecordingPolicy(token)
            return
        }
        mutableUi.value = mutableUi.value.copy(phase = DictationPhase.Listening)
        paused.set(false)
    }

    fun finish() {
        when (mutableUi.value.phase) {
            DictationPhase.Listening, DictationPhase.Paused -> {
                captureTiming?.finishRequested()
                paused.set(false)
                finishRequested.set(true)
                mutableUi.value = mutableUi.value.copy(phase = DictationPhase.Finalizing, level = 0f)
            }
            DictationPhase.Failed -> reviewPartial()
            else -> Unit
        }
    }

    fun sendVoice() {
        if (!mutableUi.value.canSendVoice) return
        when (mutableUi.value.phase) {
            DictationPhase.Listening, DictationPhase.Paused -> {
                paused.set(false)
                voiceRequested.set(true)
                finishRequested.set(true)
                mutableUi.value = mutableUi.value.copy(phase = DictationPhase.Finalizing, level = 0f, sendingVoice = true)
            }
            DictationPhase.Failed, DictationPhase.Reviewing -> if (rawAudio != null) encodeAndSend()
            else -> Unit
        }
    }

    fun reviewPartial() {
        val state = mutableUi.value
        val text = listOf(state.stableText, state.draftText).filter(String::isNotBlank).joinToString(" ")
        if (state.phase == DictationPhase.Failed && text.isNotBlank()) showReview(text)
    }

    fun editReviewedText(text: String) {
        if (mutableUi.value.phase == DictationPhase.Reviewing) {
            mutableUi.value = mutableUi.value.copy(reviewedText = text, failure = null)
        }
    }

    /** Only clear the captured material after the current composer accepted the explicit text action. */
    fun acceptReviewedText(): Boolean {
        val state = mutableUi.value
        val text = state.reviewedText.trim()
        if (state.phase != DictationPhase.Reviewing || text.isEmpty()) return false
        if (!onText(text)) {
            mutableUi.value = state.copy(failure = R.string.bg_speech_draft_target_changed)
            return false
        }
        reviewTiming?.let(DictationTimingLog::draftCommitted)
        captureTiming = null
        reviewTiming = null
        sessionJob = null
        mutableUi.value = DictationUiState()
        cleanup()
        return true
    }

    fun cancel() {
        val cancelledToken = runId++
        stopSession()
        voiceJob?.cancel()
        voiceJob = null
        mutableSetup.value = null
        mutableUi.value = DictationUiState()
        clearRecordingPolicy(cancelledToken)
        cleanup()
    }

    fun dispose() {
        val cancelledToken = runId++
        stopSession()
        voiceJob?.cancel()
        voiceJob = null
        mutableUi.value = DictationUiState()
        clearRecordingPolicy(cancelledToken)
        cleanup()
    }

    private fun applyRecordingPolicy(token: Long): Boolean {
        if (runId != token) return false
        if (recordingPolicyOwner == token) return true
        recordingPolicyOwner = token
        return try {
            onRecording(true)
            runId == token && recordingPolicyOwner == token
        } catch (_: Exception) {
            rollbackRecordingPolicy(token)
            false
        }
    }

    private fun rollbackRecordingPolicy(token: Long) {
        try {
            clearRecordingPolicy(token)
        } catch (_: Exception) {
            // The token was already released locally. A retry must call the policy again,
            // even if the best-effort callback to undo a partial application also failed.
        }
    }

    private fun clearRecordingPolicy(token: Long) {
        // A cancelled read can unwind after another take has already applied its policy.
        if (recordingPolicyOwner != token) return
        recordingPolicyOwner = null
        onRecording(false)
    }

    private fun stopSession() {
        captureTiming = null
        reviewTiming = null
        finishRequested.set(true)
        paused.set(false)
        voiceRequested.set(false)
        sessionJob?.cancel()
        sessionJob = null
        preparationJob?.cancel()
        preparationJob = null
        downloadJob?.cancel()
        downloadJob = null
    }

    private fun presentSetup(state: DictationSetupUi) {
        captureTiming = null
        mutableUi.value = DictationUiState()
        mutableSetup.value = state
    }

    private fun beginCapture(handsFree: Boolean) {
        if (sessionJob?.isActive == true) return
        if (!canCapture()) {
            mutableUi.value = DictationUiState()
            return
        }
        val token = ++runId
        paused.set(false)
        pauseRequestedDuringPreparation.set(false)
        mutableUi.value = DictationUiState(phase = DictationPhase.Preparing, handsFree = handsFree)
        val timing = captureTiming
        sessionJob = scope.launch { captureLoop(token, timing) }
    }

    private suspend fun captureLoop(token: Long, timing: DictationCaptureTiming?) {
        val tap = BoundedSpeechPcmTap()
        try {
            val directory = prepareCaptureDirectory(appContext.cacheDir)
            if (runId != token || !canCapture()) {
                runCatching { directory.deleteRecursively() }
                if (runId == token) mutableUi.value = DictationUiState()
                return
            }
            temporary = directory
            val raw = File(directory, "voice.pcm")
            rawAudio = raw
            paused.set(pauseRequestedDuringPreparation.getAndSet(false))
            finishRequested.set(false)
            voiceRequested.set(false)
            overflow.set(false)
            lastElapsedMs = 0L
            if (runId != token || !canCapture()) {
                cleanup()
                return
            }
            mutableUi.value = mutableUi.value.copy(phase = if (paused.get()) DictationPhase.Paused else DictationPhase.Listening)
            if (!paused.get() && !applyRecordingPolicy(token)) {
                if (runId == token) {
                    cleanup()
                    fail(token, R.string.voice_recorder_start_failed, keepVoice = false)
                }
                return
            }
            coroutineScope {
                val live = async {
                    try {
                        service.stream(language, tap.flow) { event ->
                            withContext(Dispatchers.Main.immediate) {
                                if (runId == token) applyPartial(event, timing?.takeIf { it === captureTiming })
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
                val frames = withContext(Dispatchers.IO) {
                    captureAudio(raw, { paused.get() }, { finishRequested.get() }, canCapture) { block, milliseconds ->
                        if (timing != null && block.count > 0) timing.firstPcm()
                        lastElapsedMs = milliseconds
                        if (!overflow.get() && !tap.offer(block)) {
                            overflow.set(true)
                            tap.close()
                        }
                        val level = pcmLevel(block)
                        scope.launch(Dispatchers.Main.immediate) {
                            val current = mutableUi.value
                            if (runId == token && (current.phase == DictationPhase.Listening || current.phase == DictationPhase.Paused)) {
                                mutableUi.value = current.copy(elapsedMs = milliseconds, level = level)
                            }
                        }
                    }
                }
                if (runId == token) clearRecordingPolicy(token)
                tap.close()
                if (runId != token) return@coroutineScope
                rawAudio = raw.takeIf { frames > 0 }
                elapsedMs = lastElapsedMs
                if (frames <= 0) {
                    fail(token, R.string.voice_recorder_too_short, keepVoice = false)
                    return@coroutineScope
                }
                mutableUi.value = mutableUi.value.copy(
                    phase = DictationPhase.Finalizing,
                    level = 0f,
                    hasVoice = true,
                    elapsedMs = elapsedMs,
                )
                if (voiceRequested.get()) {
                    live.cancelAndJoin()
                    encodeAndSend()
                    return@coroutineScope
                }
                val result = try {
                    if (overflow.get()) {
                        live.cancel()
                        live.join()
                        recognizeAudio(raw)
                    } else {
                        live.await() ?: recognizeAudio(raw)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (runId != token) return@coroutineScope
                val text = result?.text.orEmpty()
                if (text.isNotBlank()) {
                    showReview(text, timing)
                } else {
                    fail(
                        token,
                        if (result == null) R.string.bg_speech_recognition_error else R.string.bg_speech_no_words,
                        keepVoice = true,
                    )
                }
            }
        } catch (_: DictationCaptureRejected) {
            if (runId == token) {
                sessionJob = null
                mutableUi.value = DictationUiState()
                cleanup()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (runId != token) return
            val raw = rawAudio
            if (raw == null || raw.length() == 0L) {
                sessionJob = null
                mutableUi.value = DictationUiState()
                cleanup()
                clearRecordingPolicy(token)
                if (runId == token) onCaptureUnavailable()
            } else {
                fail(token, R.string.voice_recorder_start_failed, keepVoice = true)
            }
        } finally {
            tap.close()
            if (runId == token) clearRecordingPolicy(token)
        }
    }

    private fun applyPartial(event: SpeechPartial, timing: DictationCaptureTiming?) {
        val current = mutableUi.value
        if (current.phase != DictationPhase.Listening && current.phase != DictationPhase.Paused) return
        val stable = SpeechTranscript(language.code, event.committed + event.stable).text
        val draft = SpeechTranscript(language.code, event.draft).text
        mutableUi.value = current.copy(stableText = stable, draftText = draft)
        if (timing != null && (stable.isNotBlank() || draft.isNotBlank())) timing.firstPartial()
    }

    private fun fail(token: Long, message: Int, keepVoice: Boolean) {
        if (mutableUi.value.phase == DictationPhase.Idle) return
        mutableUi.value = mutableUi.value.copy(
            phase = DictationPhase.Failed,
            level = 0f,
            failure = message,
            hasVoice = keepVoice && rawAudio != null,
            sendingVoice = false,
        )
        clearRecordingPolicy(token)
    }

    private fun showReview(text: String, timing: DictationCaptureTiming? = null) {
        reviewTiming = timing?.takeIf { it === captureTiming }
        sessionJob = null
        mutableUi.value = mutableUi.value.copy(
            phase = DictationPhase.Reviewing,
            reviewedText = text,
            level = 0f,
            failure = null,
        )
    }

    private fun encodeAndSend() {
        val raw = rawAudio ?: return
        if (voiceJob?.isActive == true) return
        val token = runId
        mutableUi.value = mutableUi.value.copy(
            phase = DictationPhase.Finalizing,
            sendingVoice = true,
            failure = null,
        )
        voiceJob = scope.launch {
            val target = File(appContext.filesDir, "uploads/${UUID.randomUUID()}/voice-note.ogg")
            var handedOff = false
            var retryFailure: Int? = null
            try {
                withContext(Dispatchers.IO) {
                    // A cancelled codec can still be releasing. Queue the new session's explicit send
                    // instead of dropping it, without running two encoders or reviving the old handoff.
                    voiceEncoding.withLock {
                        check(target.parentFile?.mkdirs() == true)
                        encodeAudio(raw, target)
                    }
                }
                if (runId != token) return@launch
                if (!canHandOffVoice()) {
                    retryFailure = R.string.bg_speech_draft_target_changed
                    return@launch
                }
                onVoice(OutgoingMedia(
                    path = target.absolutePath,
                    fileName = target.name,
                    mimeType = com.beykus.beygram.data.speech.VOICE_NOTE_MIME_TYPE,
                    kind = MediaKind.Voice,
                    durationSeconds = (elapsedMs / 1000).toInt().coerceAtLeast(1),
                ))
                handedOff = true
                reviewTiming = null
                captureTiming = null
                sessionJob = null
                mutableUi.value = DictationUiState()
                cleanup()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                retryFailure = R.string.bg_speech_voice_encode_error
            } finally {
                if (!handedOff) withContext(NonCancellable + Dispatchers.IO) {
                    target.parentFile?.let { deleteUnsentUpload(it) }
                }
                val failure = retryFailure
                if (failure != null && runId == token) {
                    // The first tap on an enabled retry must not be fenced by the old job's cleanup.
                    voiceJob = null
                    mutableUi.value = mutableUi.value.copy(
                        phase = if (mutableUi.value.reviewedText.isNotBlank()) DictationPhase.Reviewing else DictationPhase.Failed,
                        sendingVoice = false,
                        failure = failure,
                    )
                }
            }
        }
    }

    private fun cleanup() {
        rawAudio = null
        val directory = temporary ?: return
        temporary = null
        runCatching { directory.deleteRecursively() }
    }

    private fun downloadFailure(reason: SpeechError): Int =
        reason.downloadFailureText ?: R.string.bg_speech_download_error
}

/** Peak level of one PCM block, scaled for a compact composer meter. */
private fun pcmLevel(pcm: SpeechPcm): Float {
    if (pcm.count <= 0) return 0f
    var peak = 0f
    for (index in 0 until pcm.count) {
        val sample = abs(pcm.samples[index])
        if (sample > peak) peak = sample
    }
    return (peak * 3.5f).coerceIn(0f, 1f)
}

/**
 * Inserts a recognized phrase at the composer cursor as one normal draft edit. A single separating space is added
 * only when the phrase would otherwise touch an existing word. Formatting entities are adjusted by [insertAtSelection].
 */
internal fun insertDictationText(text: String, selection: TextRange, recognized: String): ComposerTextEdit {
    val phrase = recognized.trim()
    if (phrase.isEmpty()) return ComposerTextEdit(text, selection)
    val start = selection.min.coerceIn(0, text.length)
    val end = selection.max.coerceIn(start, text.length)
    val leading = start > 0 && !text[start - 1].isWhitespace()
    val trailing = end < text.length && !text[end].isWhitespace()
    val insert = buildString {
        if (leading) append(' ')
        append(phrase)
        if (trailing) append(' ')
    }
    // The cursor replacement is known even when the recognized text shares a prefix with the selected text.
    // Preserve that exact range so entity adjustment does not mistake an identical prefix for untouched input.
    return insertAtSelection(text, TextRange(start, end), insert).copy(replaced = TextRange(start, end))
}
