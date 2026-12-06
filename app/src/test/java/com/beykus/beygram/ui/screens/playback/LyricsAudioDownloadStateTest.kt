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
        val hasCompletedAudio = hasCompletedLocalLyricsAudio(item, identity)
        assertFalse(hasCompletedAudio)
        assertEquals(
            LyricsAnalysisBlockReason.LocalAudioUnavailable,
            lyricsAudioUsePolicy(identity, hasLocalAudio = hasCompletedAudio).analysisBlock,
        )

        val completeItem = item.copy(growing = null)
        val completeIdentity = TrackIdentity.fromPlaybackItem(completeItem, protectedChat = false)
        assertTrue(hasCompletedLocalLyricsAudio(completeItem, completeIdentity))
        assertEquals(null, lyricsAudioUsePolicy(completeIdentity, hasLocalAudio = true).analysisBlock)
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
            completedPath = { null },
            isDownloading = { downloading.get() },
            onNeedMore = {},
        )
    }
}
