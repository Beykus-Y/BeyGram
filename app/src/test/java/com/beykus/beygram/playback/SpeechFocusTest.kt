package com.beykus.beygram.playback

import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaKind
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
 * No ExoPlayer is created here: the speech state is set directly, as in [PlaybackEngineFocusTest].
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
    fun tearDown() = resetSingletonFocus()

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
    fun programmaticSpeechStartWithDelayedFocusWaitsWithoutTheManualToast() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val circle = localSpeechFixture(voice.copy(key = "speech-focus-circle", kind = MediaKind.VideoNote))
        val toastCount = ShadowToast.shownToastCount()
        engine.play(context, circle)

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
        engine.toggle(context, localSpeechFixture(voice))

        assertTrue(engine.speechState.value.intentPlaying)
        assertFalse(engine.speechState.value.waitingForFocus)
        assertEquals(toastCount, ShadowToast.shownToastCount())
    }

    // The test asserts focus and play intent synchronously, not decoder/rendering for this synthetic file.
    private fun localSpeechFixture(item: PlaybackItem): PlaybackItem =
        item.copy(path = context.cacheDir.resolve("speech-focus-fixture.ogg").absolutePath, secret = true)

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
        field("speechAction").set(engine, null)
        field("systemFocusGain").setFloat(engine, 1f)
        field("actionFocus").set(engine, null)
        field("coexistenceContext").set(engine, null)
        (field("recordingOwners").get(engine) as MutableMap<*, *>).clear()
    }

    private fun field(name: String) = engine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}
