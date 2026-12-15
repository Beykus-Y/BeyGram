package com.beykus.beygram.playback

import android.app.Application
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaKind
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowToast

/**
 * Audio focus of voice messages and video notes. Speech asks for focus even when the other audio is set to Continue,
 * so a call or an alarm pauses it, and only a transient loss may be resumed by a later gain.
 * Focus-only tests may set speech state directly, as in [PlaybackEngineFocusTest]. Local WAV tests use ExoPlayer.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class)
class SpeechFocusTest {
    private val engine = PlaybackEngine
    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val audio get() = shadowOf(context.getSystemService(AudioManager::class.java))
    private val voice = PlaybackItem("speech-focus-voice", MediaKind.Voice, "", "", 30)
    private val owner = Any()
    private var localFixture: File? = null

    @Before
    fun setUp() {
        resetSingletonFocus()
        AudioCoexistenceSettings.update(context) {
            it.copy(
                policies = mapOf(
                    CoexistenceAction.PlayVoice to
                        CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Continue)
                )
            )
        }
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    @After
    fun tearDown() {
        resetSingletonFocus()
        localFixture?.delete()
    }

    @Test
    fun speechWithContinuePolicyStillRequestsMayDuckFocus() {
        field("speechAction").set(engine, CoexistenceAction.PlayVoice)
        engine.updateRecording(context, owner, null)

        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.durationHint)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, field("focusGain").getInt(engine))
        assertTrue(field("focusGranted").getBoolean(engine))
    }

    @Test
    fun transientLossPausesSpeechAndGainResumesIt() {
        startSpeech()
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, field("focusGain").getInt(engine))

        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(field("focusSuspended").getBoolean(engine))
        // The speech is paused here; the resume intent is what GAIN acts on.
        assertEquals(voice.key, field("resumeSpeechOnFocus").get(engine))

        change(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(field("focusSuspended").getBoolean(engine))
        assertNull(field("resumeSpeechOnFocus").get(engine))
    }

    @Test
    fun manualPauseIsNotResumedByGain() {
        startSpeech()
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(voice.key, field("resumeSpeechOnFocus").get(engine))

        // A tap on the speech clears the resume intent before the gain arrives.
        engine.toggleSpeech(voice.key)
        assertNull(field("resumeSpeechOnFocus").get(engine))

        change(AudioManager.AUDIOFOCUS_GAIN)
        assertNull(field("resumeSpeechOnFocus").get(engine))
        assertFalse(field("focusSuspended").getBoolean(engine))
    }

    @Test
    fun stoppedSpeechIsNotResumedByGain() {
        startSpeech()
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        engine.stopSpeech(voice.key)
        assertNull(engine.speechState.value.item)

        change(AudioManager.AUDIOFOCUS_GAIN)
        assertNull(engine.speechState.value.item)
        assertNull(field("resumeSpeechOnFocus").get(engine))
    }

    @Test
    fun privateSpeechStoppedByBackgroundReleasesTransientFocusWithoutWaitingForGain() {
        val privateVoice = voice.copy(secret = true)
        startSpeech(privateVoice)
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(privateVoice.key, field("resumeSpeechOnFocus").get(engine))
        assertNotNull(field("actionFocus").get(engine))

        try {
            engine.setForeground(false)

            assertNull(engine.speechState.value.item)
            assertNull(field("resumeSpeechOnFocus").get(engine))
            assertNull(field("actionFocus").get(engine))
            assertEquals(0, field("focusGain").getInt(engine))
            assertFalse(field("focusSuspended").getBoolean(engine))
        } finally {
            engine.setForeground(true)
        }
    }

    /**
     * Play during a call: the focus is refused and queued, and the speech reports "no activity" right after it, as
     * [SpeechPlayback.toggle] does. The queued request must survive that, so the message resumes when the call ends.
     */
    @Test
    fun queuedFocusSurvivesWaitingSpeechAndResumesOnGain() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        setSpeech(PlaybackState(item = voice, intentPlaying = false, waitingForFocus = true))
        field("speechAction").set(engine, CoexistenceAction.PlayVoice)
        engine.updateRecording(context, owner, null)
        assertTrue(field("focusQueued").getBoolean(engine))
        assertFalse(field("focusGranted").getBoolean(engine))

        field("speechAction").set(engine, null)
        engine.updateRecording(context, owner, null)
        assertNotNull(field("actionFocus").get(engine))
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, field("focusGain").getInt(engine))

        resolveWait()
        assertTrue(engine.speechState.value.waitingForFocus)
        assertEquals(voice.key, field("resumeSpeechOnFocus").get(engine))

        change(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(field("focusGranted").getBoolean(engine))
        assertFalse(field("focusQueued").getBoolean(engine))
    }


    @Test
    fun freshManualVoiceTapWithDelayedFocusReportsWaitingOnceAndStillPlaysOnGain() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val item = localSpeechFixture(voice)
        val toastCount = ShadowToast.shownToastCount()
        engine.toggle(context, item)

        assertEquals("fresh toggle must enter the real speech session", item.key, engine.speechState.value.item?.key)
        assertTrue(engine.speechState.value.waitingForFocus)
        assertEquals(item.key, field("resumeSpeechOnFocus").get(engine))
        assertEquals(context.getString(R.string.speech_waiting_for_focus), ShadowToast.getTextOfLatestToast())
        assertEquals(toastCount + 1, ShadowToast.shownToastCount())

        change(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)
        assertEquals(toastCount + 1, ShadowToast.shownToastCount())
    }

    @Test
    fun delayedSpeechKeepsItsExternalPauseRequestAndResumesFromThatCallback() {
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = it.policies + (
                CoexistenceAction.PlayVoice to
                    CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Pause)
                ))
        }
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val item = localSpeechFixture(voice)
        engine.toggle(context, item)

        assertTrue(engine.speechState.value.waitingForFocus)
        val request = checkNotNull(audio.lastAudioFocusRequest)
        // The rejected first attempt used to be replaced with MAY_DUCK when the renderer went idle.
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, request.durationHint)
        assertNull(audio.lastAbandonedAudioFocusRequest)
        assertEquals(context.getString(R.string.speech_waiting_for_focus), ShadowToast.getTextOfLatestToast())

        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(request.audioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)
        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)
    }

    @Test
    fun preferenceChangeWhileQueuedKeepsTheCallbackAndAppliesOnTheNextPlay() {
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = it.policies + (
                CoexistenceAction.PlayVoice to
                    CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Pause)
                ))
        }
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val item = localSpeechFixture(voice)
        engine.toggle(context, item)
        assertTrue(engine.speechState.value.waitingForFocus)
        val queued = checkNotNull(audio.lastAudioFocusRequest)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, queued.durationHint)

        // If preferences replaced the queued request now, the OS would refuse the new one and
        // never notify it of GAIN. The already accepted transient request remains authoritative.
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = it.policies + (
                CoexistenceAction.PlayVoice to
                    CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Continue)
                ))
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(engine.speechState.value.waitingForFocus)
        assertEquals(queued.audioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)
        assertNull(audio.lastAbandonedAudioFocusRequest)

        queued.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)
        assertEquals(queued.audioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)

        engine.stopSpeech(item.key)
        assertEquals(queued.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.toggle(context, item)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.durationHint)
        assertTrue(engine.speechState.value.intentPlaying)
    }

    @Test
    fun newPreferenceChangeAfterTheDelayedGainRetunesPlayingSpeech() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val item = localSpeechFixture(voice)
        engine.toggle(context, item)
        assertTrue(engine.speechState.value.waitingForFocus)
        val queued = checkNotNull(audio.lastAudioFocusRequest)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, queued.durationHint)

        queued.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)

        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = it.policies + (
                CoexistenceAction.PlayVoice to
                    CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Pause)
                ))
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(queued.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, audio.lastAudioFocusRequest.durationHint)
        assertTrue(engine.speechState.value.intentPlaying)
    }

    @Test
    fun programmaticSpeechStartWithDelayedFocusWaitsWithoutTheManualToast() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val circle = localSpeechFixture(voice.copy(key = "speech-focus-circle", kind = MediaKind.VideoNote))
        val toastCount = ShadowToast.shownToastCount()
        engine.play(context, circle)

        assertEquals("programmatic play must enter the real speech session", circle.key, engine.speechState.value.item?.key)
        assertTrue(engine.speechState.value.waitingForFocus)
        assertEquals(circle.key, field("resumeSpeechOnFocus").get(engine))
        assertEquals(toastCount, ShadowToast.shownToastCount())

        change(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)
        assertEquals(toastCount, ShadowToast.shownToastCount())
    }

    @Test
    fun grantedFreshManualSpeechDoesNotDisplayAWaitToast() {
        val toastCount = ShadowToast.shownToastCount()
        val item = localSpeechFixture(voice)
        engine.toggle(context, item)

        assertEquals("fresh toggle must enter the real speech session", item.key, engine.speechState.value.item?.key)
        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)
        assertEquals(toastCount, ShadowToast.shownToastCount())
    }

    @Test
    fun recordingCancelsPendingSpeechFocusWithoutDiscardingTheMessage() {
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = it.policies + (
                CoexistenceAction.RecordVoice to
                    CoexistencePolicy(MusicInterference.Continue, external = ExternalAudioInterference.Continue)
                ))
        }
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val item = localSpeechFixture(voice)
        engine.toggle(context, item)
        assertTrue("fixture must hold a real delayed-focus speech request", engine.speechState.value.waitingForFocus)
        val delayed = audio.lastAudioFocusRequest
        // Cold start initially exposes optimistic play intent until the first player publication.
        // Another tap on this still-queued message publishes the real paused player synchronously.
        engine.toggle(context, item)
        assertTrue(engine.speechState.value.waitingForFocus)
        assertFalse(engine.speechState.value.intentPlaying)
        assertEquals(delayed.audioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)
        assertTrue(field("focusQueued").getBoolean(engine))
        assertEquals(item.key, field("resumeSpeechOnFocus").get(engine))

        try {
            engine.updateRecording(context, owner, CoexistenceAction.RecordVoice)
            assertFalse("a take must clear the old speech wait", engine.speechState.value.waitingForFocus)
            assertNull(field("resumeSpeechOnFocus").get(engine))
            assertEquals(delayed.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)

            delayed.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(engine.speechState.value.intentPlaying)
        } finally {
            engine.updateRecording(context, owner, null)
        }

        delayed.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(item.key, engine.speechState.value.item?.key)
        assertFalse(engine.speechState.value.waitingForFocus)
        assertFalse(engine.speechState.value.intentPlaying)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.toggle(context, item)
        assertTrue("explicit Play after recording must still work", engine.speechState.value.intentPlaying)
    }

    // Real local PCM keeps the media source valid; the test asserts focus and play intent, not rendered audio.
    private fun localSpeechFixture(item: PlaybackItem): PlaybackItem {
        engine.setActiveAccount(item.accountId)
        val file = File.createTempFile("speech-focus-fixture-", ".wav", context.cacheDir)
        localFixture = file
        val pcmBytes = 16_000
        val wav = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + pcmBytes).put("WAVE".toByteArray())
        wav.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        wav.putInt(8_000).putInt(16_000).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(pcmBytes)
        file.writeBytes(wav.array())
        return item.copy(path = file.absolutePath, mimeType = "audio/wav", secret = true)
    }

    /** A waiting message that is stopped releases its queued request, and the service is no longer wanted. */
    @Test
    fun stoppedWaitingSpeechReleasesQueuedFocus() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        setSpeech(PlaybackState(item = voice, intentPlaying = false, waitingForFocus = true))
        field("speechAction").set(engine, CoexistenceAction.PlayVoice)
        engine.updateRecording(context, owner, null)
        assertTrue(field("focusQueued").getBoolean(engine))

        setSpeech(PlaybackState())
        field("speechAction").set(engine, null)
        engine.updateRecording(context, owner, null)
        assertNull(field("actionFocus").get(engine))
        assertEquals(0, field("focusGain").getInt(engine))
        assertFalse(field("focusQueued").getBoolean(engine))
    }

    @Test
    fun hardDenialClearsTheWaitWithoutDiscardingThePausedSpeech() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        setSpeech(PlaybackState(item = voice, positionMs = 5_000, waitingForFocus = true))
        field("speechAction").set(engine, CoexistenceAction.PlayVoice)
        engine.updateRecording(context, owner, null)
        field("speechAction").set(engine, null)
        assertNull(field("actionFocus").get(engine))

        resolveWait()

        assertFalse(engine.speechState.value.waitingForFocus)
        assertFalse(engine.speechState.value.intentPlaying)
        assertEquals(5_000L, engine.speechState.value.positionMs)
        assertEquals(voice.key, engine.speechState.value.item?.key)
        assertNull(field("resumeSpeechOnFocus").get(engine))
        assertEquals(context.getString(R.string.player_failed), ShadowToast.getTextOfLatestToast())
        change(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(engine.speechState.value.intentPlaying)
    }

    private fun resolveWait() {
        engine.javaClass.getDeclaredMethod(
            "resolveSpeechFocusWait", String::class.java, Boolean::class.javaPrimitiveType
        ).apply { isAccessible = true }.invoke(engine, voice.key, true)
    }

    private fun setSpeech(value: PlaybackState) {
        val speech = field("speech").get(engine)
        @Suppress("UNCHECKED_CAST")
        val current = speech.javaClass.getDeclaredField("current").apply { isAccessible = true }
            .get(speech) as MutableStateFlow<PlaybackState>
        current.value = value
    }

    /** Puts the speech into the playing state and lets the engine request focus for it, as [SpeechPlayback] would. */
    private fun startSpeech(item: PlaybackItem = voice) {
        val speech = field("speech").get(engine)
        @Suppress("UNCHECKED_CAST")
        val current = speech.javaClass.getDeclaredField("current").apply { isAccessible = true }
            .get(speech) as MutableStateFlow<PlaybackState>
        current.value = PlaybackState(item = item, intentPlaying = true)
        field("speechAction").set(engine, CoexistenceAction.PlayVoice)
        engine.updateRecording(context, owner, null)
    }

    private fun change(value: Int) {
        engine.javaClass.getDeclaredMethod("onAudioFocusChanged", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(engine, value)
    }

    private fun resetSingletonFocus() {
        engine.stopAll()
        field("focusSuspended").setBoolean(engine, false)
        field("focusGranted").setBoolean(engine, false)
        field("focusQueued").setBoolean(engine, false)
        field("focusGain").setInt(engine, 0)
        field("musicWantsFocus").setBoolean(engine, false)
        field("resumeMusicOnFocus").setBoolean(engine, false)
        field("resumeSpeechOnFocus").set(engine, null)
        field("delayedSpeechPolicy").set(engine, null)
        field("speechAction").set(engine, null)
        field("systemFocusGain").setFloat(engine, 1f)
        field("actionFocus").set(engine, null)
        field("coexistenceContext").set(engine, null)
        field("activeAccountId").set(engine, null)
        (field("recordingOwners").get(engine) as MutableMap<*, *>).clear()
    }

    private fun field(name: String) = engine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}
