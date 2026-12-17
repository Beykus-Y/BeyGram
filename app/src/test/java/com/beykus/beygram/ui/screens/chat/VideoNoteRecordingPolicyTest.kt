package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.media.VideoMessageSettings
import com.beykus.beygram.data.media.VideoNoteDestinationSnapshot
import com.beykus.beygram.data.media.VIDEO_NOTE_MAX_MS
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideoNoteRecordingPolicyTest {
    @Test
    fun gpuOptInUsesOneNormalLengthClipWithMuxTailHeadroom() {
        val duration = videoNoteRecordingDurationLimitMs(VideoMessageSettings(gpuVideoNotesEnabled = true))
        assertEquals(59_500L, duration)
        assertEquals(500L, VIDEO_NOTE_MAX_MS - duration)
    }

    @Test
    fun gpuExperimentCopyAdvertisesOneMinuteInAllTranslatedLocales() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val localizedLimit = mapOf(
            "ru" to "До одной минуты", "en" to "Up to one minute", "de" to "Bis zu einer Minute",
            "es" to "Hasta un minuto", "fr" to "Jusqu’à une minute",
        )
        for ((language, expected) in localizedLimit) {
            val configuration = Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            }
            val status = app.createConfigurationContext(configuration).getString(
                R.string.settings_experiments_gpu_video_notes_status,
            )
            assertTrue("$language: $status", status.contains(expected))
        }
        assertFalse(VideoMessageSettings().gpuVideoNotesEnabled)
    }

    @Test
    fun gpuProgressStartsAtActualFrameAndContinuesPastTheOldCap() {
        val origin = 9_000_000_000L
        assertEquals(0L, gpuVideoNoteElapsedMs(null, origin, 59_500L))
        assertEquals(0L, gpuVideoNoteElapsedMs(origin, origin - 1_000_000L, 59_500L))
        assertEquals(15_001L, gpuVideoNoteElapsedMs(origin, origin + 15_001_000_000L, 59_500L))
        assertEquals(59_499L, gpuVideoNoteElapsedMs(origin, origin + 59_499_000_000L, 59_500L))
        assertEquals(59_500L, gpuVideoNoteElapsedMs(origin, origin + 59_600_000_000L, 59_500L))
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
