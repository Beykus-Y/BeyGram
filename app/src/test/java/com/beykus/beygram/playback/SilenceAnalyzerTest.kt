package com.beykus.beygram.playback

import com.beykus.beygram.domain.model.MediaKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceAnalyzerTest {
    private fun song(
        key: String = "1:2",
        kind: MediaKind = MediaKind.Audio,
        path: String = "/music/song.mp3",
        fileId: Int? = 7,
        secret: Boolean = false,
        isSecretChat: Boolean = false,
        viewOnce: Boolean = false,
        growing: GrowingPlaybackSource? = null
    ) = PlaybackItem(
        key = key,
        kind = kind,
        path = path,
        title = "Song",
        durationSeconds = 200,
        fileId = fileId,
        secret = secret,
        isSecretChat = isSecretChat,
        viewOnce = viewOnce,
        growing = growing
    )

    private val growing = GrowingPlaybackSource(
        totalSize = 1_000L,
        readablePrefix = { 500L },
        isComplete = { false },
        completedPath = { null },
        isDownloading = { true },
        onNeedMore = {}
    )

    @Test fun onlyCompletePublicMusicWithAStableIdentityIsMeasured() {
        assertTrue(SilenceAnalyzer.isMeasurable(song()))
        assertTrue(SilenceAnalyzer.isMeasurable(song(key = "ym:123:9", fileId = null)))
    }

    @Test fun privateStreamedAndUnidentifiedItemsKeepTheirExistingExceptions() {
        assertFalse(SilenceAnalyzer.isMeasurable(song(secret = true)))
        assertFalse(SilenceAnalyzer.isMeasurable(song(isSecretChat = true)))
        assertFalse(SilenceAnalyzer.isMeasurable(song(viewOnce = true)))
        assertFalse(SilenceAnalyzer.isMeasurable(song(growing = growing)))
        assertFalse(SilenceAnalyzer.isMeasurable(song(kind = MediaKind.Voice)))
        assertFalse(SilenceAnalyzer.isMeasurable(song(path = "")))
        assertFalse(SilenceAnalyzer.isMeasurable(song(key = "chat:1:2", fileId = null)))
    }
}
