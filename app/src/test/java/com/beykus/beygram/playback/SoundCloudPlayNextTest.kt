package com.beykus.beygram.playback

import android.app.Application
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.domain.model.MediaKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class)
@androidx.annotation.OptIn(UnstableApi::class)
class SoundCloudPlayNextTest {
    private val engine = PlaybackEngine
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val candidate = track("9202")
    private val providerField = MusicProviders::class.java.getDeclaredField("soundCloudProvider").apply { isAccessible = true }
    private val loadedField = MusicProviders::class.java.getDeclaredField("soundCloudLoaded").apply { isAccessible = true }
    private var originalProvider: Any? = null
    private var originallyLoaded = false

    @Before fun selectAccount() {
        engine.stopAll()
        engine.setActiveAccount("owner-a")
        // Even a regression that erroneously prepares an item must not call the live catalog.
        originalProvider = providerField.get(MusicProviders)
        originallyLoaded = loadedField.getBoolean(MusicProviders)
        providerField.set(MusicProviders, null)
        loadedField.setBoolean(MusicProviders, true)
        while (shadowOf(app).nextStartedService != null) Unit
    }

    @After fun reset() {
        engine.stopAll()
        providerField.set(MusicProviders, originalProvider)
        loadedField.setBoolean(MusicProviders, originallyLoaded)
    }

    @Test fun activeOwnerEditsThePublicQueueWithoutPreparingOrReplacingItsCurrentSource() {
        val player = pausedPublicQueue()
        val before = assertNotNullMediaItem(player)
        assertTrue(engine.canQueueSoundCloudNextFromUi(candidate.key, "owner-a"))

        assertTrue(engine.queueSoundCloudNextFromUi(candidate, "owner-a", engine.queueGeneration))

        assertEquals(listOf(before.mediaId, candidate.key, track("9300").key), engine.state.value.queue.map { it.key })
        assertEquals(0, engine.state.value.queueIndex)
        assertEquals(4_000L, player.currentPosition)
        assertSame(before.soundCloudTicket, player.currentMediaItem?.soundCloudTicket)
        assertEquals(3, player.mediaItemCount)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertFalse(player.playWhenReady)
        assertFalse(engine.state.value.intentPlaying)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun switchingAccountsInvalidatesAnOldMenuEvenWithTheSamePublicTrack() {
        pausedPublicQueue()
        engine.setActiveAccount("owner-b")
        val player = pausedPublicQueue()
        val before = engine.state.value
        assertFalse(engine.canQueueSoundCloudNextFromUi(candidate.key, "owner-a"))
        assertFalse(engine.queueSoundCloudNextFromUi(candidate, "owner-a", engine.queueGeneration))
        assertSame(before, engine.state.value)
        assertEquals(2, player.mediaItemCount)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertFalse(player.playWhenReady)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun replacingTheQueueInvalidatesAStaleMenuClickUnderTheSameAccount() {
        pausedPublicQueue()
        val oldGeneration = engine.queueGeneration
        val player = pausedPublicQueue()
        val before = engine.state.value
        assertTrue(engine.canQueueSoundCloudNextFromUi(candidate.key, "owner-a"))
        assertFalse(engine.queueSoundCloudNextFromUi(candidate, "owner-a", oldGeneration))
        assertSame(before, engine.state.value)
        assertEquals(2, player.mediaItemCount)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertFalse(player.playWhenReady)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun anOutOfSyncTimelineIsNotRebuilt() {
        val player = pausedPublicQueue()
        player.addMediaItem(MediaItem.fromUri("file:///nonexistent-test-only.wav"))
        val before = engine.state.value
        assertFalse(engine.canQueueSoundCloudNextFromUi(candidate.key, "owner-a"))
        assertFalse(engine.queueSoundCloudNextFromUi(candidate, "owner-a", engine.queueGeneration))
        assertSame(before, engine.state.value)
        assertEquals(3, player.mediaItemCount)
        assertEquals(4_000L, player.currentPosition)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertFalse(player.playWhenReady)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun idleAndTelegramQueuesNeverStartOrReplacePlaybackThroughThisAction() {
        assertFalse(engine.canQueueSoundCloudNextFromUi(candidate.key, "owner-a"))
        assertFalse(engine.queueSoundCloudNextFromUi(candidate, "owner-a", engine.queueGeneration))
        assertNull(engine.state.value.item)

        val telegram = PlaybackItem("tg|fixture", MediaKind.Audio, "", "Fixture", 30,
            origin = PlaybackOrigin(10, 11, "owner-a"))
        val player = pausedQueue(listOf(telegram))
        val before = engine.state.value
        assertFalse(engine.canQueueSoundCloudNextFromUi(candidate.key, "owner-a"))
        assertFalse(engine.queueSoundCloudNextFromUi(candidate, "owner-a", engine.queueGeneration))
        assertSame(before, engine.state.value)
        assertEquals(telegram.key, player.currentMediaItem?.mediaId)
        assertEquals(1, player.mediaItemCount)
        assertEquals(4_000L, player.currentPosition)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertFalse(player.playWhenReady)
        assertNull(shadowOf(app).nextStartedService)
    }

    private fun assertNotNullMediaItem(player: Player) = requireNotNull(player.currentMediaItem).also {
        requireNotNull(it.soundCloudTicket)
    }

    private fun pausedPublicQueue(): Player =
        pausedQueue(listOf(track("9101"), track("9300")).map(ProviderTracks::playbackItem))

    private fun pausedQueue(items: List<PlaybackItem>): Player {
        // Install the real Media3 timeline without preparing any audio or contacting a provider.
        engine.javaClass.getDeclaredMethod(
            "startQueue", Context::class.java, PlaybackQueue::class.java, PlaybackQueueSource::class.java,
            Long::class.javaObjectType, Float::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(engine, app, PlaybackQueue(items, 0), null, 4_000L, 0f, false, false)
        return engine.player(app)
    }

    private fun track(id: String) = ProviderTrack(id, "Track $id", listOf("Fixture"), null, 30_000L,
        coverUrl = null, isAvailable = true, source = ProviderSource.SoundCloud)
}
