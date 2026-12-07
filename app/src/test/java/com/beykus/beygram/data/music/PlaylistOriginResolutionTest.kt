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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
