package com.beykus.beygram.ui.screens.chat

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
    val messages = remember(accountId, chatId, protectedChat, settings.enabled, settings.language) {
        LocalMessageSpeech(context, accountId, scope, service)
    }
    val transcriptions by messages.states.collectAsStateWithLifecycle()
    DisposableEffect(messages) {
        onDispose { messages.close() }
    }
    return ChatSpeech(service, settings, messages, transcriptions)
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
    context: Context,
    private val account: String,
    private val scope: CoroutineScope,
    private val service: SpeechService,
) {
    private val cache = MessageSpeechCache(context.applicationContext)
    private val jobs = mutableMapOf<Long, Job>()
    val states = MutableStateFlow<Map<Long, LocalSpeechState>>(emptyMap())

    fun run(
        message: ChatMessage,
        language: SpeechLanguage,
        persist: Boolean,
        observeFile: (Int) -> StateFlow<MediaFileState>,
        downloadFile: (Int) -> Unit,
        retry: Boolean = false,
    ) {
        if (!message.canTranscribeLocally() || jobs.containsKey(message.id)) return
        val media = message.media ?: return
        val previousFailure = states.value[message.id] as? LocalSpeechState.Failed
        val repairModel = retry && previousFailure?.reason == SpeechError.Integrity
        update(message.id, LocalSpeechState.Pending(null))
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (!service.isSupported()) throw SpeechException(SpeechError.Unsupported)
                val model = service.models.models.firstOrNull { it.id == language.modelId && language.code in it.languages }
                    ?: throw SpeechException(SpeechError.LanguageUnavailable)
                val key = MessageSpeechKey(account, message.chatId, message.id, media.fileId, language, model.revision)
                val cached = if (persist && !retry) cache.read(key) else null
                if (cached != null) {
                    update(message.id, LocalSpeechState.Ready(cached))
                    return@launch
                }
                if (repairModel || model.id !in service.models.installed()) {
                    if (!retry) {
                        update(message.id, LocalSpeechState.NeedsModel(model.downloadMiB))
                        return@launch
                    }
                    var lastPercent = -1
                    service.models.download(model, service.settings.settings.value.unmeteredOnly) { fraction ->
                        val percent = (fraction * 100).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            update(message.id, LocalSpeechState.Pending(fraction, LocalSpeechPhase.DownloadingModel))
                        }
                    }
                }
                val file = observeFile(media.fileId)
                val path = file.value.localPath ?: run {
                    update(message.id, LocalSpeechState.Pending(null, LocalSpeechPhase.DownloadingInput))
                    if (!file.value.isDownloading) downloadFile(media.fileId)
                    withTimeoutOrNull(120_000L) { file.first { it.localPath != null || it.error != null }.localPath }
                        ?: throw SpeechException(SpeechError.InvalidAudio)
                }
                update(message.id, LocalSpeechState.Pending(null))
                var lastProgress = -1
                val result = service.recognize(language, progress = { fraction ->
                    val step = (fraction * 20).toInt()
                    if (step > lastProgress) {
                        lastProgress = step
                        update(message.id, LocalSpeechState.Pending(fraction))
                    }
                }) { decodeSpeechAudio(path) }
                if (persist) cache.save(key, result)
                update(message.id, LocalSpeechState.Ready(result))
            } catch (cancelled: CancellationException) {
                update(message.id, null)
                throw cancelled
            } catch (failure: SpeechException) {
                update(message.id, LocalSpeechState.Failed(failure.reason))
            } catch (_: Exception) {
                update(message.id, LocalSpeechState.Failed(SpeechError.Recognition))
            } finally {
                jobs.remove(message.id)
            }
        }
        jobs[message.id] = job
        job.start()
    }

    fun cancel(messageId: Long) {
        jobs[messageId]?.cancel()
    }

    fun close() {
        jobs.values.toList().forEach { it.cancel() }
        states.value = emptyMap()
    }

    private fun update(messageId: Long, state: LocalSpeechState?) {
        states.update { if (state == null) it - messageId else it + (messageId to state) }
    }
}
