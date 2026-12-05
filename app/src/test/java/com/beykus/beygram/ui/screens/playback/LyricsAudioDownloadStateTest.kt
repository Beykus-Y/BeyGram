package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.material3.Text
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.GrowingPlaybackSource
import com.beykus.beygram.playback.PlaybackItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class LyricsAudioDownloadStateTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun observesTransferStartingStoppingAndTrackChangesWithoutBufferingInput() {
        val first = ResolverTransfer()
        val second = ResolverTransfer()
        var item by mutableStateOf(playbackItem("acct-a", "tg|first", first.source()))

        compose.setContent {
            val downloading by rememberLyricsAudioDownloadState(item)
            Text(if (downloading) "Resolver downloading" else "No transfer")
        }
        compose.onNodeWithText("No transfer").assertIsDisplayed()

        first.downloading.set(true)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onNodeWithText("Resolver downloading").fetchSemanticsNodes().isNotEmpty()
        }
        first.downloading.set(false)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onNodeWithText("No transfer").fetchSemanticsNodes().isNotEmpty()
        }

        item = playbackItem("acct-b", "tg|second", second.source())
        compose.onNodeWithText("No transfer").assertIsDisplayed()
        second.downloading.set(true)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onNodeWithText("Resolver downloading").fetchSemanticsNodes().isNotEmpty()
        }
        second.downloading.set(false)
        second.complete.set(true)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onNodeWithText("No transfer").fetchSemanticsNodes().isNotEmpty()
        }

        item = playbackItem("acct-b", "local|ready", source = null)
        compose.onNodeWithText("No transfer").assertIsDisplayed()
    }

    private fun playbackItem(accountId: String, key: String, source: GrowingPlaybackSource?) = PlaybackItem(
        key = key,
        kind = MediaKind.Audio,
        path = "",
        title = "Synthetic track",
        durationSeconds = 30,
        accountId = accountId,
        fileId = key.hashCode(),
        growing = source,
    )

    private class ResolverTransfer {
        val downloading = AtomicBoolean(false)
        val complete = AtomicBoolean(false)

        fun source() = GrowingPlaybackSource(
            totalSize = 1_000L,
            readablePrefix = { 0L },
            isComplete = { complete.get() },
            completedPath = { null },
            isDownloading = { downloading.get() },
            onNeedMore = {},
        )
    }
}
