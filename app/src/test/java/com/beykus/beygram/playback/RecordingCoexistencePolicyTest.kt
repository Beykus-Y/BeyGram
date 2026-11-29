package com.beykus.beygram.playback

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * Recording policy as the recorders drive it: the policy is raised when a take starts and cleared with null.
 * The ordering against MediaRecorder start is enforced by the recorders' call sites, not testable here.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class)
class RecordingCoexistencePolicyTest {
    private val engine = PlaybackEngine
    private val owner = Any()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun resetPolicy() = resetState()

    @After
    fun tearDownPolicy() = resetState()

    private fun resetState() {
        AudioCoexistenceSettings.update(context) { AudioCoexistencePreferences() }
        engine.updateRecording(context, owner, null)
    }

    @Test
    fun pausePolicyInterruptsSpeechAndMusicWhenTakeStarts() {
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = mapOf(CoexistenceAction.RecordVoice to CoexistencePolicy(MusicInterference.Pause)))
        }
        engine.updateRecording(context, owner, CoexistenceAction.RecordVoice)
        assertNotNull(field("interruption").get(engine))
        assertFalse(engine.speechState.value.intentPlaying)
    }

    @Test
    fun continuePolicyDoesNotInterruptMusic() {
        engine.updateRecording(context, owner, CoexistenceAction.RecordVoice)
        assertNull(field("interruption").get(engine))
    }

    @Test
    fun clearingWithNullReleasesPausePolicy() {
        AudioCoexistenceSettings.update(context) {
            it.copy(policies = mapOf(CoexistenceAction.RecordVideoNote to CoexistencePolicy(MusicInterference.Pause)))
        }
        engine.updateRecording(context, owner, CoexistenceAction.RecordVideoNote)
        assertNotNull(field("interruption").get(engine))
        engine.updateRecording(context, owner, null)
        assertNull(field("interruption").get(engine))
    }

    private fun field(name: String) = engine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}
