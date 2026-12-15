package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.material3.Text
import kotlinx.coroutines.test.StandardTestDispatcher
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.GrowingPlaybackSource
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.domain.lyrics.LyricsAnalysisBlockReason
import com.beykus.beygram.domain.lyrics.lyricsAudioUsePolicy
import com.beykus.beygram.domain.music.TrackIdentity
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class LyricsAudioDownloadStateTest {
    private val effectDispatcher = StandardTestDispatcher()
    @get:Rule val compose = createComposeRule(effectContext = effectDispatcher)

    @Test
    fun observesTransferStartingStoppingAndTrackChangesWithoutBufferingInput() {
        val first = ResolverTransfer(totalSize = 1_000L)
        val second = ResolverTransfer()
        val firstPath = partialAudioFile()
        val secondPath = partialAudioFile()
        var item by mutableStateOf(
            playbackItem("acct-a", "tg|same", first.source(), firstPath.absolutePath, occurrenceId = "occurrence-1")
        )

        compose.setContent {
            val status by rememberLyricsAudioDownloadState(item)
            val progressFraction = status.progressFraction
            Text(when {
                !status.downloading -> "No transfer"
                progressFraction == null -> "Unknown progress"
                else -> "Download ${(progressFraction * 100).toInt()}%"
            })
        }
        assertTrue("a partial progressive file exists while its transfer is active", item.hasReadyLocalCopy)
        compose.onNodeWithText("No transfer").assertIsDisplayed()

        first.bytes.set(250L)
        first.downloading.set(true)
        advanceTransferPoll()
        compose.waitUntil(timeoutMillis = 5_000) {
            isDisplayed("Download 25%")
        }
        first.bytes.set(500L)
        advanceTransferPoll()
        compose.waitUntil(timeoutMillis = 5_000) {
            isDisplayed("Download 50%")
        }

        item = playbackItem("acct-a", "tg|same", second.source(), secondPath.absolutePath, occurrenceId = "occurrence-2")
        compose.onNodeWithText("No transfer").assertIsDisplayed()
        second.bytes.set(400L)
        second.downloading.set(true)
        advanceTransferPoll()
        compose.waitUntil(timeoutMillis = 5_000) {
            isDisplayed("Download 20%")
        }
        first.bytes.set(900L)
        advanceTransferPoll()
        compose.waitUntil(timeoutMillis = 2_000) {
            isDisplayed("Download 20%")
        }
        second.bytes.set(1_000L)
        second.complete.set(true)
        advanceTransferPoll()
        compose.waitUntil(timeoutMillis = 5_000) {
            isDisplayed("No transfer")
        }

        val unknown = ResolverTransfer(totalSize = -1L).also { it.downloading.set(true) }
        item = playbackItem("acct-c", "tg|unknown-size", unknown.source(), partialAudioFile().absolutePath)
        compose.onNodeWithText("Unknown progress").assertIsDisplayed()
        item = playbackItem("acct-b", "local|ready", source = null)
        compose.onNodeWithText("No transfer").assertIsDisplayed()
    }

    @Test
    fun incompleteGrowingPlaybackFileIsNotAvailableForLyricsAnalysis() {
        val partial = partialAudioFile()
        val growing = ResolverTransfer().source()
        val item = playbackItem("acct-a", "tg|growing", growing, partial.absolutePath)
        val identity = TrackIdentity.fromPlaybackItem(item, protectedChat = false)

        // Playback can read this prefix, but TrackIdentity intentionally exposes no complete local path.
        assertTrue(item.hasReadyLocalCopy)
        assertEquals(null, identity.localFilePath)
        val speechTrack = lyricsSpeechTrack(item, identity, LyricsAudioDownloadStatus())
        val hasCompletedAudio = speechTrack.localFilePath != null
        assertFalse(hasCompletedAudio)
        assertEquals(
            LyricsAnalysisBlockReason.LocalAudioUnavailable,
            lyricsAudioUsePolicy(identity, hasLocalAudio = hasCompletedAudio).analysisBlock,
        )

        val completeItem = item.copy(growing = null)
        val completeIdentity = TrackIdentity.fromPlaybackItem(completeItem, protectedChat = false)
        val completeTrack = lyricsSpeechTrack(completeItem, completeIdentity, LyricsAudioDownloadStatus())
        assertEquals(partial.absolutePath, completeTrack.localFilePath)
        assertEquals(null, lyricsAudioUsePolicy(completeTrack, hasLocalAudio = true).analysisBlock)
    }

    @Test
    fun sameGrowingItemUnlocksOnlyItsConfirmedFinalFileAndNeverLeaksItAcrossTracks() {
        val first = ResolverTransfer().also { it.downloading.set(true) }
        val second = ResolverTransfer()
        val prefix = partialAudioFile()
        val finalFile = java.io.File.createTempFile("lyrics-final", ".ogg").apply {
            writeBytes(ByteArray(16))
            deleteOnExit()
        }
        var item by mutableStateOf(
            playbackItem("acct-a", "tg|same", first.source(), prefix.absolutePath, occurrenceId = "occurrence-1")
        )
        var observedPath: String? = null
        compose.setContent {
            val download by rememberLyricsAudioDownloadState(item)
            val identity = TrackIdentity.fromPlaybackItem(item, protectedChat = false)
            val track = lyricsSpeechTrack(item, identity, download)
            androidx.compose.runtime.SideEffect { observedPath = track.localFilePath }
            val policy = lyricsAudioUsePolicy(track, hasLocalAudio = track.localFilePath != null)
            Text(when {
                policy.canAnalyzeLocally -> "Audio ready"
                download.downloading -> "Waiting for audio"
                else -> "Audio unavailable"
            })
        }
        compose.onNodeWithText("Waiting for audio").assertIsDisplayed()

        // Transfer completion and final path may arrive in separate updates.
        first.complete.set(true)
        advanceTransferPoll()
        compose.waitUntil(5_000) { isDisplayed("Audio unavailable") }
        first.finalPath.set(finalFile.absolutePath)
        advanceTransferPoll()
        compose.waitUntil(5_000) { isDisplayed("Audio ready") }
        compose.runOnIdle { assertEquals(finalFile.absolutePath, observedPath) }

        item = playbackItem("acct-b", "tg|same", second.source(), prefix.absolutePath, occurrenceId = "occurrence-2")
        compose.onNodeWithText("Audio unavailable").assertIsDisplayed()
        compose.runOnIdle { assertEquals(null, observedPath) }
    }

    private fun playbackItem(
        accountId: String,
        key: String,
        source: GrowingPlaybackSource?,
        path: String = "",
        occurrenceId: String = key,
    ) = PlaybackItem(
        key = key,
        kind = MediaKind.Audio,
        path = path,
        title = "Synthetic track",
        durationSeconds = 30,
        accountId = accountId,
        fileId = key.hashCode(),
        occurrenceId = occurrenceId,
        growing = source,
    )

    private fun isDisplayed(text: String): Boolean =
        runCatching { compose.onNodeWithText(text).assertIsDisplayed() }.isSuccess

    private fun advanceTransferPoll() {
        effectDispatcher.scheduler.advanceTimeBy(500L)
        effectDispatcher.scheduler.runCurrent()
    }

    private fun partialAudioFile(): java.io.File = java.io.File.createTempFile("lyrics-audio", ".part").apply {
        writeBytes(ByteArray(8))
        deleteOnExit()
    }

    private class ResolverTransfer(private val totalSize: Long = 2_000L) {
        val downloading = AtomicBoolean(false)
        val complete = AtomicBoolean(false)
        val bytes = AtomicLong(0L)
        val finalPath = AtomicReference<String?>(null)

        fun source() = GrowingPlaybackSource(
            totalSize = totalSize,
            readablePrefix = { bytes.get() },
            downloadProgress = {
                val total = totalSize
                val downloaded = bytes.get()
                if (total <= 0L || downloaded !in 0L..total) null
                else (downloaded.toDouble() / total.toDouble()).toFloat()
            },
            isComplete = { complete.get() },
            completedPath = finalPath::get,
            isDownloading = { downloading.get() },
            onNeedMore = {},
        )
    }
}
