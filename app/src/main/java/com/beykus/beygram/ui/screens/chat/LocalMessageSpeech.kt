package com.beykus.beygram.ui.screens.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.data.speech.MessageSpeechCache
import com.beykus.beygram.data.speech.MessageSpeechKey
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechException
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.speech.SpeechSettings
import com.beykus.beygram.data.speech.SpeechTranscript
import com.beykus.beygram.data.speech.decodeSpeechAudio
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageSendState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class ChatSpeech(
    val service: SpeechService,
    val settings: SpeechSettings,
    val messages: LocalMessageSpeech,
    val transcriptions: Map<Long, LocalSpeechState>,
)

@Composable
internal fun rememberChatSpeech(accountId: String, chatId: Long, protectedChat: Boolean): ChatSpeech {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val service = remember(context) { SpeechService.get(context) }
    val settings by service.settings.settings.collectAsStateWithLifecycle()
    val sessions by MessageSpeechCache.shared.activeSessions.collectAsStateWithLifecycle()
    val authorization = sessions[accountId]
    val messages = remember(accountId, chatId, protectedChat, settings.enabled, settings.language, authorization) {
        LocalMessageSpeech(authorization, scope, service)
    }
    val transcriptions = collectLocalSpeechStates(authorization, messages.states)
    DisposableEffect(messages) {
        onDispose { messages.close() }
    }
    return ChatSpeech(service, settings, messages, transcriptions)
}

/** A lifecycle-paused collector must not keep the previous lease's last Ready map. */
@Composable
internal fun collectLocalSpeechStates(
    authorization: MessageSpeechCache.Session?,
    states: StateFlow<Map<Long, LocalSpeechState>>,
): Map<Long, LocalSpeechState> {
    if (authorization == null) return emptyMap()
    return key(authorization, states) { states.collectAsStateWithLifecycle().value }
}

internal enum class LocalSpeechPhase {
    DownloadingModel,
    DownloadingInput,
    Recognizing,
}

internal sealed interface LocalSpeechState {
    data class Pending(
        val fraction: Float?,
        val phase: LocalSpeechPhase = LocalSpeechPhase.Recognizing,
    ) : LocalSpeechState
    data class NeedsModel(val sizeMiB: Long) : LocalSpeechState
    data class Ready(val transcript: SpeechTranscript) : LocalSpeechState
    data class Failed(val reason: SpeechError) : LocalSpeechState
}

internal fun ChatMessage.canTranscribeLocally(): Boolean =
    sendState == MessageSendState.Sent && selfDestruct == null && (selfDestructInSeconds ?: 0) <= 0 &&
        media?.hasSpoiler != true && (media?.kind == MediaKind.Voice || media?.kind == MediaKind.VideoNote)

