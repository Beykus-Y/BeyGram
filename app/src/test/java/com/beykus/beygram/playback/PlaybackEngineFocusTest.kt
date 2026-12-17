package com.beykus.beygram.playback

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.BroadcastReceiver
import android.content.Intent
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Looper
import android.view.KeyEvent
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.media.bgmix.BgMixPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAudioManager
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.shadows.ShadowToast

private object FocusOrderProbe {
    var serviceWasStartedAtFocusRequest: Boolean? = null
}

@Implements(AudioManager::class)
class FocusOrderAudioManagerShadow : ShadowAudioManager() {
    @Implementation(minSdk = 26)
    override fun requestAudioFocus(request: android.media.AudioFocusRequest): Int {
        val app = RuntimeEnvironment.getApplication() as Application
        FocusOrderProbe.serviceWasStartedAtFocusRequest = shadowOf(app).peekNextStartedService() != null
        return super.requestAudioFocus(request)
    }
}

class SpeechServiceProbeApplication : Application() {
    var rejectSpeechService = false
    var speechServiceStarts = 0
    private val acceptedSpeechStarts = ArrayDeque<Intent>()

    override fun startForegroundService(service: Intent): ComponentName? {
        val component = service.component
        if (component?.className != SpeechForegroundService::class.java.name) {
            return super.startForegroundService(service)
        }
        speechServiceStarts++
        if (rejectSpeechService) throw ForegroundServiceStartNotAllowedException("fixture rejection")
        // The probe controls Android's enqueue boundary. The tests deliver the copied intent to
        // the real Service.onStartCommand, optionally making the actual foreground promotion fail.
        acceptedSpeechStarts.addLast(Intent(service))
        return component
    }

    fun nextSpeechStart(): Intent? = acceptedSpeechStarts.removeFirstOrNull()
}

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class)
class PlaybackEngineFocusTest {
    private val engine = PlaybackEngine

    @Before
    fun resetFocusState() {
        // The PAUSED Robolectric queue can be discarded between methods while the
        // engine singleton survives. Recover only a stranded test-sandbox marker.
        shadowOf(Looper.getMainLooper()).idle()
        val pending = field("speechServicePending")
        if (pending.getBoolean(engine)) pending.setBoolean(engine, false)
        resetSingletonFocus()
    }

    @After
    fun tearDownFocusState() = resetSingletonFocus()

    /** Engine is a singleton: every test starts from the same focus and speech state, in any order. */
    private fun resetSingletonFocus() {
        engine.stopAll()
        // SpeechPlayback.stop notifies even without a player. Its FGS cleanup
        // is posted to Main and must finish in this test, not across teardown.
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Speech service Main callback stranded during test cleanup", field("speechServicePending").getBoolean(engine))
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
        // ShadowApplication records requests; tests that don't deliver a Service callback must not leave one pending.
        field("speechServiceStarting").set(engine, null)
        field("speechServiceRunning").setBoolean(engine, false)
        field("speechServiceRejectedKey").set(engine, null)
        engine.setTopResumedActivity(false)
        (field("recordingOwners").get(engine) as MutableMap<*, *>).clear()
    }

    @Test
    fun invalidVoiceSpeedDoesNotChangeSpeech() {
        engine.setVoiceSpeed(1f)
        engine.setVoiceSpeed(7.3f)
        assertEquals(1f, engine.speechState.value.speed, 0f)
    }

    @Test
    fun manualSpeechPlayClearsFocusSuspension() {
        // The test voice has no playable URI, so ExoPlayer would fail it asynchronously and clear the state.
        // Set the paused speech state directly and check only the focus logic of the manual Play.
        val context = ApplicationProvider.getApplicationContext<Application>()
        field("coexistenceContext").set(engine, context)
        val voice = PlaybackItem("voice-focus", MediaKind.Voice, "", "", 30)
        val speech = field("speech").get(engine) as SpeechPlayback
        @Suppress("UNCHECKED_CAST")
        val current = speech.javaClass.getDeclaredField("current").apply { isAccessible = true }
            .get(speech) as MutableStateFlow<PlaybackState>
        current.value = PlaybackState(item = voice, intentPlaying = false)
        field("focusSuspended").setBoolean(engine, true)

        engine.toggleSpeech(voice.key)
        assertFalse(field("focusSuspended").getBoolean(engine))
    }

