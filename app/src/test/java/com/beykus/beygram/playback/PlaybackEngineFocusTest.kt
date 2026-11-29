package com.beykus.beygram.playback

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Looper
import java.time.Duration
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.media.bgmix.BgMixPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.Job
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAudioTrack

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class)
class PlaybackEngineFocusTest {
    private val engine = PlaybackEngine

    @Before
    fun resetFocusState() = resetSingletonFocus()

    @After
    fun tearDownFocusState() = resetSingletonFocus()

    /** Engine is a singleton: every test starts from the same focus and speech state, in any order. */
    private fun resetSingletonFocus() {
        engine.stopAll()
        (field("focusSuspendTimeout").get(engine) as Job?)?.cancel()
        field("focusSuspendTimeout").set(engine, null)
        field("focusSuspended").setBoolean(engine, false)
        field("focusGranted").setBoolean(engine, false)
        field("focusGain").setInt(engine, 0)
        field("musicWantsFocus").setBoolean(engine, false)
        field("resumeMusicOnFocus").setBoolean(engine, false)
        field("resumeSpeechOnFocus").set(engine, null)
        field("speechAction").set(engine, null)
        field("systemFocusGain").setFloat(engine, 1f)
        field("actionFocus").set(engine, null)
        field("coexistenceContext").set(engine, null)
        (field("recordingOwners").get(engine) as MutableMap<*, *>).clear()
    }

    @Test
    fun invalidVoiceSpeedDoesNotChangeSpeech() {
        engine.setVoiceSpeed(1f)
        engine.setVoiceSpeed(7.3f)
        assertEquals(1f, engine.speechState.value.speed, 0f)
    }

    @Test
    fun manualSpeechPlayAfterFocusLossPlaysOrWaitsForFocus() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        field("coexistenceContext").set(engine, context)
        val voice = PlaybackItem("voice-focus", MediaKind.Voice, "", "", 30)
        engine.play(context, voice)
        engine.toggleSpeech(voice.key)
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(field("focusSuspended").getBoolean(engine))

