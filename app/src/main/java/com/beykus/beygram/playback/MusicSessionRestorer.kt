package com.beykus.beygram.playback

import android.content.Context
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageSendState
import com.beykus.beygram.domain.repository.TelegramRepository
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Rehydrates each persisted origin from the *current* TDLib account, never from stale file paths or file IDs.
 * A missing/deleted/protected message is dropped. The saved track itself must still resolve, or nothing is restored.
 */
suspend fun restoreMusicSession(
    context: Context,
    repository: TelegramRepository,
    saved: SavedMusicSession
): Boolean {
    if (PlaybackEngine.state.value.item != null) return false
    val verified = resolveMusicOrigins(repository, saved.accountId, saved.origins)
    // The saved track must still resolve. A lookup that fails right after connecting looks the same as a deleted message,
    // so no other track takes its place: nothing is restored and the record stays until it expires.
    val selected = verified.getOrNull(saved.currentIndex) ?: return false
    val queue = verified.filterNotNull()
    val index = queue.indexOfFirst { it.key == selected.key }
    if (index < 0) return false
    val positionMs = saved.positionMs
    PlaybackEngine.restoreQueue(
        context,
        queue,
        index,
        PlaybackQueueSource(
            saved.accountId, repository::observeFile, repository::downloadFile, repository::autoDownloadFile
        ),
        positionMs,
        saved.shuffle,
        saved.repeat
    )
    return PlaybackEngine.state.value.item?.key == selected.key &&
        PlaybackEngine.state.value.playing == false && PlaybackEngine.state.value.intentPlaying == false
}

/**
 * Resolves Telegram origins against the account's *current* TDLib state, with at most six lookups in flight.
 * The result keeps the input positions: a null slot means the message is gone, protected, secret, not audio, or not sent.
 * Callers decide what a gap means; nothing is dropped silently here. An origin that belongs to another account is never
 * looked up in this repository.
 */
suspend fun resolveMusicOrigins(
    repository: TelegramRepository,
    accountId: String,
    origins: List<PlaybackOrigin?>
): List<PlaybackItem?> {
    val semaphore = Semaphore(6)
    val coldChats = ColdOriginChatLoads(repository)
    return coroutineScope {
        // Share successes and nulls only within this resolution, keyed by the complete identity.
        // Project back onto the original playlist so duplicate entries and gaps keep their positions.
        val requested = origins.asSequence().filterNotNull().filter { it.accountId == accountId }.distinct()
        val lookups = requested.associateWith { origin ->
            async { semaphore.withPermit { resolveMusicOrigin(repository, accountId, origin, coldChats) } }
        }
        origins.map { origin -> origin?.let(lookups::get)?.await() }
    }
}

private suspend fun resolveMusicOrigin(
    repository: TelegramRepository,
    accountId: String,
    origin: PlaybackOrigin?,
    coldChats: ColdOriginChatLoads,
): PlaybackItem? {
    if (origin == null || origin.accountId != accountId) return null
    val chat = repository.observeChat(origin.chatId).value
        ?: run {
            coldChats.load(origin.chatId)
            repository.observeChat(origin.chatId).value
        }
    if (chat == null || chat.isSecret || chat.hasProtectedContent) return null
    // Only the message is needed. A context page here cost three TDLib requests and 40 mapped messages per track,
    // which held a whole playlist start for seconds.
    val message = repository.singleMessage(origin.chatId, origin.messageId).getOrNull()
        ?.takeIf { it.chatId == origin.chatId && it.id == origin.messageId }
        ?: return null
    val media = message.media ?: return null
    if (media.kind != MediaKind.Audio || media.isSecret || media.isSecretChat ||
        message.isViewOnce || message.sendState != MessageSendState.Sent
    ) return null
    val file = repository.observeFile(media.fileId).value
    return media.playbackItem(
        file.localPath.orEmpty(),
        media.fileName.ifBlank { "Audio" },
        origin,
        accountId = accountId,
        sizeBytes = file.size
    )
}

/** Only in-flight reads are shared, inside one resolution of one account and repository. */
private class ColdOriginChatLoads(private val repository: TelegramRepository) {
    // Most restores use a warm chat preview. No map, delegate or monitor is needed on that path.
    private var coldRequests: ConcurrentHashMap<Long, CompletableDeferred<Unit>>? = null

    private fun requests(): ConcurrentHashMap<Long, CompletableDeferred<Unit>> = synchronized(this) {
        coldRequests ?: ConcurrentHashMap<Long, CompletableDeferred<Unit>>().also { coldRequests = it }
    }

    suspend fun load(chatId: Long) {
        val pending = requests()
        val mine = CompletableDeferred<Unit>()
        val shared = pending.putIfAbsent(chatId, mine)
        if (shared != null) {
            shared.await()
            currentCoroutineContext().ensureActive()
            // If the shared attempt produced no row, this origin still gets its own attempt as before.
            // Do not turn a transient failure into a cached failure for the remaining origins.
            if (repository.observeChat(chatId).value == null) repository.loadChat(chatId)
            return
        }
        try {
            currentCoroutineContext().ensureActive()
            // Another load might have populated the cache since the original origin observed a miss.
            if (repository.observeChat(chatId).value == null) repository.loadChat(chatId)
            mine.complete(Unit)
        } catch (failure: Throwable) {
            mine.completeExceptionally(failure)
            throw failure
        } finally {
            pending.remove(chatId, mine)
        }
    }
}