    @Test
    fun suspensionIsNotReleasedByTimeAlone() {
        // Длинный звонок даёт LOSS_TRANSIENT на минуты: время само по себе приостановку не снимает.
        val context = ApplicationProvider.getApplicationContext<Application>()
        field("coexistenceContext").set(engine, context)
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        assertTrue(field("focusSuspended").getBoolean(engine))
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
    fun foregroundPlayOfRestoredMusicStartsServiceOnlyOnceAfterFocusIsGranted() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        engine.togglePlayPauseFromUi()

        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
        assertNull(app.nextStartedService)

        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.togglePlayPauseFromUi()

        assertTrue(player.playWhenReady)
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)
        assertNull(app.nextStartedService)
    }

    @Test
    fun requestedUiQueueItemNeverTogglesAReplacementTrackOrAnotherAccount() = withRestoredMusic { context, player ->
        val previousAccount = engine.activeAccount()
        val account = previousAccount ?: "foreground-focus-test"
        val current = engine.state.value.item!!
        val requested = current.copy(key = "profile|$account|42|123", title = "Profile track", origin = null, accountId = account, fileId = 123)
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        fun sourceFor(accountId: String) = PlaybackQueueSource(
            accountId = accountId,
            observeFile = { MutableStateFlow(MediaFileState(id = it)) },
            download = {},
            loadMore = null,
        )
        val source = sourceFor(account)
        try {
            engine.setActiveAccount(account)
            val otherAccount = "$account-other"
            val foreign = requested.copy(key = "profile|$otherAccount|42|123", accountId = otherAccount)
            engine.controlQueueItemFromUi(context, listOf(foreign), 0, sourceFor(otherAccount), pauseRequested = false)
            assertEquals(current.key, engine.state.value.item?.key)
            assertFalse(player.playWhenReady)

            // A queued Pause refers to the displayed profile item, not the now-active replacement.
            audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            engine.togglePlayPauseFromUi()
            assertTrue(player.playWhenReady)
            engine.controlQueueItemFromUi(context, listOf(requested), 0, source, pauseRequested = true)
            assertEquals(current.key, engine.state.value.item?.key)
            assertTrue(player.playWhenReady)

            // An explicit Play/chooser may deliberately start that profile item. Repeating Play
            // while it is active must not turn it back off.
            repeat(2) {
                engine.controlQueueItemFromUi(context, listOf(requested), 0, source, pauseRequested = false)
                assertEquals(requested.key, engine.state.value.item?.key)
                assertTrue(player.playWhenReady)
            }
            repeat(2) {
                engine.controlQueueItemFromUi(context, listOf(requested), 0, source, pauseRequested = true)
                assertEquals(requested.key, engine.state.value.item?.key)
                assertFalse(player.playWhenReady)
            }

            audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            engine.controlQueueItemFromUi(context, listOf(requested), 0, source, pauseRequested = false)
            assertTrue(player.playWhenReady)
            assertEquals(requested.key, engine.state.value.item?.key)
        } finally {
            // withRestoredMusic owns engine stop/teardown; this test only added the account selection.
            field("activeAccountId").set(engine, previousAccount)
        }
    }

    @Test
    fun foregroundPlayExplainsTransientFocusWaitAndResumesOnGain() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.togglePlayPauseFromUi()
        val focusRequest = audio.lastAudioFocusRequest
        assertTrue(player.playWhenReady)
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)

        focusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(player.playWhenReady)
        engine.togglePlayPauseFromUi()
        assertFalse(player.playWhenReady)
        assertEquals(context.getString(com.beykus.beygram.R.string.music_waiting_for_audio_focus), ShadowToast.getTextOfLatestToast())
        assertNull(app.nextStartedService)
        assertEquals(focusRequest.audioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)

        focusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun explicitStopClearsPlayWhenReadyBeforeTheNextSilentRestore() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)

        engine.togglePlayPauseFromUi()
        assertTrue(player.playWhenReady)

        engine.stopAll()

        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
    }

    @Test
    fun foregroundPlayWithDeniedFocusLeavesExistingPausedServiceAlone() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.togglePlayPauseFromUi()
        assertTrue(player.playWhenReady)
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)
        assertNull(app.nextStartedService)
        engine.pause()
        assertNull(app.nextStoppedService)
        val pausedKey = engine.state.value.item?.key
        val pausedQueue = engine.state.value.queue.map { it.key }

        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        engine.togglePlayPauseFromUi()

        assertEquals(pausedKey, engine.state.value.item?.key)
        assertEquals(pausedQueue, engine.state.value.queue.map { it.key })
        assertFalse(player.playWhenReady)
        assertNull(app.nextStartedService)
        assertNull(app.nextStoppedService)
    }

    @Test
    @Config(shadows = [FocusOrderAudioManagerShadow::class])
    fun deniedNonTopNewQueueDoesNotStartServiceAndGrantedFreshPlayStartsOnce() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        assertTrue(field("foreground").getBoolean(engine))
        engine.setTopResumedActivity(false)
        FocusOrderProbe.serviceWasStartedAtFocusRequest = null
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        val current = engine.state.value.item!!

        val queue = listOf(
            current.copy(key = "background-focus-first", title = "First"),
            current.copy(key = "background-focus-second", title = "Second"),
        )
        engine.playQueue(context, queue, 0)

        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
        assertEquals(false, FocusOrderProbe.serviceWasStartedAtFocusRequest)
        assertNull(app.nextStartedService)
        assertNull(app.nextStoppedService)

        // Re-selecting the same item calls togglePlayPause instead of the fresh startQueue path.
        // Pick a different item so both halves exercise the scope of this fix.
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.playQueue(context, queue, 1)

        assertTrue(player.playWhenReady)
        assertEquals(queue[1].key, engine.state.value.item?.key)
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)
        assertNull(app.nextStartedService)
        assertNull(app.nextStoppedService)
    }

    @Test
    fun deniedNonTopNewSingleLeavesAnExistingPausedServiceAlone() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        val current = engine.state.value.item!!
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.togglePlayPauseFromUi()
        assertTrue(player.playWhenReady)
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)
        engine.pause()
        assertNull(app.nextStoppedService)

        engine.setTopResumedActivity(false)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        engine.play(context, current.copy(key = "denied-non-top-single", title = "New single"))

        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
        assertNull(app.nextStartedService)
        assertNull(app.nextStoppedService)
    }

    @Test
    fun deniedFocusOnNewVisibleSingleDoesNotLeavePlaybackServiceStarted() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        val current = engine.state.value.item!!
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        engine.play(context, current.copy(key = "denied-focus-new-single", title = "New track"))

        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
        assertNull(app.nextStartedService)
        assertNull(app.nextStoppedService)
    }

    @Test
    fun deniedFocusOnNewVisibleQueueDoesNotLeavePlaybackServiceStarted() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        val current = engine.state.value.item!!
        val first = current.copy(key = "denied-focus-queue-first", title = "First")
        val second = current.copy(key = "denied-focus-queue-second", title = "Second")
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        engine.playQueue(context, listOf(first, second), 0)

        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
        assertNull(app.nextStartedService)
        assertNull(app.nextStoppedService)
    }

    @Test
    fun privateSingleStopsExistingPublicPlaybackService() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        val publicItem = engine.state.value.item!!
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.togglePlayPauseFromUi()
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)
        assertNull(app.nextStartedService)
        engine.pause()
        assertNull(app.nextStoppedService)

        engine.play(context, publicItem.copy(key = "private-single", secret = true))

        assertTrue(engine.state.value.item?.systemPrivate == true)
        assertEquals(PlaybackService::class.java.name, app.nextStoppedService?.component?.className)
        // The established single-item path stops once before starting and once after playPrimary.
        assertEquals(PlaybackService::class.java.name, app.nextStoppedService?.component?.className)
        assertNull(app.nextStoppedService)
        assertNull(app.nextStartedService)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun privateQueueStopsExistingPublicPlaybackService() = withRestoredMusic { context, player ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val app = shadowOf(context)
        val publicItem = engine.state.value.item!!
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        engine.togglePlayPauseFromUi()
        assertEquals(PlaybackService::class.java.name, app.nextStartedService?.component?.className)
        assertNull(app.nextStartedService)
        engine.pause()
        assertNull(app.nextStoppedService)

        val privateItem = publicItem.copy(key = "private-queue", secret = true)
        // Public queue entry points intentionally route private media to startSingle. Exercise the
        // defensive private-item branch in startQueue directly so this test covers that method too.
        engine.javaClass.getDeclaredMethod(
            "startQueue",
            android.content.Context::class.java,
            PlaybackQueue::class.java,
            PlaybackQueueSource::class.java,
            Long::class.javaObjectType,
            Float::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(
            engine,
            context,
            PlaybackQueue(listOf(privateItem), 0),
            null,
            null,
            0f,
            true,
            true,
        )

        assertTrue(engine.state.value.item?.systemPrivate == true)
        assertEquals(PlaybackService::class.java.name, app.nextStoppedService?.component?.className)
        assertNull(app.nextStoppedService)
        assertNull(app.nextStartedService)
        assertTrue(player.playWhenReady)
    }

    private fun withRestoredMusic(block: (Application, ExoPlayer) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = shadowOf(context)
        while (app.nextStartedService != null) Unit
        while (app.nextStoppedService != null) Unit
        val dataSize = 16_000 // 1 second of silence, 8 kHz mono PCM16.
        val file = File.createTempFile("foreground-focus", ".wav", context.cacheDir)
        try {
            file.writeBytes(ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
                putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
                put("data".toByteArray()).putInt(dataSize)
            }.array())
            val accountId = engine.activeAccount() ?: "foreground-focus-test"
            val item = PlaybackItem("foreground-focus", MediaKind.Audio, file.path, "Silence", 1,
                origin = PlaybackOrigin(1, 2, accountId))
            val source = PlaybackQueueSource(
                accountId = accountId,
                observeFile = { MutableStateFlow(MediaFileState(id = it)) },
                download = {},
                loadMore = null,
            )
            engine.setForeground(true)
            engine.setTopResumedActivity(true)
            engine.restoreQueue(context, listOf(item), 0, source, 0, false, PlaybackRepeatMode.Off)
            // The test reset clears the focus context, but halt intentionally retains the process-wide player.
            // A reused player does not run createPlayer/ensureCoexistence again. Bind this test's AudioManager.
            field("coexistenceContext").set(engine, context.applicationContext)
            assertEquals(item.key, engine.state.value.item?.key)
            block(context, field("exo").get(engine) as ExoPlayer)
        } finally {
            engine.setForeground(false)
            engine.setTopResumedActivity(false)
            engine.stopAll()
            file.delete()
        }
    }

    @Test
    @Config(application = SpeechServiceProbeApplication::class)
    fun rejectedSpeechForegroundServicePausesOnLeavingWithoutRetryOrMusicHandoff() =
        withMusicInterruptedBySpeech(keepSpeechBuffering = true) { context, music, voice ->
            val probe = context as SpeechServiceProbeApplication
            probe.rejectSpeechService = true
            val looper = shadowOf(Looper.getMainLooper())
            looper.idle()
            assertSpeechServiceStarts(probe, 1)
            assertTrue(engine.speechState.value.intentPlaying)
            assertEquals(context.getString(com.beykus.beygram.R.string.speech_foreground_only),
                ShadowToast.getTextOfLatestToast())
            assertEquals(android.media.session.PlaybackState.STATE_NONE, engine.speechTransportState.value)

            engine.setForeground(false)
            looper.idle()
            assertEquals(voice.key, engine.speechState.value.item?.key)
            assertFalse(engine.speechState.value.intentPlaying)
            assertFalse(engine.speechState.value.playing)
            assertFalse(engine.speechState.value.waitingForFocus)
            assertFalse(music.playWhenReady)
            assertSpeechServiceStarts(probe, 1)

            engine.setForeground(true)
            looper.idle()
            assertFalse(engine.speechState.value.intentPlaying)
            assertSpeechServiceStarts(probe, 1)
            probe.rejectSpeechService = false
            assertTrue(engine.toggleSpeech(voice.key))
            looper.idle()
            assertSpeechServiceStarts(probe, 2)
            assertTrue(engine.speechState.value.intentPlaying)
            val intent = takeSpeechServiceIntent(context)
            val controller = Robolectric.buildService(SpeechForegroundService::class.java).create()
            try {
                controller.get().onStartCommand(intent, 0, 1)
                assertTrue(engine.speechTransportState.value != android.media.session.PlaybackState.STATE_NONE)
                engine.setForeground(false)
                looper.idle()
                assertTrue("promoted service preserves background playback", engine.speechState.value.intentPlaying)
                assertFalse(music.playWhenReady)
            } finally {
                engine.stopAll()
                looper.idle()
                controller.destroy()
            }
        }

    @Test
    @Config(application = SpeechServiceProbeApplication::class)
    fun speechForegroundServiceAlreadyRejectedInBackgroundPausesImmediately() =
        withMusicInterruptedBySpeech(keepSpeechBuffering = true) { context, music, voice ->
            val probe = context as SpeechServiceProbeApplication
            probe.rejectSpeechService = true
            // The start is deliberately deferred until the initial media/focus callbacks complete.
            engine.setForeground(false)
            shadowOf(Looper.getMainLooper()).idle()

            assertSpeechServiceStarts(probe, 1)
            assertEquals(voice.key, engine.speechState.value.item?.key)
            assertFalse(engine.speechState.value.intentPlaying)
            assertFalse(engine.speechState.value.waitingForFocus)
            assertFalse(music.playWhenReady)
            assertEquals(android.media.session.PlaybackState.STATE_NONE, engine.speechTransportState.value)
        }

    @Test
    @Config(application = SpeechServiceProbeApplication::class)
    fun enqueuedSpeechServiceRejectionDuringPromotionKeepsForegroundOnly() =
        withMusicInterruptedBySpeech(keepSpeechBuffering = true) { context, music, voice ->
            val looper = shadowOf(Looper.getMainLooper())
            looper.idle()
            val intent = takeSpeechServiceIntent(context)
            assertEquals(android.media.session.PlaybackState.STATE_NONE, engine.speechTransportState.value)
            val controller = Robolectric.buildService(SpeechForegroundService::class.java).create()
            try {
                val instance = controller.get()
                val shadow = shadowOf(instance)
                shadow.setThrowInStartForeground(SecurityException("fixture denied promotion"))
                instance.onStartCommand(intent, 0, 3)

                assertEquals(3, shadow.stopSelfResultId)
                assertTrue(engine.speechState.value.intentPlaying)
                assertEquals(context.getString(com.beykus.beygram.R.string.speech_foreground_only),
                    ShadowToast.getTextOfLatestToast())
                engine.setForeground(false)
                looper.idle()
                assertEquals(voice.key, engine.speechState.value.item?.key)
                assertFalse(engine.speechState.value.intentPlaying)
                assertFalse(music.playWhenReady)
                assertSpeechServiceStarts(context as SpeechServiceProbeApplication, 1)
            } finally {
                controller.destroy()
            }
        }

    @Test
    @Config(application = SpeechServiceProbeApplication::class)
    fun homeBetweenEnqueueAndPromotionDoesNotLetAnOldStartProtectOrPauseNewSpeech() =
        withMusicInterruptedBySpeech(keepSpeechBuffering = true) { context, music, voice ->
            val main = shadowOf(Looper.getMainLooper())
            val noTransport = android.media.session.PlaybackState.STATE_NONE
            main.idle()
            val stale = takeSpeechServiceIntent(context)
            engine.setForeground(false)
            main.idle()
            assertFalse("enqueued is not background protection", engine.speechState.value.intentPlaying)
            assertFalse(music.playWhenReady)
            val probe = context as SpeechServiceProbeApplication
            assertSpeechServiceStarts(probe, 1)

            engine.setForeground(true)
            val next = voice.copy(key = "speech-after-stale-start")
            engine.play(context, next)
            main.idle()
            assertSpeechServiceStarts(probe, 1)
            val oldService = Robolectric.buildService(SpeechForegroundService::class.java).create()
            try {
                oldService.get().onStartCommand(stale, 0, 4)
                assertEquals(4, shadowOf(oldService.get()).stopSelfResultId)
                assertEquals(noTransport, engine.speechTransportState.value)
                assertEquals(next.key, engine.speechState.value.item?.key)
                assertTrue(engine.speechState.value.intentPlaying)
            } finally {
                oldService.destroy()
            }
            main.idle()
            assertSpeechServiceStarts(probe, 2)
            val intent = takeSpeechServiceIntent(context)
            val newService = Robolectric.buildService(SpeechForegroundService::class.java).create()
            try {
                newService.get().onStartCommand(intent, 0, 1)
                assertTrue(engine.speechTransportState.value != noTransport)
                engine.setForeground(false)
                main.idle()
                assertTrue(engine.speechState.value.intentPlaying)
            } finally {
                engine.stopAll()
                main.idle()
                newService.destroy()
            }
        }

    private fun speechServiceFixtureState(probe: SpeechServiceProbeApplication): String {
        val state = engine.speechState.value
        return "probeContext=${field("coexistenceContext").get(engine) === probe}, " +
            "pending=${field("speechServicePending").getBoolean(engine)}, " +
            "starting=${field("speechServiceStarting").get(engine) != null}, " +
            "promoted=${field("speechServiceRunning").getBoolean(engine)}, " +
            "rejected=${field("speechServiceRejectedKey").get(engine) != null}, " +
            "intent=${state.intentPlaying}, buffering=${state.isBuffering}, " +
            "waiting=${state.waitingForFocus}, failed=${state.failed}, ended=${state.ended}"
    }

    private fun assertSpeechServiceStarts(probe: SpeechServiceProbeApplication, count: Int) {
        assertEquals("Speech enqueue attempts: ${speechServiceFixtureState(probe)}", count, probe.speechServiceStarts)
    }

    private fun takeSpeechServiceIntent(context: Application): Intent {
        val probe = context as SpeechServiceProbeApplication
        assertSame(probe, field("coexistenceContext").get(engine))
        assertFalse("Main callback did not drain: ${speechServiceFixtureState(probe)}",
            field("speechServicePending").getBoolean(engine))
        val intent = checkNotNull(probe.nextSpeechStart()) {
            "Expected speech enqueue: starts=${probe.speechServiceStarts}, ${speechServiceFixtureState(probe)}"
        }
        assertEquals(SpeechForegroundService::class.java.name, intent.component?.className)
        assertTrue("Service start must carry its production generation", intent.getLongExtra(SPEECH_SERVICE_GENERATION, 0L) > 0L)
        return intent
    }

    @Test
    fun noisySpeechRouteDoesNotResumeInterruptedMusicInTheBackground() =
        withMusicInterruptedBySpeech { _, music, voice ->
            engine.setForeground(false)
            val speech = field("speech").get(engine) as SpeechPlayback
            val speechPlayer = SpeechPlayback::class.java.getDeclaredField("player")
                .apply { isAccessible = true }.get(speech) as ExoPlayer
            // Robolectric did not deliver the platform broadcast to Media3's receiver.
            // Recreate Media3's documented ordering: the individual reason, then its
            // real player's paused aggregate event. No separate call to the engine hook.
            speech.listenerFor(speechPlayer).onPlayWhenReadyChanged(
                false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY,
            )
            speechPlayer.pause()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(voice.key, engine.speechState.value.item?.key)
            assertFalse("Exo's noisy callback must actually pause speech", engine.speechState.value.intentPlaying)
            assertFalse("the interrupted music must not restart over the speaker", music.playWhenReady)
            assertFalse(engine.state.value.intentPlaying)
        }

    @Test
    @Config(application = SpeechServiceProbeApplication::class)
    fun noisyRouteCancelsDelayedSpeechFocusAndStopsItsForegroundService() = withRestoredMusic { context, music ->
        val audio = shadowOf(context.getSystemService(AudioManager::class.java))
        val main = shadowOf(Looper.getMainLooper())
        val track = requireNotNull(engine.state.value.item)
        // Keep the live renderer buffering without letting the tiny PCM fixture end asynchronously.
        val source = GrowingPlaybackSource(
            totalSize = File(track.path).length(), readablePrefix = { 0L },
            isComplete = { false }, completedPath = { null }, isDownloading = { true },
            onNeedMore = {}, advertiseLength = false,
        )
        val voice = PlaybackItem("noisy-delayed-voice", MediaKind.Voice, track.path, "", 30,
            mimeType = "audio/wav", accountId = track.accountId, growing = source)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        engine.toggle(context, voice)
        val delayed = checkNotNull(audio.lastAudioFocusRequest)
        assertTrue(engine.speechState.value.waitingForFocus)
        assertEquals(voice.key, field("resumeSpeechOnFocus").get(engine))
        main.idle()

        val service = Robolectric.buildService(SpeechForegroundService::class.java).create()
        try {
            service.get().onStartCommand(takeSpeechServiceIntent(context), 0, 1)
            assertEquals(android.media.session.PlaybackState.STATE_PAUSED, engine.speechTransportState.value)
            val app = shadowOf(context)
            while (app.nextStoppedService != null) Unit
            val speech = field("speech").get(engine) as SpeechPlayback
            val player = SpeechPlayback::class.java.getDeclaredField("player")
                .apply { isAccessible = true }.get(speech) as ExoPlayer
            assertFalse("Delayed speech is already paused when the route changes", player.playWhenReady)
            speech.listenerFor(player).onPlayWhenReadyChanged(
                false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY,
            )
            main.idle()

            assertEquals(voice.key, engine.speechState.value.item?.key)
            assertFalse(engine.speechState.value.waitingForFocus)
            assertFalse(field("focusQueued").getBoolean(engine))
            assertEquals(delayed.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
            assertEquals(android.media.session.PlaybackState.STATE_NONE, engine.speechTransportState.value)
            assertEquals(SpeechForegroundService::class.java.name,
                app.nextStoppedService?.component?.className)

            delayed.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            main.idle()
            assertFalse(engine.speechState.value.intentPlaying)
            assertFalse(engine.speechState.value.playing)
            assertFalse(engine.speechState.value.waitingForFocus)
            assertFalse(music.playWhenReady)
            assertFalse(field("focusGranted").getBoolean(engine))
            assertSpeechServiceStarts(context as SpeechServiceProbeApplication, 1)
        } finally {
            service.destroy()
        }
    }

    @Test
    fun manualSpeechPauseStillResumesInterruptedMusic() =
        withMusicInterruptedBySpeech { _, music, voice ->
            engine.setForeground(false)
            assertTrue(engine.toggleSpeech(voice.key))

            assertFalse(engine.speechState.value.intentPlaying)
            assertTrue("ordinary speech pause still hands playback back to music", music.playWhenReady)
        }

    @Test
    fun headsetToggleControlsPublicSpeechAndNeverStartsInterruptedMusic() =
        withMusicInterruptedBySpeech { context, music, voice ->
            val musicNotificationButton = mediaButton(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                .setClass(context, PlaybackService::class.java)
            assertFalse(engine.handleSpeechMediaButton(musicNotificationButton))
            assertFalse(engine.handleSpeechMediaButton(mediaButton(KeyEvent.KEYCODE_MEDIA_NEXT)))
            assertTrue(engine.handleSpeechMediaButton(mediaButton(KeyEvent.KEYCODE_HEADSETHOOK)))
            assertEquals(voice.key, engine.speechState.value.item?.key)
            assertFalse(engine.speechState.value.intentPlaying)
            assertFalse(music.playWhenReady)
            assertTrue(engine.handleSpeechMediaButton(mediaButton(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP)))
            assertTrue(engine.handleSpeechMediaButton(mediaButton(KeyEvent.KEYCODE_HEADSETHOOK, repeatCount = 1)))
            assertFalse(engine.speechState.value.intentPlaying)

            assertTrue(engine.handleSpeechMediaButton(mediaButton(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)))
            assertTrue(engine.speechState.value.intentPlaying)
            assertFalse(music.playWhenReady)
        }

    @Test
    fun headsetPauseCancelsSpeechAndMusicResumeAfterTransientFocusLoss() =
        withMusicInterruptedBySpeech { _, music, _ ->
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertFalse(engine.speechState.value.intentPlaying)

            assertTrue(engine.handleSpeechMediaButton(mediaButton(KeyEvent.KEYCODE_MEDIA_PAUSE)))
            change(AudioManager.AUDIOFOCUS_GAIN)

            assertFalse(engine.speechState.value.intentPlaying)
            assertFalse(music.playWhenReady)
        }

    @Test
    fun headsetDoesNotCaptureMusicKeysAfterStoppingOrSwitchingToPrivateSpeech() =
        withMusicInterruptedBySpeech { context, _, voice ->
            val toggle = mediaButton(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            assertTrue(engine.handleSpeechMediaButton(toggle))
            engine.play(context, voice.copy(key = "protected-speech", secret = true))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(android.media.session.PlaybackState.STATE_NONE, engine.speechTransportState.value)
            assertFalse(engine.handleSpeechMediaButton(toggle))
            assertTrue(engine.speechState.value.intentPlaying)

            engine.stopSpeech("protected-speech")
            assertFalse(engine.handleSpeechMediaButton(toggle))
        }

    private fun mediaButton(keyCode: Int, action: Int = KeyEvent.ACTION_DOWN, repeatCount: Int = 0): Intent =
        Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(
            Intent.EXTRA_KEY_EVENT, KeyEvent(1L, 1L, action, keyCode, repeatCount),
        )

    private fun withMusicInterruptedBySpeech(
        keepSpeechBuffering: Boolean = false,
        block: (Application, ExoPlayer, PlaybackItem) -> Unit,
    ) = withRestoredMusic { context, music ->
            val audio = shadowOf(context.getSystemService(AudioManager::class.java))
            audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            val previous = AudioCoexistenceSettings.state.value
            try {
                AudioCoexistenceSettings.update(context) {
                    it.copy(policies = it.policies + (
                        CoexistenceAction.PlayVoice to
                            CoexistencePolicy(MusicInterference.Pause, external = ExternalAudioInterference.Continue)
                        ))
                }
                engine.togglePlayPauseFromUi()
                assertTrue("fixture music must be playing before speech starts", music.playWhenReady)
                val track = requireNotNull(engine.state.value.item)
                // The service tests drive Main through Home, re-play and explicit promotion
                // without letting the tiny local PCM fixture finish on Media3's worker.
                // This is the real growing-file DataSource with no network or download.
                val source = if (keepSpeechBuffering) GrowingPlaybackSource(
                    totalSize = File(track.path).length(), readablePrefix = { 0L },
                    isComplete = { false }, completedPath = { null }, isDownloading = { true },
                    onNeedMore = {}, advertiseLength = false,
                ) else null
                val voice = PlaybackItem("noisy-route-voice", MediaKind.Voice, track.path, "", 30,
                    mimeType = if (source != null) "audio/wav" else "",
                    accountId = track.accountId, growing = source)
                engine.play(context, voice)
                assertEquals(voice.key, engine.speechState.value.item?.key)
                assertTrue("fixture speech must request playback after acquiring focus", engine.speechState.value.intentPlaying)
                assertFalse("speech policy must have interrupted the music", music.playWhenReady)
                if (keepSpeechBuffering) {
                    val probe = context as SpeechServiceProbeApplication
                    assertSame("Engine must launch via the actual probe application", probe, field("coexistenceContext").get(engine))
                    assertFalse("The service fixture must use a public speech item", voice.systemPrivate)
                    assertTrue("Speech request must post a coalesced Main callback: ${speechServiceFixtureState(probe)}",
                        field("speechServicePending").getBoolean(engine))
                    assertEquals(0, probe.speechServiceStarts)
                }
                block(context, music, voice)
            } finally {
                engine.stopAll()
                AudioCoexistenceSettings.update(context) { previous }
            }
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
