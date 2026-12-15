package com.beykus.beygram.playback

import android.app.Application
import android.media.MediaRecorder
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.ui.screens.chat.AudioNoteRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaRecorder
import org.robolectric.shadows.ShadowStatFs
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class, shadows = [RecordingStartShadow::class])
class RecordingCrossfadeOrderTest {
    @Test
    fun pauseReleasesAnExistingCrossfadeTailBeforeTheVoiceRecorderStarts() {
        assertEquals(listOf("primary.pause", "tail.release", "recorder.start"), startVoiceDuringOverlap(MusicInterference.Pause))
    }

    @Test
    fun continueStartsTheVoiceRecorderWithoutPausingOrReleasingTheOverlap() {
        assertEquals(listOf("recorder.start"), startVoiceDuringOverlap(MusicInterference.Continue))
    }

    private fun startVoiceDuringOverlap(policy: MusicInterference): List<String> {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val engine = PlaybackEngine
        val owner = Any()
        val calls = mutableListOf<String>()
        val primary = fakePlayer("primary", calls)
        val tail = fakePlayer("tail", calls)
        val crossfader = engineField("crossfader").get(engine) as TrackCrossfader
        val exoField = engineField("exo")
        @Suppress("UNCHECKED_CAST")
        val playback = engineField("_state").get(engine) as MutableStateFlow<PlaybackState>
        @Suppress("UNCHECKED_CAST")
        val envelopes = engineField("musicEnvelopes").get(engine) as MutableMap<ExoPlayer, Float>
        val previousState = playback.value
        val previousPlayer = exoField.get(engine)
        val previousPreferences = AudioCoexistenceSettings.state.value
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val recorder = AudioNoteRecorder(
            context, scope, onFinished = { _, _ -> error("The synthetic take is not sent") },
            onError = { error(it) }, onCoexistence = { engine.updateRecording(context, owner, it) },
        )
        ShadowStatFs.registerStats(context.filesDir, 32768, 32768, 32768)
        RecordingStartShadow.onStart = { calls += "recorder.start" }
        try {
            AudioCoexistenceSettings.update(context) {
                AudioCoexistencePreferences(policies = mapOf(CoexistenceAction.RecordVoice to CoexistencePolicy(policy)))
            }
            playback.value = PlaybackState(
                item = PlaybackItem("incoming", MediaKind.Audio, "", "Synthetic", 30),
                playing = true, intentPlaying = true,
            )
            exoField.set(engine, primary)
            stageAudibleOverlap(crossfader, tail)
            assertTrue(crossfader.isOverlapping())

            recorder.press()

            assertTrue(recorder.active)
            assertEquals(policy == MusicInterference.Continue, crossfader.isOverlapping())
            return calls.toList()
        } finally {
            playback.value = previousState
            recorder.dispose()
            engine.updateRecording(context, owner, null)
            crossfader.cancel(primary)
            envelopes.remove(primary)
            envelopes.remove(tail)
            exoField.set(engine, previousPlayer)
            AudioCoexistenceSettings.update(context) { previousPreferences }
            scope.cancel()
            ShadowStatFs.unregisterStats(context.filesDir)
            RecordingStartShadow.onStart = null
        }
    }

    /** Stage the real crossfader just after the tail became audible; don't wait on decoders or a fade clock. */
    private fun stageAudibleOverlap(crossfader: TrackCrossfader, tail: ExoPlayer) {
        val current = TrackCrossfader::class.java.getDeclaredField("current").apply { isAccessible = true }
        val watch = current.type.getDeclaredConstructor(String::class.java).apply { isAccessible = true }.newInstance("outgoing")
        watch.javaClass.getDeclaredField("tail").apply { isAccessible = true }.set(watch, tail)
        watch.javaClass.getDeclaredField("volumeTouched").apply { isAccessible = true }.setBoolean(watch, true)
        current.set(crossfader, watch)
    }

    private fun fakePlayer(label: String, calls: MutableList<String>): ExoPlayer = Proxy.newProxyInstance(
        ExoPlayer::class.java.classLoader,
        arrayOf(ExoPlayer::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "pause", "release" -> { calls += "$label.${method.name}"; null }
            "setVolume" -> null
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.get(0)
            else -> error("Unexpected $label call: ${method.name}")
        }
    } as ExoPlayer

    private fun engineField(name: String) = PlaybackEngine.javaClass.getDeclaredField(name).apply { isAccessible = true }
}

@Implements(MediaRecorder::class)
class RecordingStartShadow : ShadowMediaRecorder() {
    @Implementation
    protected override fun start() {
        onStart?.invoke()
        super.start()
    }

    companion object {
        var onStart: (() -> Unit)? = null
    }
}
