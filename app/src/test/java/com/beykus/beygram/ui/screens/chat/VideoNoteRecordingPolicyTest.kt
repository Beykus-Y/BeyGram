package com.beykus.beygram.ui.screens.chat

import android.app.Application
import com.beykus.beygram.data.media.VideoMessageSettings
import com.beykus.beygram.data.media.VideoNoteDestinationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideoNoteRecordingPolicyTest {
    @Test
    fun gpuOptInKeepsTheRecordingLimitAtFifteenSeconds() {
        assertEquals(
            15_000L,
            videoNoteRecordingDurationLimitMs(VideoMessageSettings(gpuVideoNotesEnabled = true, longRecordingEnabled = true))
        )
    }

    @Test
    fun legacyDurationLimitsRemainUnchangedWhenGpuIsOff() {
        assertEquals(60_000L, videoNoteRecordingDurationLimitMs(VideoMessageSettings()))
        assertEquals(3_600_000L, videoNoteRecordingDurationLimitMs(VideoMessageSettings(longRecordingEnabled = true)))
    }

    @Test
    fun destinationIsCopiedIntoAnImmutableCaptureSnapshot() {
        val destination = VideoNoteDestination(chatId = -14L, topicId = 92L, accountId = "account-b", replyToMessageId = 318L)

        val snapshot = destination.captureSnapshot()

        assertEquals(VideoNoteDestinationSnapshot(-14L, 92L, "account-b", 318L), snapshot)
        assertNotSame(destination, snapshot)
    }
}
