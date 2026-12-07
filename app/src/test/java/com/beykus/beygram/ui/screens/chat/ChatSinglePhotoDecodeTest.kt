package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import java.nio.file.attribute.FileTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSinglePhotoDecodeTest {
    private val photo = MessageMedia(kind = MediaKind.Photo, fileId = 7, mimeType = "image/jpeg")
    private val completed = MediaFileState(id = 7, size = 128, localPath = "/photo.jpg")
    private val source = requireNotNull(
        chatSinglePhotoSource(true, "account-a", 7, "/photo.jpg", completed, photo, viewOnce = false)
    )
    private val key = AlbumThumbnailKey(source, "/photo.jpg", 128, FileTime.fromMillis(10), 1024)

    @Test
    fun onlyOrdinaryCompletedStaticPhotosMayShareTheirDecode() {
        assertEquals(
            source,
            chatSinglePhotoSource(true, "account-a", 7, "/photo.jpg", completed, photo, viewOnce = false)
        )
        assertNull(chatSinglePhotoSource(false, "account-a", 7, "/photo.jpg", completed, photo, viewOnce = false))
        assertNull(chatSinglePhotoSource(true, "account-a", 7, "/photo.jpg", completed, photo, viewOnce = true))
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed, photo.copy(isSecret = true), viewOnce = false
            )
        )
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed, photo.copy(isSecretChat = true), viewOnce = false
            )
        )
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed, photo.copy(hasSpoiler = true), viewOnce = false
            )
        )
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed, photo.copy(kind = MediaKind.Animation), viewOnce = false
            )
        )
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed, photo.copy(mimeType = "image/gif"), viewOnce = false
            )
        )
        assertNull(chatSinglePhotoSource(true, "", 7, "/photo.jpg", completed, photo, viewOnce = false))
        assertNull(chatSinglePhotoSource(true, "account-a", 8, "/photo.jpg", completed, photo, viewOnce = false))
        assertNull(chatSinglePhotoSource(true, "account-a", 7, "/other", completed, photo, viewOnce = false))
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed.copy(localPath = null), photo, viewOnce = false
            )
        )
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed.copy(isDownloading = true), photo, viewOnce = false
            )
        )
        assertNull(
            chatSinglePhotoSource(
                true, "account-a", 7, "/photo.jpg", completed.copy(isUploading = true), photo, viewOnce = false
            )
        )
    }

    @Test
    fun identicalSinglePhotoRequestsShareOneDecodeEvenWhenTheFirstConsumerLeaves() = runTest {
        val flights = AlbumThumbnailDecodeFlights<AlbumThumbnailKey, String>(backgroundScope)
        val gate = CompletableDeferred<String>()
        var calls = 0
        val first = async { flights.await(key) { calls++; gate.await() } }
        val second = async { flights.await(key.copy()) { calls++; gate.await() } }
        runCurrent()
        assertEquals(1, calls)
        first.cancelAndJoin()
        gate.complete("current photo")
        assertEquals("current photo", second.await())
        assertEquals(1, calls)
    }

    @Test
    fun accountFileVersionSizeAndDimensionUseSeparateSinglePhotoFlights() = runTest {
        val flights = AlbumThumbnailDecodeFlights<AlbumThumbnailKey, Int>(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val keys = listOf(
            key,
            key.copy(source = key.source.copy(accountId = "account-b")),
            key.copy(source = key.source.copy(fileId = 8)),
            key.copy(size = 129),
            key.copy(modified = FileTime.fromMillis(11)),
            key.copy(dimension = 768),
        )
        val readers = keys.mapIndexed { index, candidate ->
            async { flights.await(candidate) { calls++; gate.await(); index } }
        }
        runCurrent()
        assertEquals(keys.size, calls)
        gate.complete(Unit)
        assertEquals(keys.indices.toList(), readers.map { it.await() })
    }
}
