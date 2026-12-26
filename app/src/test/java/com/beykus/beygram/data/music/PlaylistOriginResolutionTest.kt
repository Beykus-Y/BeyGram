package com.beykus.beygram.data.music

import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.playback.PlaybackOrigin
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistOriginResolutionTest {
    private val account = "playlist-account"

    @Test fun duplicateOriginsAndMissingRowsShareOneLookupWithoutChangingPositions() = runTest {
        val playable = PlaybackOrigin(1L, 10L, account)
        val missing = PlaybackOrigin(1L, 20L, account)
        val otherChat = PlaybackOrigin(2L, playable.messageId, account)
        val foreignAccount = PlaybackOrigin(1L, playable.messageId, "other-account")
        val protected = PlaybackOrigin(3L, playable.messageId, account)
        val origins = listOf(playable, null, otherChat, missing, foreignAccount, playable, protected, missing, otherChat)
        val repository = TracksRepository { chatId, messageId ->
            if (messageId == missing.messageId) null else ChatMessage(
                id = messageId, chatId = chatId, text = "", time = "", isOutgoing = false,
                media = MessageMedia(MediaKind.Audio, fileId = chatId.toInt(), fileName = "track.mp3"),
            )
        }

        val results = resolvePlaylistTracks(repository, account, playlist(origins))
        assertEquals(listOf(playable, null, otherChat, null, null, playable, null, null, otherChat), results.map { it?.origin })
        assertEquals(
            mapOf(1L to 10L to 1, 1L to 20L to 1, 2L to 10L to 1),
            repository.requests.groupingBy { it }.eachCount(),
        )

        // A different open must recheck access and availability rather than reusing a stale result.
        resolvePlaylistTracks(repository, account, playlist(listOf(playable)))
        assertEquals(2, repository.requests.count { it == (1L to 10L) })
    }

    @Test fun cancellationCancelsTheOnlySharedLookup() = runTest {
        val entered = CompletableDeferred<Unit>()
        val ended = CompletableDeferred<Unit>()
        val origin = PlaybackOrigin(1L, 10L, account)
        val repository = TracksRepository { _, _ ->
            try {
                entered.complete(Unit)
                awaitCancellation()
            } finally {
                ended.complete(Unit)
            }
        }
        val opening = launch {
            resolvePlaylistTracks(repository, account, playlist(List(20) { origin }))
        }
        entered.await()
        opening.cancelAndJoin()

        assertTrue(ended.isCompleted)
        assertEquals(listOf(1L to 10L), repository.requests)
    }


    @Test fun coldOriginsShareOnlyTheChatFetchAndKeepInputOrder() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val repository = ColdTracksRepository(account) { chatId, _ ->
            entered.complete(Unit)
            release.await()
            preview(chatId)
        }
        val origins = List(12) { index -> PlaybackOrigin(1, (20 - index).toLong(), account) }
        val opening = async { resolvePlaylistTracks(repository, account, playlist(origins)) }
        entered.await()
        runCurrent()
        assertEquals(listOf(1L), repository.chatRequests)
        assertTrue(repository.messageRequests.isEmpty())
        release.complete(Unit)
        assertEquals(origins, opening.await().map { it?.origin })
        assertEquals(origins.toSet(), repository.messageRequests.toSet())
        assertEquals(origins.size, repository.messageRequests.size)
        assertEquals(listOf(1L), repository.chatRequests)
    }

    @Test fun protectionIsCheckedAgainAfterTheSharedFetch() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val repository = ColdTracksRepository(account) { chatId, _ ->
            entered.complete(Unit)
            release.await()
            preview(chatId).copy(hasProtectedContent = true)
        }
        val origins = listOf(PlaybackOrigin(1, 21, account), PlaybackOrigin(1, 22, account))
        val opening = async { resolvePlaylistTracks(repository, account, playlist(origins)) }
        entered.await()
        runCurrent()
        release.complete(Unit)
        assertEquals(listOf(null, null), opening.await())
        assertEquals(listOf(1L), repository.chatRequests)
        assertTrue(repository.messageRequests.isEmpty())
    }

    @Test fun transientSharedMissDoesNotConsumeAnotherOriginsRetry() = runTest {
        val entered = CompletableDeferred<Unit>()
        val finishFirst = CompletableDeferred<Unit>()
        val repository = ColdTracksRepository(account) { chatId, ordinal ->
            if (ordinal == 1) {
                entered.complete(Unit)
                finishFirst.await()
                null
            } else preview(chatId)
        }
        val first = PlaybackOrigin(1, 31, account)
        val second = PlaybackOrigin(1, 32, account)
        val opening = async { resolvePlaylistTracks(repository, account, playlist(listOf(first, second))) }
        entered.await()
        runCurrent()
        assertEquals(listOf(1L), repository.chatRequests)
        finishFirst.complete(Unit)
        assertEquals(listOf(null, second), opening.await().map { it?.origin })
        assertEquals(listOf(1L, 1L), repository.chatRequests)
        assertEquals(listOf(second), repository.messageRequests)
        assertEquals(first, resolvePlaylistTracks(repository, account, playlist(listOf(first))).single()?.origin)
    }

    @Test fun cancelledAccountCannotShareAnInflightChatWithTheNewAccount() = runTest {
        val oldEntered = CompletableDeferred<Unit>()
        val oldEnded = CompletableDeferred<Unit>()
        val old = ColdTracksRepository(account) { _, _ ->
            try {
                oldEntered.complete(Unit)
                awaitCancellation()
            } finally {
                oldEnded.complete(Unit)
            }
        }
        val previous = listOf(PlaybackOrigin(10, 1, account), PlaybackOrigin(10, 2, account))
        val oldOpening = launch { resolvePlaylistTracks(old, account, playlist(previous)) }
        oldEntered.await()
        runCurrent()
        assertEquals(listOf(10L), old.chatRequests)

        val owner = "new-account"
        val current = ColdTracksRepository(owner) { chatId, _ -> preview(chatId) }
        val wanted = PlaybackOrigin(10, 1, owner)
        assertEquals(
            listOf(null, wanted),
            resolvePlaylistTracks(current, owner, playlist(listOf(previous[0], wanted))).map { it?.origin },
        )
        oldOpening.cancelAndJoin()
        assertTrue(oldEnded.isCompleted)
        assertTrue(old.messageRequests.isEmpty())
        assertEquals(listOf(10L), current.chatRequests)
        assertEquals(listOf(wanted), current.messageRequests)
    }

    private class ColdTracksRepository(
        private val owner: String,
        private val fetch: suspend (Long, Int) -> ChatPreview?,
    ) : TelegramRepository by unusedTelegramRepository() {
        private val rows = mutableMapOf<Long, MutableStateFlow<ChatPreview?>>()
        val chatRequests = mutableListOf<Long>()
        val messageRequests = mutableListOf<PlaybackOrigin>()
        private fun row(chatId: Long): MutableStateFlow<ChatPreview?> =
            rows.getOrPut(chatId) { MutableStateFlow(null) }

        override fun observeChat(chatId: Long): StateFlow<ChatPreview?> = row(chatId)

        override suspend fun loadChat(chatId: Long): Result<Unit> {
            chatRequests += chatId
            val preview = fetch(chatId, chatRequests.count { it == chatId })
                ?: return Result.failure(IllegalStateException("synthetic transient miss"))
            row(chatId).value = preview
            return Result.success(Unit)
        }

        override fun observeFile(fileId: Int): StateFlow<MediaFileState> = MutableStateFlow(MediaFileState(fileId))

        override suspend fun singleMessage(chatId: Long, messageId: Long): Result<ChatMessage?> {
            messageRequests += PlaybackOrigin(chatId, messageId, owner)
            return Result.success(ChatMessage(
                id = messageId, chatId = chatId, text = "", time = "", isOutgoing = false,
                media = MessageMedia(MediaKind.Audio, fileId = messageId.toInt(), fileName = "track.mp3"),
            ))
        }
    }

    private fun preview(id: Long) = ChatPreview(id, "", "", UiText.Raw(""), "", 0, 0L)

    private fun playlist(origins: List<PlaybackOrigin?>) = origins.mapIndexed { index, origin ->
        PlaylistTrack("entry-$index", "", "", "", 0, origin, 0L)
    }

    private class TracksRepository(
        private val message: suspend (Long, Long) -> ChatMessage?,
    ) : TelegramRepository by unusedTelegramRepository() {
        val requests = mutableListOf<Pair<Long, Long>>()

        override fun observeChat(chatId: Long): StateFlow<ChatPreview?> = MutableStateFlow(
            ChatPreview(chatId, "", "", UiText.Raw(""), "", 0, 0L, hasProtectedContent = chatId == 3L)
        )

        override fun observeFile(fileId: Int): StateFlow<MediaFileState> = MutableStateFlow(MediaFileState(fileId))

        override suspend fun singleMessage(chatId: Long, messageId: Long): Result<ChatMessage?> {
            requests += chatId to messageId
            return Result.success(message(chatId, messageId))
        }
    }
}

private fun unusedTelegramRepository(): TelegramRepository = Proxy.newProxyInstance(
    TelegramRepository::class.java.classLoader,
    arrayOf(TelegramRepository::class.java),
) { _, method, _ -> error("Unexpected repository call: ${method.name}") } as TelegramRepository
