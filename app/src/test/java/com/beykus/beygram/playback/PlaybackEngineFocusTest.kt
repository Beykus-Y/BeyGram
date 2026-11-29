package com.beykus.beygram.playback

import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaybackEngineFocusTest {
    private val engine = PlaybackEngine

    @Test
    fun repeatedTransientLossKeepsResumeIntentUntilManualPause() {
        field("coexistenceContext").set(engine, ApplicationProvider.getApplicationContext<Application>())
        field("musicWantsFocus").setBoolean(engine, true)
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(field("resumeMusicOnFocus").getBoolean(engine))
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(field("resumeMusicOnFocus").getBoolean(engine))

        engine.pause()
        change(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(field("resumeMusicOnFocus").getBoolean(engine))
        assertFalse(engine.state.value.intentPlaying)
    }

    @Test
    fun duckGainAndPermanentLossUpdateCoordinatorState() {
        field("coexistenceContext").set(engine, ApplicationProvider.getApplicationContext<Application>())
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertTrue(field("systemFocusGain").getFloat(engine) < 1f)
        change(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(1f, field("systemFocusGain").getFloat(engine), 0f)

        field("musicWantsFocus").setBoolean(engine, true)
        val generation = field("actionFocusGeneration").getLong(engine)
        change(AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(generation + 1, field("actionFocusGeneration").getLong(engine))
        assertFalse(field("resumeMusicOnFocus").getBoolean(engine))
        assertFalse(field("musicWantsFocus").getBoolean(engine))
    }

    @Test
    fun deniedFocusCanBeRetriedAndAbandonedCallbackIsIgnored() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        field("coexistenceContext").set(engine, context)
        val request = engine.javaClass.getDeclaredMethod("requestPrimaryFocus").apply { isAccessible = true }

        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        assertEquals(false, request.invoke(engine))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertEquals(true, request.invoke(engine))
        val granted = audio.lastAudioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, granted.durationHint)

        engine.pause()
        assertEquals(granted.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        granted.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(1f, field("systemFocusGain").getFloat(engine), 0f)
    }

    private fun change(value: Int) {
        engine.javaClass.getDeclaredMethod("onAudioFocusChanged", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(engine, value)
    }

    private fun field(name: String) = engine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}
