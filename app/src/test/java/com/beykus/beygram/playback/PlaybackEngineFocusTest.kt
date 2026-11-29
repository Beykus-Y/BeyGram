package com.beykus.beygram.playback

import android.app.Application
import android.media.AudioManager
import android.os.Looper
import java.time.Duration
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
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

    @Test
    fun recordingAndSpeechPolicyChangesReplaceFocusAndRestoreGain() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val looper = shadowOf(Looper.getMainLooper())
        val owner = Any()
        val record = CoexistenceAction.RecordVoice
        val voice = CoexistenceAction.PlayVoice
        AudioCoexistenceSettings.update(context) {
            it.copy(
                policies = mapOf(
                    record to CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Pause),
                    voice to CoexistencePolicy(MusicInterference.Duck, external = ExternalAudioInterference.Duck),
                )
            )
        }
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.updateRecording(context, owner, record)
        field("speechAction").set(engine, voice)
        engine.updateRecording(context, owner, record)
        looper.idleFor(Duration.ofSeconds(1))
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, audio.lastAudioFocusRequest.durationHint)
        assertEquals(0.2f, field("coexistenceGain").getFloat(engine), 0.001f)

        AudioCoexistenceSettings.update(context) {
            it.copy(policies = it.policies - record)
        }
        looper.idle()
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.durationHint)

        field("speechAction").set(engine, null)
        engine.updateRecording(context, owner, null)
        looper.idleFor(Duration.ofSeconds(1))
        assertEquals(0, field("focusGain").getInt(engine))
        assertEquals(1f, field("coexistenceGain").getFloat(engine), 0.001f)
    }

    private fun change(value: Int) {
        engine.javaClass.getDeclaredMethod("onAudioFocusChanged", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(engine, value)
    }

    private fun field(name: String) = engine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}
