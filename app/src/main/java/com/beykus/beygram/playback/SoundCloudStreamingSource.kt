package com.beykus.beygram.playback

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsDataSourceFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.SOUNDCLOUD_TRACK_KEY_PREFIX
import com.beykus.beygram.data.soundcloud.SoundCloudApi
import com.beykus.beygram.data.soundcloud.SoundCloudHttpClass
import com.beykus.beygram.data.soundcloud.SoundCloudMusicProvider
import com.beykus.beygram.data.soundcloud.isSoundCloudMediaHost
import com.beykus.beygram.data.soundcloud.soundCloudHttpClass
import com.beykus.beygram.diagnostics.SoundCloudPlaybackTicket
import com.beykus.beygram.diagnostics.SoundCloudTraceBuffer
import com.beykus.beygram.diagnostics.SoundCloudTraceBuffer.Phase
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun isSoundCloudTrack(key: String): Boolean = key.startsWith(SOUNDCLOUD_TRACK_KEY_PREFIX)

internal fun soundCloudTrackId(key: String): String? =
    key.takeIf(::isSoundCloudTrack)?.removePrefix(SOUNDCLOUD_TRACK_KEY_PREFIX)
        ?.substringBefore(':')?.takeIf { it.isNotBlank() }

internal val SOUND_CLOUD_STREAM_URI: Uri get() = Uri.parse("beygram-soundcloud://stream")

@OptIn(UnstableApi::class)
internal val MediaItem.soundCloudTicket: SoundCloudPlaybackTicket?
    get() = localConfiguration?.tag as? SoundCloudPlaybackTicket

internal typealias ResolveSoundCloudAudio =
    suspend (String, SoundCloudTraceBuffer.Attempt?) -> ProviderResult<ProviderAudio>

internal class SoundCloudSourceFailure(val failure: MusicProviderFailure) : IOException("SoundCloud: ${failure.name}")

internal fun soundCloudPlaybackFailure(error: PlaybackException): MusicProviderFailure {
    for (cause in generateSequence(error.cause) { it.cause }.take(8)) {
        if (cause is SoundCloudSourceFailure) return cause.failure
        if (cause is StreamLoadFailure) return when (cause.category) {
            SoundCloudHttpClass.RateLimited -> MusicProviderFailure.RateLimited
            SoundCloudHttpClass.Network -> MusicProviderFailure.Network
            // A stale/missing CDN URL is not evidence that the track itself is gone. A retry resolves a fresh link.
            else -> MusicProviderFailure.Unavailable
        }
    }
    return MusicProviderFailure.Unknown
}

internal fun soundCloudPlayerFailure(code: Int): SoundCloudTraceBuffer.PlayerFailure = when (code) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> SoundCloudTraceBuffer.PlayerFailure.Network
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> SoundCloudTraceBuffer.PlayerFailure.Http
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> SoundCloudTraceBuffer.PlayerFailure.Format
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED -> SoundCloudTraceBuffer.PlayerFailure.Decoder
    else -> SoundCloudTraceBuffer.PlayerFailure.Other
}

internal suspend fun resolveSoundCloudWithRetry(
    trackId: String,
    trace: SoundCloudTraceBuffer.Attempt?,
    resolve: ResolveSoundCloudAudio,
    deadlineMs: Long = 18_000,
    backoffMs: Long = 350,
): ProviderResult<ProviderAudio> = withTimeoutOrNull(deadlineMs) {
    val first = resolve(trackId, trace)
    // No automatic retries for rate limits, explicit absence, or invalid payloads.
    if (first is ProviderResult.Failure &&
        (first.failure == MusicProviderFailure.Network || first.failure == MusicProviderFailure.Unavailable)
    ) {
        delay(backoffMs)
        resolve(trackId, trace)
    } else first
} ?: ProviderResult.Failure(MusicProviderFailure.Network)

