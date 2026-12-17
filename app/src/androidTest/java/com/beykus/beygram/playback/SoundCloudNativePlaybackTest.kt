package com.beykus.beygram.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.diagnostics.SoundCloudPlaybackTicket
import com.beykus.beygram.ui.screens.music.soundcloud.SoundCloudTrackRow
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real Android playback source, HLS parser, AAC decoder and AudioTrack on an isolated emulator. The SoundCloud
 * row is production Compose; its Play callback runs an ExoPlayer with the production factory and a fixture network
 * boundary. This does not test the live SoundCloud service, a Telegram account, or FGS/audio-focus behavior.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class SoundCloudNativePlaybackTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val playerContext get() = instrumentation.targetContext
    private var player: ExoPlayer? = null
    private val calls = AtomicInteger()
    private val firstAudio = CountDownLatch(1)
    private val ready = CountDownLatch(1)
    private val receivedError = AtomicReference<PlaybackException?>()
    private val limiterClock = AtomicLong()
    private val permitTail = CountDownLatch(1)
    private val opened = ConcurrentLinkedQueue<String>()
    private val streamFinished = CountDownLatch(1)

    @After fun release() {
        permitTail.countDown()
        instrumentation.runOnMainSync { player?.release() }
    }

    @Test fun tapPlaysExtensionlessMasterBeforeTheEntireSoundCloudTrackArrives() {
        installPlayer { _, _ ->
            calls.incrementAndGet()
            ProviderResult.Success(ProviderAudio(
                "https://fixture.sndcdn.com/manifest", "aac", 64, ProviderAudioTransport.Hls, "application/x-mpegURL",
            ))
        }
        setPlayRow()
        assertEquals(0, calls.get()) // Merely showing the catalog row must not resolve a signed URL.
        tapPlay()
        requirePlayback()
        assertTrue("Native HLS should open the extensionless master AND its extensionless variant", opened.containsAll(
            listOf("manifest", "variant", "init.mp4", "segment00.m4s"),
        ))
        assertFalse("Audio must advance while the tail is withheld", streamFinished.count == 0L)
        assertEquals(1, calls.get())
        val beforeArtwork = positionMs()
        instrumentation.runOnMainSync {
            val engine = requireNotNull(player)
            val old = requireNotNull(engine.currentMediaItem)
            assertEquals(SOUND_CLOUD_STREAM_URI, old.localConfiguration?.uri)
            engine.replaceMediaItem(0, old.buildUpon().setMediaMetadata(
                MediaMetadata.Builder().setTitle("Updated fixture title").build(),
            ).build())
        }
        await("playhead keeps moving after metadata update") { positionMs() > beforeArtwork + 300 }
        assertEquals(1, calls.get())
    }

    @Test fun rateLimitedPlayCanBeRetriedAndProgressiveThenRendersAudio() {
        installPlayer { _, _ ->
            if (calls.incrementAndGet() == 1) ProviderResult.Failure(MusicProviderFailure.RateLimited, retryAfterMs = 2_000)
            else ProviderResult.Success(ProviderAudio(
                "https://fixture.sndcdn.com/audio", "aac", 64, ProviderAudioTransport.Progressive, "audio/mp4",
            ))
        }
        setPlayRow()
        tapPlay()
        await("first player error") { receivedError.get() != null }
        assertEquals(MusicProviderFailure.RateLimited, soundCloudPlaybackFailure(requireNotNull(receivedError.get())))
        assertEquals(1, calls.get())
        receivedError.set(null)
        tapPlay()
        await("manual retry obeys Retry-After") { receivedError.get() != null }
        assertEquals(1, calls.get())
        limiterClock.set(2_001)
        receivedError.set(null)
        tapPlay()
        requirePlayback()
        assertEquals(2, calls.get())
        assertTrue(opened.contains("audio"))
    }

    private fun installPlayer(resolve: ResolveSoundCloudAudio) {
        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(playerContext)
                .setMediaSourceFactory(PlaybackMediaSourceFactory(
                    playerContext,
                    resolveSoundCloud = resolve,
                    streamDataSource = DataSource.Factory { fixtureDataSource() },
                    allowStreamUri = { it.scheme == "https" && it.host == "fixture.sndcdn.com" },
                    rateLimit = SoundCloudPlaybackRateLimit(limiterClock::get),
                ))
                .build().apply {
                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) ready.countDown()
                        }

                        override fun onPlayerError(error: PlaybackException) { receivedError.set(error) }
                    })
                    addAnalyticsListener(object : AnalyticsListener {
                        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                            firstAudio.countDown()
                        }
                    })
                }
        }
    }

    private fun setPlayRow() {
        compose.setContent {
            BeyGramTheme {
                SoundCloudTrackRow(
                    track = ProviderTrack(
                        trackId = "99", title = "Fixture track", artists = listOf("Fixture"), albumTitle = null,
                        durationMs = 24_000, coverUrl = null, isAvailable = true, liked = null,
                        source = ProviderSource.SoundCloud,
                    ),
                    onClick = {
                        val engine = requireNotNull(player)
                        val ticket = SoundCloudPlaybackTicket().also { it.tap() }
                        engine.setMediaItem(MediaItem.Builder().setMediaId("sc:99")
                            .setUri(SOUND_CLOUD_STREAM_URI).setTag(ticket).build())
                        engine.prepare()
                        engine.play()
                    },
                )
            }
        }
    }

    private fun tapPlay() = compose.onNode(hasText("Fixture track") and hasClickAction()).performClick()

    private fun requirePlayback() {
        await("READY") { ready.count == 0L }
        await("AudioTrack position advancing") { firstAudio.count == 0L }
        await("playhead moving") { positionMs() >= 300 }
    }

    private fun await(phase: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        while (SystemClock.elapsedRealtime() < deadline && !predicate()) {
            SystemClock.sleep(40)
        }
        assertTrue("$phase was not reached (player code ${receivedError.get()?.errorCode})", predicate())
    }

    private fun positionMs(): Long {
        var value = 0L
        instrumentation.runOnMainSync { value = requireNotNull(player).currentPosition }
        return value
    }

    private fun fixtureDataSource(): DataSource = object : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var reader: ByteArrayDataSource? = null

        override fun addTransferListener(transferListener: TransferListener) { listeners += transferListener }

        override fun open(dataSpec: DataSpec): Long {
            val name = dataSpec.uri.lastPathSegment ?: throw IOException("Missing fixture resource")
            opened.add(name)
            val bytes = when (name) {
                "manifest" -> "#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS=\"mp4a.40.2\"\nvariant\n".toByteArray()
                "variant" -> asset("variant.m3u8")
                "audio" -> asset("progressive.m4a")
                "init.mp4" -> asset(name)
                else -> {
                    if (!Regex("segment[0-9]{2}\\.m4s").matches(name)) throw IOException("Unknown fixture resource")
                    if (name == "segment05.m4s") {
                        if (!permitTail.await(20, TimeUnit.SECONDS)) throw IOException("Fixture tail timed out")
                        streamFinished.countDown()
                    }
                    asset(name)
                }
            }
            return ByteArrayDataSource(bytes).also { source ->
                reader = source
                listeners.forEach(source::addTransferListener)
            }.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = requireNotNull(reader).read(buffer, offset, length)
        override fun getUri(): Uri? = reader?.uri
        override fun close() { reader?.close(); reader = null }
    }

    private fun asset(name: String): ByteArray =
        instrumentation.context.assets.open("soundcloud-fixture/$name").use { it.readBytes() }
}
