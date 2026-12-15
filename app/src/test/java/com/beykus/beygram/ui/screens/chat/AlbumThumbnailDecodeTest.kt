package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.MediaFileState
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
class AlbumThumbnailDecodeTest {
    private val key = AlbumThumbnailKey(AlbumThumbnailSource("account-a", 7), "/thumbnail", 128, FileTime.fromMillis(10), 768)

    @Test
    fun onlyACompletedLocalPathFromTheRequestedFileMayBeShared() {
        val path = "/thumbnail"
        val pausedPartial = MediaFileState(id = 7, downloadPath = path, downloadedPrefixBytes = 32)
        assertNull(albumThumbnailSource(true, "account-a", 7, path, pausedPartial))

        val complete = pausedPartial.copy(localPath = path)
        assertEquals(AlbumThumbnailSource("account-a", 7), albumThumbnailSource(true, "account-a", 7, path, complete))
        assertNull(albumThumbnailSource(true, "account-a", 8, path, complete))
        assertNull(albumThumbnailSource(true, "account-a", 7, "/another", complete))
        assertNull(albumThumbnailSource(true, "", 7, path, complete))
        assertNull(albumThumbnailSource(false, "account-a", 7, path, complete))
    }

    @Test
    fun identicalRequestsShareOneDecodeEvenWhenTheFirstConsumerLeaves() = runTest {
        val flights = AlbumThumbnailDecodeFlights<AlbumThumbnailKey, String>(backgroundScope)
        val gate = CompletableDeferred<String>()
        var calls = 0
        val first = async { flights.await(key) { calls++; gate.await() } }
        val other = async { flights.await(key.copy()) { calls++; gate.await() } }
        runCurrent()
        assertEquals(1, calls)
        first.cancelAndJoin()
        gate.complete("current image")
        assertEquals("current image", other.await())
        assertEquals(1, calls)
    }

    @Test
    fun accountVersionAndDimensionUseSeparateFlights() = runTest {
        val flights = AlbumThumbnailDecodeFlights<AlbumThumbnailKey, Int>(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val keys = listOf(key, key.copy(source = key.source.copy(accountId = "account-b")),
            key.copy(modified = FileTime.fromMillis(11)), key.copy(dimension = 512))
        val readers = keys.mapIndexed { index, candidate ->
            async { flights.await(candidate) { calls++; gate.await(); index } }
        }
        runCurrent()
        assertEquals(4, calls)
        gate.complete(Unit)
        assertEquals(keys.indices.toList(), readers.map { it.await() })
    }
}