@OptIn(UnstableApi::class)
internal class PlaybackMediaSourceFactory(
    context: Context,
    private val resolveSoundCloud: ResolveSoundCloudAudio = appSoundCloudResolver(context.applicationContext),
    private val streamDataSource: DataSource.Factory = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(5_000)
        .setReadTimeoutMs(8_000)
        .setAllowCrossProtocolRedirects(false)
        .setUserAgent(SoundCloudApi.USER_AGENT)
        .setDefaultRequestProperties(mapOf("Referer" to "https://soundcloud.com/")),
    private val allowStreamUri: (Uri) -> Boolean = { it.scheme == "https" && isSoundCloudMediaHost(it.host) },
) : MediaSource.Factory {
    private val files = DefaultMediaSourceFactory(PlaybackDataSourceFactory(context.applicationContext))

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply {
        files.setDrmSessionManagerProvider(provider)
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
        files.setLoadErrorHandlingPolicy(policy)
    }

    override fun getSupportedTypes(): IntArray = files.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        if (mediaItem.localConfiguration?.uri != SOUND_CLOUD_STREAM_URI) return files.createMediaSource(mediaItem)
        return SoundCloudStreamingSource(mediaItem, resolveSoundCloud, streamDataSource, allowStreamUri)
    }
}

private fun appSoundCloudResolver(context: Context): ResolveSoundCloudAudio = { track, trace ->
    val provider = MusicProviders.soundCloud(context)
    when (provider) {
        is SoundCloudMusicProvider -> provider.audio(
            track,
            trackHttp = { trace?.http(Phase.TrackHttp, it) },
            streamHttp = { trace?.http(Phase.StreamHttp, it) },
        )
        null -> ProviderResult.Failure(MusicProviderFailure.Unavailable)
        else -> provider.audio(track)
    }
}

/**
 * Resolves just the requested media period. ExoPlayer wraps this single-window source in MaskingMediaSource:
 * the placeholder period becomes the real child period after the child's first timeline arrives.
 * The signed stream URL lives only on the child source. The public timeline and MediaSession retain the stub.
 */
@OptIn(UnstableApi::class)
private class SoundCloudStreamingSource(
    entry: MediaItem,
    private val resolve: ResolveSoundCloudAudio,
    private val streamDataSource: DataSource.Factory,
    private val allowStreamUri: (Uri) -> Boolean,
) : CompositeMediaSource<Unit>() {
    private var entry = entry
    private var scope: CoroutineScope? = null
    private var child: MediaSource? = null
    private var childTimeline: Timeline? = null
    private var failure: SoundCloudSourceFailure? = null

    override fun getMediaItem(): MediaItem = entry

    override fun canUpdateMediaItem(mediaItem: MediaItem): Boolean =
        mediaItem.mediaId == entry.mediaId && mediaItem.localConfiguration?.uri == SOUND_CLOUD_STREAM_URI &&
            mediaItem.soundCloudTicket === entry.soundCloudTicket

    override fun updateMediaItem(mediaItem: MediaItem) {
        entry = mediaItem
        childTimeline?.let(::publishTimeline)
    }

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        val attempt = entry.soundCloudTicket?.resolve()
        val trackId = soundCloudTrackId(entry.mediaId)
        if (trackId == null) {
            failure = SoundCloudSourceFailure(MusicProviderFailure.NotFound)
            return
        }
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = owner
        val callback = Handler(requireNotNull(Looper.myLooper()))
        owner.launch {
            val result = try {
                resolveSoundCloudWithRetry(trackId, attempt, resolve)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ProviderResult.Failure(MusicProviderFailure.Unknown)
            }
            callback.post {
                if (scope !== owner) return@post
                when (result) {
                    is ProviderResult.Failure -> {
                        attempt?.providerFailure(result.failure)
                        failure = SoundCloudSourceFailure(result.failure)
                    }
                    is ProviderResult.Success -> {
                        val stream = result.value
                        val uri = Uri.parse(stream.url)
                        if (!allowStreamUri(uri)) {
                            attempt?.providerFailure(MusicProviderFailure.ServiceChanged)
                            failure = SoundCloudSourceFailure(MusicProviderFailure.ServiceChanged)
                            return@post
                        }
                        attempt?.format(stream.transport)
                        val source = createChild(stream, uri, attempt)
                        child = source
                        prepareChildSource(Unit, source)
                    }
                }
            }
        }
    }

    private fun createChild(
        stream: ProviderAudio,
        streamUri: Uri,
        attempt: SoundCloudTraceBuffer.Attempt?,
    ): MediaSource {
        val playable = entry.buildUpon().setUri(streamUri).setMimeType(stream.mimeType).build()
        fun dataSource(media: Boolean): DataSource =
            SoundCloudStreamDataSource(streamDataSource.createDataSource(), allowStreamUri, attempt, media)
        val policy = SoundCloudLoadPolicy()
        return when (stream.transport) {
            ProviderAudioTransport.Hls -> HlsMediaSource.Factory(HlsDataSourceFactory { type ->
                dataSource(type == C.DATA_TYPE_MEDIA)
            }).setLoadErrorHandlingPolicy(policy).createMediaSource(playable)
            ProviderAudioTransport.Progressive -> ProgressiveMediaSource.Factory(DataSource.Factory { dataSource(media = true) })
                .setLoadErrorHandlingPolicy(policy).createMediaSource(playable)
        }
    }

    override fun onChildSourceInfoRefreshed(id: Unit, mediaSource: MediaSource, newTimeline: Timeline) {
        childTimeline = newTimeline
        publishTimeline(newTimeline)
    }

    private fun publishTimeline(timeline: Timeline) {
        refreshSourceInfo(object : ForwardingTimeline(timeline) {
            override fun getWindow(index: Int, window: Timeline.Window, projectionUs: Long): Timeline.Window =
                super.getWindow(index, window, projectionUs).also { it.mediaItem = entry }
        })
    }

    override fun maybeThrowSourceInfoRefreshError() {
        failure?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        requireNotNull(child).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) = requireNotNull(child).releasePeriod(mediaPeriod)

    override fun releaseSourceInternal() {
        scope?.cancel()
        scope = null
        super.releaseSourceInternal()
        child = null
        childTimeline = null
        failure = null
    }
}

