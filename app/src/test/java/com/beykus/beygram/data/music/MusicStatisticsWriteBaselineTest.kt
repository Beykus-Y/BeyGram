package com.beykus.beygram.data.music

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * #1471 B9 baseline for the current full-save design. Count completed repository saves and logical JSON
 * bytes of the clean target files. MusicLibraryFileStore writes these bytes to a temporary file with one
 * explicit FileDescriptor.sync() before replacement; this test does not trace kernel I/O or time a device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MusicStatisticsWriteBaselineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun compareStatsWriteFootprintAndCheckEditWaitsForDurablePlay() = runTest {
        val measurements = listOf(40, 4_000).map { trackCount ->
            val directory = tempFolder.newFolder("fixture-$trackCount")
            val fileStore = MusicLibraryFileStore(directory)
            val accountId = "synthetic-active"
            val otherId = "synthetic-other"
            val playlists = (1..trackCount).chunked(400).mapIndexed { index, items ->
                MusicPlaylist(
                    id = "mix-$index",
                    title = "Synthetic mix $index",
                    tracks = items.map { id ->
                        testTrack(id.toLong(), account = accountId, itemId = "entry-$id", addedAt = 1L)
                    },
                    createdAt = 1L,
                    updatedAt = 1L
                )
            }
            val seed = MusicLibrary.empty(accountId, 1L).let { it.copy(playlists = it.playlists + playlists) }
            val otherSeed = MusicLibrary.empty(otherId, 1L)
            fileStore.save(seed)
            fileStore.save(otherSeed)
            val otherBefore = fileStore.fileFor(otherId).readBytes()

            val writes = CountingDiskPersistence(fileStore)
            val repo = repositoryFor(writes, FakeClock())
            repo.setActiveAccount(accountId)
            val track = playlists.first().tracks.first().toTrackRef()
            assertEquals(trackCount, repo.library.value.playlists.sumOf { it.tracks.size })

            val play = async { repo.recordPlay(track, playedAt = 10L).doneValue() }
            val renameStarted = CompletableDeferred<Unit>()
            val rename = try {
                writes.firstSaveEntered.await()
                val pendingEdit = async {
                    renameStarted.complete(Unit)
                    repo.renamePlaylist(playlists.first().id, "Renamed after play").doneValue()
                }
                runCurrent()
                assertTrue(renameStarted.isCompleted)
                assertFalse(pendingEdit.isCompleted)
                assertTrue(writes.receipts.isEmpty())
                assertEquals(seed, repo.library.value)
                assertEquals(seed, (fileStore.load(accountId) as MusicLibraryLoad.Loaded).library)
                pendingEdit
            } finally {
                writes.releaseFirstSave.complete(Unit)
            }
            play.await()
            rename.await()
            assertEquals(2, writes.receipts.size)
            assertEquals(1, writes.receipts[0].library.stats.getValue(track.trackKey).playCount)
            assertEquals(playlists.first().title, writes.receipts[0].library.playlist(playlists.first().id)?.title)
            assertEquals("Renamed after play", writes.receipts[1].library.playlist(playlists.first().id)?.title)

            repo.recordTempo(track, 123.0).doneValue()
            assertEquals("changed tempo must commit before it returns", 3, writes.receipts.size)
            val changedTempoReceipt = writes.receipts.last()
            assertEquals(123.0, changedTempoReceipt.library.stats.getValue(track.trackKey).bpm ?: Double.NaN, 0.0)

            repo.recordTempo(track, 123.0).doneValue()
            assertEquals("same tempo must add no save", 3, writes.receipts.size)
            assertSame(changedTempoReceipt, writes.receipts.last())
            assertEquals(123.0, repo.library.value.stats.getValue(track.trackKey).bpm ?: Double.NaN, 0.0)
            for (receipt in writes.receipts) {
                val snapshot = receipt.library
                assertEquals(accountId, snapshot.accountId)
                assertEquals(trackCount, snapshot.playlists.sumOf { it.tracks.size })
                assertEquals(
                    MusicLibraryJson.encode(snapshot).toByteArray(Charsets.UTF_8).size.toLong(),
                    receipt.jsonBytes
                )
            }
            val reloaded = repositoryFor(MusicLibraryFileStore(directory), FakeClock())
            reloaded.setActiveAccount(accountId)
            assertEquals(repo.library.value, reloaded.library.value)
            val persisted = reloaded.library.value.stats.getValue(track.trackKey)
            assertEquals(1, persisted.playCount)
            assertEquals(123.0, persisted.bpm ?: Double.NaN, 0.0)
            assertArrayEquals(otherBefore, fileStore.fileFor(otherId).readBytes())
            assertTrue(directory.list().orEmpty().none { it.endsWith(".tmp") || it.endsWith(".bak") })

            val playBytes = writes.receipts[0].jsonBytes
            val tempoBytes = writes.receipts[2].jsonBytes
            println("B9 tracks=$trackCount play_json_bytes=$playBytes changed_tempo_json_bytes=$tempoBytes " +
                "stats_saves=2 unchanged_tempo_saves=0 queued_edit_saves=1")
            playBytes to tempoBytes
        }
        // The size scaling is the baseline evidence, not a latency or throughput threshold.
        assertTrue(measurements[1].first > measurements[0].first)
        assertTrue(measurements[1].second > measurements[0].second)
    }

    private data class Receipt(val library: MusicLibrary, val jsonBytes: Long)

    private class CountingDiskPersistence(private val store: MusicLibraryFileStore) : MusicLibraryPersistence by store {
        val firstSaveEntered = CompletableDeferred<Unit>()
        val releaseFirstSave = CompletableDeferred<Unit>()
        val receipts = mutableListOf<Receipt>()

        override suspend fun save(library: MusicLibrary) {
            if (firstSaveEntered.complete(Unit)) releaseFirstSave.await()
            store.save(library)
            receipts += Receipt(library, store.fileFor(library.accountId).length())
        }
    }
}
