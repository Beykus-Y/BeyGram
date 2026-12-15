package com.beykus.beygram.playback

import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class GrowingAudioPlaybackTest {
    @Test fun directAudioContainersAreProgressive() {
        listOf("audio/mpeg", "audio/ogg", "audio/opus", "audio/aac", "audio/flac", "audio/webm", "audio/3gpp")
            .forEach { mime -> assertTrue(mime, canPlayAudioProgressively(mime, path = null, availableBytes = 0)) }
    }

    @Test fun unknownContainersStayOnTheFullDownloadFallback() {
        assertFalse(canPlayAudioProgressively("audio/x-unknown", "/tmp/file", 100))
        assertFalse(canPlayAudioProgressively("application/octet-stream", null, 0))
    }

    @Test fun mp4AudioNeedsAFastStartIndexAndAudioCodec() {
        val file = tempMp4(mp4Audio(fastStart = true))
        assertTrue(canPlayAudioProgressively("audio/mp4", file.absolutePath, file.length()))
        assertFalse(canPlayAudioProgressively("audio/mp4", file.absolutePath, 8))
        val end = tempMp4(mp4Audio(fastStart = false))
        assertFalse(canPlayAudioProgressively("audio/m4a", end.absolutePath, end.length()))
    }

    @Test fun completedFileAlwaysUsesItsLocalPath() {
        val state = MediaFileState(1, size = 100, localPath = "/done", downloadPath = "/partial", downloadedPrefixBytes = 40)
        assertEquals("/done", partialAudioPlaybackPath(state, "application/octet-stream"))
    }

    @Test fun readablePartialVoicePathIsEligible() {
        val state = MediaFileState(2, size = 100, downloadPath = "/partial", downloadedPrefixBytes = 40, isDownloading = true)
        assertEquals("/partial", partialAudioPlaybackPath(state, "audio/ogg"))
        assertNull(partialAudioPlaybackPath(state.copy(downloadPath = null), "audio/ogg"))
        assertNull(partialAudioPlaybackPath(state.copy(downloadedPrefixBytes = 0), "audio/ogg"))
        assertNull(partialAudioPlaybackPath(state, "audio/x-unknown"))
    }

    @Test fun downloadProgressUsesConfirmedFileBytesAndRejectsUnknownRangeOffsets() {
        val file = MediaFileState(
            id = 30,
            size = 1_000L,
            downloadedBytes = 250L,
            isDownloading = true,
            downloadPath = "/partial",
            downloadedPrefixBytes = 20L,
        )
        val observed = MutableStateFlow(file)
        val source = requireNotNull(
            growingAudioSource(file, 30, "audio/ogg", { observed }, onNeedMore = {}, assumeSupported = true)
        )

        assertEquals(0.25f, requireNotNull(source.downloadProgress).invoke()!!, 0.001f)
        observed.value = file.copy(downloadedBytes = 500L)
        assertEquals(0.5f, source.downloadProgress!!.invoke()!!, 0.001f)

        observed.value = file.copy(downloadedBytes = 500L, downloadOffset = 64L)
        assertNull("a nonzero TDLib offset cannot establish whole-file progress", source.downloadProgress!!.invoke())
        observed.value = file.copy(size = 0L)
        assertNull("an unknown total stays indeterminate", source.downloadProgress!!.invoke())
    }

    @Test fun growingSourceReadsLivePrefixAndCompletion() {
        val state = MutableStateFlow(
            MediaFileState(3, size = 100, downloadPath = "/partial", downloadedPrefixBytes = 20, isDownloading = true)
        )
        var requested = 0
        val source = growingAudioSource(state.value, 3, "audio/ogg", { state }, onNeedMore = { requested++ })
        assertNotNull(source)
        source!!
        assertEquals(100L, source.totalSize)
        assertEquals(20L, source.readablePrefix())
        assertTrue(source.isDownloading())
        assertFalse(source.isComplete())
        assertFalse(source.advertiseLength)
        state.value = state.value.copy(downloadedPrefixBytes = 60)
        assertEquals(60L, source.readablePrefix())
        source.onNeedMore()
        assertEquals(1, requested)
        state.value = state.value.copy(localPath = "/done")
        assertTrue(source.isComplete())
    }

    @Test fun nonOggGrowthStillAdvertisesLengthForSeeking() {
        val state = MediaFileState(6, size = 100, downloadPath = "/partial", downloadedPrefixBytes = 20, isDownloading = true)
        val source = growingAudioSource(state, 6, "audio/mpeg", { MutableStateFlow(state) }, onNeedMore = {})
        assertNotNull(source)
        assertTrue(source!!.advertiseLength)
    }

    @Test fun growingSourceRejectsCompleteOrUnknownFiles() {
        val completed = MediaFileState(4, size = 100, localPath = "/done", downloadPath = "/done", downloadedPrefixBytes = 100)
        assertNull(growingAudioSource(completed, 4, "audio/ogg", { MutableStateFlow(completed) }, onNeedMore = {}))
        val unknown = MediaFileState(5, size = 100, downloadPath = "/partial", downloadedPrefixBytes = 20, isDownloading = true)
        assertNull(growingAudioSource(unknown, 5, "audio/x-unknown", { MutableStateFlow(unknown) }, onNeedMore = {}))
    }

    @Test fun oggSeekIsDeferredUntilCompletionButMp3IsNot() {
        val partial = MediaFileState(7, size = 100, downloadPath = "/partial", downloadedPrefixBytes = 20, isDownloading = true)
        val ogg = growingAudioSource(partial, 7, "audio/ogg", { MutableStateFlow(partial) }, onNeedMore = {})
        assertNotNull(ogg)
        assertTrue(shouldDeferGrowingSeek(ogg, 5_000L))
        assertFalse(shouldDeferGrowingSeek(ogg, 0L))
        val mp3 = growingAudioSource(partial, 7, "audio/mpeg", { MutableStateFlow(partial) }, onNeedMore = {})
        assertNotNull(mp3)
        assertFalse(shouldDeferGrowingSeek(mp3, 5_000L))
    }

    @Test fun queueRebuildAtNonZeroPositionKeepsGrowingOggDeferred() {
        val partial = MediaFileState(8, size = 100, downloadPath = "/partial", downloadedPrefixBytes = 20, isDownloading = true)
        val ogg = growingAudioSource(partial, 8, "audio/ogg", { MutableStateFlow(partial) }, onNeedMore = {})
        assertNotNull(ogg)
        // Play Next/reorder/remove rebuilds the timeline with positionMs; an unindexed Ogg must not pretend it seeked.
        assertTrue(shouldDeferGrowingSeek(ogg, 42_000L))
    }

    @Test fun finishedDownloadSettlesTheTrackToItsCompleteFile() {
        var complete = false
        val source = GrowingPlaybackSource(
            totalSize = 100L,
            readablePrefix = { if (complete) 100L else 40L },
            isComplete = { complete },
            completedPath = { if (complete) "/done.mp3" else null },
            isDownloading = { !complete },
            onNeedMore = {}
        )
        val playing = PlaybackItem("Audio:21", MediaKind.Audio, "/partial.mp3", "Track", 180, growing = source)
        assertNull(settledGrowingItem(playing))
        complete = true
        val settled = requireNotNull(settledGrowingItem(playing))
        assertEquals("/done.mp3", settled.path)
        assertNull(settled.growing)
        assertEquals(playing.key, settled.key)
    }

    @Test fun completeWithoutFinalPathStaysGrowingUntilTdlibNamesIt() {
        val source = GrowingPlaybackSource(
            totalSize = 100L,
            readablePrefix = { 100L },
            isComplete = { true },
            completedPath = { null },
            isDownloading = { false },
            onNeedMore = {}
        )
        assertNull(settledGrowingItem(PlaybackItem("Audio:22", MediaKind.Audio, "/partial.mp3", "Track", 180, growing = source)))
    }

    @Test fun unseekableOggKeepsItsFlagSoASeekStillRebuildsTheSource() {
        val source = GrowingPlaybackSource(
            totalSize = 100L,
            readablePrefix = { 100L },
            isComplete = { true },
            completedPath = { "/done.ogg" },
            isDownloading = { false },
            onNeedMore = {},
            advertiseLength = false
        )
        assertNull(settledGrowingItem(PlaybackItem("Audio:24", MediaKind.Audio, "/partial.ogg", "Track", 180, growing = source)))
    }

    @Test fun plainFileIsNeverSettled() {
        assertNull(settledGrowingItem(PlaybackItem("Audio:23", MediaKind.Audio, "/done.mp3", "Track", 180)))
    }

    @Test fun activeTransferWaitsLongerThanAnIdleOne() {
        assertNull(growingWaitFailure(transferActive = false, waitedMs = 9_999L))
        assertEquals(GrowingWaitFailure.NoTransfer, growingWaitFailure(transferActive = false, waitedMs = 10_000L))
        assertNull(growingWaitFailure(transferActive = true, waitedMs = 45_000L))
        assertNull(growingWaitFailure(transferActive = true, waitedMs = 89_999L))
        assertEquals(GrowingWaitFailure.Stalled, growingWaitFailure(transferActive = true, waitedMs = 90_000L))
    }

    private fun tempMp4(bytes: ByteArray): File = File.createTempFile("audio-probe", ".m4a").apply {
        writeBytes(bytes)
        deleteOnExit()
    }

    private fun mp4Audio(fastStart: Boolean): ByteArray {
        val ftyp = box("ftyp", "M4A ".toByteArray(Charsets.US_ASCII) + ByteArray(4))
        val moov = box("moov", box("trak", box("mdia", box("minf", box("stbl", stsd("mp4a"))))))
        val mdat = box("mdat", ByteArray(16))
        return if (fastStart) concat(ftyp, moov, mdat) else concat(ftyp, mdat, moov)
    }

    private fun stsd(vararg codecs: String): ByteArray {
        val entries = ByteArrayOutputStream()
        codecs.forEach { codec -> entries.write(box(codec, ByteArray(78))) }
        val payload = ByteArrayOutputStream()
        payload.write(ByteArray(4))
        payload.write(uint32(codecs.size.toLong()))
        payload.write(entries.toByteArray())
        return box("stsd", payload.toByteArray())
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(uint32((8 + payload.size).toLong()))
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        return out.toByteArray()
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun uint32(value: Long): ByteArray = byteArrayOf(
        ((value shr 24) and 0xFFL).toByte(),
        ((value shr 16) and 0xFFL).toByte(),
        ((value shr 8) and 0xFFL).toByte(),
        (value and 0xFFL).toByte()
    )
}