/** Never pass an HTTP exception containing its DataSpec/URI into app diagnostics or the player's error message. */
@OptIn(UnstableApi::class)
private class SoundCloudStreamDataSource(
    private val upstream: DataSource,
    private val allowedUri: (Uri) -> Boolean,
    private val trace: SoundCloudTraceBuffer.Attempt?,
    private val audioData: Boolean,
) : DataSource by upstream {
    private var sawAudioBytes = false

    override fun open(dataSpec: DataSpec): Long {
        if (!allowedUri(dataSpec.uri)) throw StreamLoadFailure(SoundCloudHttpClass.Other)
        return try {
            val length = upstream.open(dataSpec)
            if (upstream.uri?.let { !allowedUri(it) } == true) throw StreamLoadFailure(SoundCloudHttpClass.Other)
            length
        } catch (error: IOException) {
            throw safe(error)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = try {
        upstream.read(buffer, offset, length).also {
            if (audioData && it > 0 && !sawAudioBytes) {
                sawAudioBytes = true
                trace?.step(Phase.FirstData)
            }
        }
    } catch (error: IOException) {
        throw safe(error)
    }

    override fun close() {
        try {
            upstream.close()
        } catch (error: IOException) {
            throw safe(error)
        }
    }

    private fun safe(error: IOException): StreamLoadFailure {
        val sanitized = error as? StreamLoadFailure ?: StreamLoadFailure(
            soundCloudHttpClass((error as? HttpDataSource.InvalidResponseCodeException)?.responseCode),
        )
        trace?.http(Phase.MediaHttp, sanitized.category)
        return sanitized
    }
}

private class StreamLoadFailure(val category: SoundCloudHttpClass) : IOException("SoundCloud media: ${category.name}")

@OptIn(UnstableApi::class)
private class SoundCloudLoadPolicy : DefaultLoadErrorHandlingPolicy(1) {
    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (info.errorCount > 1) return C.TIME_UNSET
        val http = (info.exception as? StreamLoadFailure)?.category
        if (http != null && http != SoundCloudHttpClass.Network && http != SoundCloudHttpClass.ServerError) {
            return C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(info)
    }
}