internal class LocalMessageSpeech(
    private val session: MessageSpeechCache.Session?,
    scope: CoroutineScope,
    private val service: SpeechService,
) {
    private val cache = MessageSpeechCache.shared
    private val attempts = LocalSpeechAttempts(scope)
    val states = attempts.states

    fun run(
        message: ChatMessage,
        language: SpeechLanguage,
        persist: Boolean,
        observeFile: (Int) -> StateFlow<MediaFileState>,
        downloadFile: (Int) -> Unit,
        retry: Boolean = false,
    ) {
        val authorization = session ?: return
        if (!cache.isCurrent(authorization) || !message.canTranscribeLocally()) return
        val media = message.media ?: return
        val previousFailure = states.value[message.id] as? LocalSpeechState.Failed
        val repairModel = retry && previousFailure?.reason == SpeechError.Integrity
        attempts.start(message.id) { publishState, ownsResult ->
            val publish: (LocalSpeechState?) -> Unit = { state ->
                cache.whileCurrent(authorization) { publishState(state) }
            }
            try {
                if (!service.isSupported()) throw SpeechException(SpeechError.Unsupported)
                val model = service.models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }
                    ?: throw SpeechException(SpeechError.LanguageUnavailable)
                val key = MessageSpeechKey(message.chatId, message.id, media.fileId, language, model.revision)
                val cached = if (persist && !retry) cache.read(authorization, key) else null
                if (cached != null) {
                    publish(LocalSpeechState.Ready(cached))
                    return@start
                }
                if (repairModel || model.id !in service.models.installed()) {
                    if (!retry) {
                        publish(LocalSpeechState.NeedsModel(model.downloadMiB))
                        return@start
                    }
                    var lastPercent = -1
                    service.models.download(model, service.settings.settings.value.unmeteredOnly) { fraction ->
                        val percent = (fraction * 100).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            publish(LocalSpeechState.Pending(fraction, LocalSpeechPhase.DownloadingModel))
                        }
                    }
                }
                if (!cache.isCurrent(authorization)) return@start
                val file = observeFile(media.fileId)
                val path = file.value.localPath ?: run {
                    publish(LocalSpeechState.Pending(null, LocalSpeechPhase.DownloadingInput))
                    if (!file.value.isDownloading) downloadFile(media.fileId)
                    withTimeoutOrNull(120_000L) { file.first { it.localPath != null || it.error != null }.localPath }
                        ?: throw SpeechException(SpeechError.InvalidAudio)
                }
                publish(LocalSpeechState.Pending(null))
                var lastProgress = -1
                if (!cache.isCurrent(authorization)) return@start
                val result = service.recognize(language, progress = { fraction ->
                    val step = (fraction * 20).toInt()
                    if (step > lastProgress) {
                        lastProgress = step
                        publish(LocalSpeechState.Pending(fraction))
                    }
                }) { decodeSpeechAudio(path) }
                if (persist) cache.save(authorization, key, result, canCommit = ownsResult)
                publish(LocalSpeechState.Ready(result))
            } catch (cancelled: CancellationException) {
                publish(null)
                throw cancelled
            } catch (failure: SpeechException) {
                publish(LocalSpeechState.Failed(failure.reason))
            } catch (_: Exception) {
                publish(LocalSpeechState.Failed(SpeechError.Recognition))
            }
        }
    }

    fun cancel(messageId: Long) = attempts.cancel(messageId)

    fun close() = attempts.close()
}

/** A cancelled native job can finish its cleanup after the user has already started the same message again. */
internal class LocalSpeechAttempts(private val scope: CoroutineScope) {
    private val lock = Any()
    private val jobs = mutableMapOf<Long, Job>()
    private var closed = false
    private val mutableStates = MutableStateFlow<Map<Long, LocalSpeechState>>(emptyMap())
    val states: StateFlow<Map<Long, LocalSpeechState>> = mutableStates

    fun start(messageId: Long, block: suspend (publish: (LocalSpeechState?) -> Unit, ownsResult: () -> Boolean) -> Unit) {
        val job = synchronized(lock) {
            if (closed || messageId in jobs) return
            lateinit var attempt: Job
            attempt = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    block(
                        { state ->
                            synchronized(lock) {
                                if (jobs[messageId] === attempt) update(messageId, state)
                            }
                        },
                        { synchronized(lock) { jobs[messageId] === attempt && attempt.isActive } },
                    )
                } finally {
                    synchronized(lock) {
                        if (jobs[messageId] === attempt) jobs.remove(messageId)
                    }
                }
            }
            jobs[messageId] = attempt
            update(messageId, LocalSpeechState.Pending(null))
            attempt
        }
        job.start()
    }

    fun cancel(messageId: Long) {
        val old = synchronized(lock) {
            val active = jobs.remove(messageId) ?: return
            update(messageId, null)
            active
        }
        old.cancel()
    }

    fun close() {
        val old = synchronized(lock) {
            closed = true
            val active = jobs.values.toList()
            jobs.clear()
            mutableStates.value = emptyMap()
            active
        }
        old.forEach { it.cancel() }
    }

    private fun update(messageId: Long, state: LocalSpeechState?) {
        mutableStates.update { if (state == null) it - messageId else it + (messageId to state) }
    }
}
