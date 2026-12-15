package com.beykus.beygram.playback

import android.app.Application
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.domain.model.MediaKind
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Real local renderer and idle scheduler; the Media3 route-change reason is injected, not a physical headset. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class)
class SpeechIdleReleaseTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun noisyVoicePauseReleasesRendererAndTickerAtTheDeadlineAndResumesAtSavedPosition() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val (item, media) = localVoice()
        var noisyCallbacks = 0
        val playback = SpeechPlayback(this, canPlay = { true }, onActivityChanged = {}, onAudioBecomingNoisy = { noisyCallbacks++ })
        try {
            playback.start(context, item, media, positionMs = PositionMs, speed = 1.5f, onStarted = null, preview = false) {}
            val target = checkNotNull(playback.renderer())
            val ticker = checkNotNull(playback.ticker())
            assertTrue(target.playWhenReady)

            // Media3 paused first, then reports its route-change reason. Calling SpeechPlayback.pause()
            // here would hide the bug: that app-owned path already schedules release.
            target.pause()
            playback.listenerFor(target).onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            assertEquals(1, noisyCallbacks)
            runCurrent()
            advanceTimeBy(59_999)
            runCurrent()
            assertSame(target, playback.renderer())
            assertTrue(ticker.isActive)

            advanceTimeBy(1)
            runCurrent()
            assertNull(playback.renderer())
            assertNull(playback.ticker())
            assertTrue(ticker.isCancelled)
            assertEquals(item.key, playback.state.value.item?.key)
            assertEquals(PositionMs, playback.state.value.positionMs)

            assertTrue(playback.toggle(item.key))
            val resumed = checkNotNull(playback.renderer())
            assertNotSame(target, resumed)
            assertTrue(resumed.playWhenReady)
            assertEquals(PositionMs, playback.state.value.positionMs)
            assertEquals(1.5f, resumed.playbackParameters.speed, 0f)
        } finally {
            playback.stop()
        }
    }

    @Test
    fun staleNoisyCallbackAndResumeBeforeDeadlineDoNotReleaseTheActiveRenderer() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val (item, media) = localVoice()
        var noisyCallbacks = 0
        val playback = SpeechPlayback(this, canPlay = { true }, onActivityChanged = {}, onAudioBecomingNoisy = { noisyCallbacks++ })
        try {
            playback.start(context, item, media, 0L, 1f, null, preview = false) {}
            val old = checkNotNull(playback.renderer())
            val staleListener = playback.listenerFor(old)
            playback.start(context, item.copy(key = "replacement"), media, 0L, 1f, null, preview = false) {}
            val current = checkNotNull(playback.renderer())
            staleListener.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            assertEquals(0, noisyCallbacks)
            assertNotSame(old, current)

            current.pause()
            playback.listenerFor(current).onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            assertEquals(1, noisyCallbacks)
            runCurrent()
            advanceTimeBy(30_000)
            assertTrue(playback.toggle("replacement"))
            advanceTimeBy(30_000)
            runCurrent()
            assertSame(current, playback.renderer())
            assertTrue(current.playWhenReady)
            assertTrue(checkNotNull(playback.ticker()).isActive)
        } finally {
            playback.stop()
        }
    }

    // Test only, on a fresh instance rather than writing global PlaybackEngine state.
    private fun SpeechPlayback.renderer(): ExoPlayer? = field("player") as? ExoPlayer
    private fun SpeechPlayback.ticker(): Job? = field("ticker") as? Job
    private fun SpeechPlayback.field(name: String): Any? =
        SpeechPlayback::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)

    private fun localVoice(): Pair<PlaybackItem, MediaItem> {
        val file = folder.newFile("synthetic-voice.wav")
        val pcmBytes = 16_000 * 8
        val wav = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + pcmBytes).put("WAVE".toByteArray())
        wav.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        wav.putInt(8_000).putInt(16_000).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(pcmBytes)
        file.writeBytes(wav.array())
        val item = PlaybackItem("idle-fixture", MediaKind.Voice, file.absolutePath, "", 8, mimeType = "audio/wav")
        return item to MediaItem.fromUri(Uri.fromFile(File(item.path)))
    }

    private companion object {
        const val PositionMs = 1_500L
    }
}