        engine.toggleSpeech(voice.key)
        assertFalse(field("focusSuspended").getBoolean(engine))
        val speech = engine.speechState.value
        assertTrue(speech.intentPlaying || speech.waitingForFocus)
    }

    @Test
    fun suspendIsReleasedWhenGainNeverArrives() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        field("coexistenceContext").set(engine, context)
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(field("focusSuspended").getBoolean(engine))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(field("focusSuspended").getBoolean(engine))
    }

    @Test
    fun pausedVoiceReleasesPlayerAfterIdleAndReopensAtSamePosition() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val looper = shadowOf(Looper.getMainLooper())
        val voice = PlaybackItem("voice-idle", MediaKind.Voice, "", "", 30)
        engine.play(context, voice)
        engine.seekSpeech(voice.key, 5_000L)
        engine.toggleSpeech(voice.key)
        val speech = field("speech").get(engine) as SpeechPlayback
        val playerField = speech.javaClass.getDeclaredField("player").apply { isAccessible = true }
        val position = engine.speechState.value.positionMs

        looper.idleFor(Duration.ofSeconds(61))
        assertEquals(null, playerField.get(speech))
        assertEquals(voice.key, engine.speechState.value.item?.key)
        assertEquals(position, engine.speechState.value.positionMs)

        engine.toggleSpeech(voice.key)
        assertTrue(playerField.get(speech) != null)
        assertEquals(position, engine.speechState.value.positionMs)
        engine.stopAll()
    }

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
        engine.updateRecording(context, owner, record)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.durationHint)

        field("speechAction").set(engine, null)
        engine.updateRecording(context, owner, null)
        looper.idleFor(Duration.ofSeconds(1))
        assertEquals(0, field("focusGain").getInt(engine))
        assertEquals(1f, field("coexistenceGain").getFloat(engine), 0.001f)
    }

    @Test
    fun replacingAndClosingSpeechPreservesMusicFocusUntilExplicitPause() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        engine.setActiveAccount("first")
        AudioCoexistenceSettings.update(context) {
            it.copy(
                policies = mapOf(
                    CoexistenceAction.PlayVoice to
                        CoexistencePolicy(MusicInterference.Duck, external = ExternalAudioInterference.Duck)
                )
            )
        }
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val first = PlaybackItem("voice-1", MediaKind.Voice, "", "", 30, accountId = "first")
        val second = first.copy(key = "voice-2")
        try {
            engine.play(context, first)
            assertEquals(first.key, engine.speechState.value.item?.key)
            val request = engine.javaClass.getDeclaredMethod("requestPrimaryFocus").apply { isAccessible = true }
            assertEquals(true, request.invoke(engine))
            val musicFocus = audio.lastAudioFocusRequest.audioFocusRequest

            engine.play(context, second)
            engine.stopSpeech(first.key)
            assertEquals(second.key, engine.speechState.value.item?.key)
            engine.stopSpeech(second.key)
            assertEquals(null, engine.speechState.value.item)
            assertEquals(musicFocus, field("actionFocus").get(engine))

            engine.play(context, first)
            engine.pause()
            assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.durationHint)
            engine.setActiveAccount("second")
            assertEquals(null, engine.speechState.value.item)
            assertEquals(0, field("focusGain").getInt(engine))
        } finally {
            engine.stopAll()
        }
    }

    @Test
    fun endingSpeechPolicyRestoresBothExoCrossfadeEnvelopes() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val looper = shadowOf(Looper.getMainLooper())
        val outgoing = ExoPlayer.Builder(context).build()
        val incoming = ExoPlayer.Builder(context).build()
        val setEnvelope = engine.javaClass.getDeclaredMethod(
            "setMusicEnvelope", ExoPlayer::class.java, Float::class.javaPrimitiveType
        ).apply { isAccessible = true }
        val owner = Any()
        try {
            setEnvelope.invoke(engine, outgoing, 0.75f)
            setEnvelope.invoke(engine, incoming, 0.25f)
            field("speechAction").set(engine, CoexistenceAction.PlayVoice)
            engine.updateRecording(context, owner, null)
            looper.idleFor(Duration.ofSeconds(1))
            assertEquals(0.15f, outgoing.volume, 0.001f)
            assertEquals(0.05f, incoming.volume, 0.001f)

            field("speechAction").set(engine, null)
            engine.updateRecording(context, owner, null)
            looper.idleFor(Duration.ofSeconds(1))
            assertEquals(0.75f, outgoing.volume, 0.001f)
            assertEquals(0.25f, incoming.volume, 0.001f)
        } finally {
            engine.stopAll()
            (field("musicEnvelopes").get(engine) as MutableMap<*, *>).clear()
            outgoing.release()
            incoming.release()
        }
    }

    @Test
    fun noisyRoutePausesBgMixAndInvalidatesItsFocusCallback() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        field("coexistenceContext").set(engine, context)
        val driver = BgMixQueueDriver(context.cacheDir)
        // Use the BG Mix transport path without opening a native audio device.
        driver.javaClass.getDeclaredField("player").apply { isAccessible = true }
            .set(driver, BgMixPlayer(context.cacheDir))
        field("bgMix").set(engine, driver)
        @Suppress("UNCHECKED_CAST")
        val music = field("_state").get(engine) as MutableStateFlow<PlaybackState>
        music.value = PlaybackState(PlaybackItem("track", MediaKind.Audio, "", "Track", 30), intentPlaying = true)
        try {
            val request = engine.javaClass.getDeclaredMethod("requestPrimaryFocus").apply { isAccessible = true }
            assertEquals(true, request.invoke(engine))
            val focus = audio.lastAudioFocusRequest
            focus.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(field("resumeMusicOnFocus").getBoolean(engine))

            val receiver = field("bgNoisyReceiver").get(engine) as BroadcastReceiver
            receiver.onReceive(context, Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            assertEquals(focus.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
            focus.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(field("resumeMusicOnFocus").getBoolean(engine))
            assertFalse(music.value.intentPlaying)
        } finally {
            engine.stopAll()
        }
    }

    @Test
    @Config(shadows = [VolumeAudioTrackShadow::class])
    fun endingSpeechPolicyRestoresExoAndBgMixDuringHandover() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val looper = shadowOf(Looper.getMainLooper())
        val exo = ExoPlayer.Builder(context).build()
        val bgPlayer = BgMixPlayer(context.cacheDir)
        val driver = BgMixQueueDriver(context.cacheDir)
        val output = AudioTrack.Builder()
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setBufferSizeInBytes(4096)
            .build()
        val volume = Shadow.extract<VolumeAudioTrackShadow>(output)
        val trackField = bgPlayer.javaClass.getDeclaredField("track").apply { isAccessible = true }
        bgPlayer.javaClass.getDeclaredField("running").apply { isAccessible = true }.setBoolean(bgPlayer, true)
        driver.javaClass.getDeclaredField("player").apply { isAccessible = true }.set(driver, bgPlayer)
        trackField.set(bgPlayer, output)
        field("bgMix").set(engine, driver)
        field("bgEnvelope").setFloat(engine, 0.4f)
        field("bgMixHandoverFading").setBoolean(engine, true)
        engine.javaClass.getDeclaredMethod("setMusicEnvelope", ExoPlayer::class.java, Float::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(engine, exo, 0.6f)
        val owner = Any()
        try {
            field("speechAction").set(engine, CoexistenceAction.PlayVoice)
            engine.updateRecording(context, owner, null)
            looper.idleFor(Duration.ofSeconds(1))
            assertEquals(0.12f, exo.volume, 0.001f)
            assertEquals(0.08f, volume.applied, 0.001f)

            field("speechAction").set(engine, null)
            engine.updateRecording(context, owner, null)
            looper.idleFor(Duration.ofSeconds(1))
            assertEquals(0.6f, exo.volume, 0.001f)
            assertEquals(0.4f, volume.applied, 0.001f)
            assertTrue(field("bgMixHandoverFading").getBoolean(engine))
        } finally {
            trackField.set(bgPlayer, null)
            output.release()
            field("bgMixHandoverFading").setBoolean(engine, false)
            engine.stopAll()
            (field("musicEnvelopes").get(engine) as MutableMap<*, *>).clear()
            exo.release()
        }
    }

    @Implements(AudioTrack::class)
    class VolumeAudioTrackShadow : ShadowAudioTrack() {
        var applied = 1f
            private set

        @Implementation
        protected fun setVolume(volume: Float): Int {
            applied = volume
            return AudioTrack.SUCCESS
        }
    }

    private fun change(value: Int) {
        engine.javaClass.getDeclaredMethod("onAudioFocusChanged", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(engine, value)
    }

    private fun field(name: String) = engine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}
