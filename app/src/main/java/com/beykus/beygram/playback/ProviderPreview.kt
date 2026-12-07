package com.beykus.beygram.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.widget.Toast
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.yandex.YandexMusicProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Identifies one attempt, including separate previews of the same track. */
internal class PreviewRequestToken

/** What the short preview player is doing. Only one preview is active at a time. */
internal sealed interface ProviderPreviewState {
    data object Idle : ProviderPreviewState

    sealed interface Active : ProviderPreviewState {
        val track: ProviderTrack
        val token: PreviewRequestToken
    }

    data class Loading(override val track: ProviderTrack, override val token: PreviewRequestToken) : Active

    data class Playing(
        override val track: ProviderTrack,
        val durationMs: Long,
        override val token: PreviewRequestToken,
    ) : Active

    data class Failed(val track: ProviderTrack, val failure: MusicProviderFailure) : ProviderPreviewState
}

/** A rendered strip can outlive its request until Compose observes completion or a replacement. */
internal fun ProviderPreviewState.trackForBarAction(token: PreviewRequestToken, requiresPlaying: Boolean): ProviderTrack? {
    val active = this as? ProviderPreviewState.Active ?: return null
    if (active.token !== token || (requiresPlaying && active !is ProviderPreviewState.Playing)) return null
    return active.track
}

/**
 * Plays the service's short preview of a track (the `smart_preview` special resource) outside the queue: the main
 * player is paused while it plays and resumed afterwards, so the queue, its position and its history do not change.
 * Nothing here sends plays or Rotor feedback.
 *
 * The preview file is a complete short mix of its own, so it is streamed from the short-lived signed link and never
 * cached or reused. A second preview, a sign-out or a new track in the main player stops it.
 */
internal object ProviderPreview {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<ProviderPreviewState>(ProviderPreviewState.Idle)
    val state: StateFlow<ProviderPreviewState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)

    /** Position of the preview currently heard, in milliseconds; 0 when nothing plays. */
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private var player: MediaPlayer? = null
    private var load: Job? = null
    private var ticker: Job? = null
    private var focus: AudioFocusRequest? = null
    private var audioManager: AudioManager? = null

    private data class Request(
        val provider: YandexMusicProvider,
        val owner: ProviderPreviewOwner,
        val token: PreviewRequestToken = PreviewRequestToken(),
    )
    private data class PausedMain(val request: Request, val wasPlaying: Boolean)

    private var activeRequest: Request? = null
    private var pausedMain: PausedMain? = null

    private var watched: YandexMusicProvider? = null
    private var appContext: Context? = null

    fun toggle(context: Context, track: ProviderTrack) {
        val active = when (val state = _state.value) {
            is ProviderPreviewState.Playing -> state.track
            is ProviderPreviewState.Loading -> state.track
            else -> null
        }
        if (active?.trackId == track.trackId) stop() else start(context, track)
    }

    fun start(context: Context, track: ProviderTrack) {
        val keepPause = activeRequest?.let { ownsPlayback(it) } == true
        cancelActive(resume = false, keepPause = keepPause)
        val app = context.applicationContext
        appContext = app
        if (!track.isAvailable || ProviderSpecialAudio.SMART_PREVIEW !in track.specialAudio) {
            fail(track, MusicProviderFailure.NotFound)
            return
        }
        val provider = (MusicProviders.yandex(app) as? YandexMusicProvider) ?: run {
            fail(track, MusicProviderFailure.Unavailable)
            return
        }
        val current = provider.accountGeneration() ?: run {
            fail(track, MusicProviderFailure.NotSignedIn)
            return
        }
        val request = Request(provider, ProviderPreviewOwner(playbackOwner(), current))
        if (pausedMain == null) {
            val playback = PlaybackEngine.state.value
            val wasPlaying = playback.playing || playback.intentPlaying
            pausedMain = PausedMain(request, wasPlaying)
            if (wasPlaying) PlaybackEngine.pause()
        }
        activeRequest = request
        _state.value = ProviderPreviewState.Loading(track, request.token)
        load = scope.launch {
            val result = withContext(Dispatchers.IO) {
                provider.specialAudio(track.trackId, ProviderSpecialAudio.SMART_PREVIEW)
            }
            if (!acceptCallback(request)) return@launch
            when (result) {
                is ProviderResult.Failure -> fail(track, result.failure)
                is ProviderResult.Success -> play(app, track, result.value.url, request)
            }
        }
    }

    /** Stops the preview and, if its original queue item still belongs to it, restores playback intent. */
    fun stop(resume: Boolean = true) {
        _state.value = ProviderPreviewState.Idle
        cancelActive(resume = resume)
    }

    fun stopFromBar(token: PreviewRequestToken) {
        if (barActionTrack(token, requiresPlaying = false) != null) stop()
    }

    fun playFullFromBar(token: PreviewRequestToken, play: (ProviderTrack) -> Unit) {
        val track = barActionTrack(token, requiresPlaying = true) ?: return
        stop(resume = false)
        play(track)
    }

    private fun barActionTrack(token: PreviewRequestToken, requiresPlaying: Boolean): ProviderTrack? {
        val track = _state.value.trackForBarAction(token, requiresPlaying) ?: return null
        val request = activeRequest ?: return null
        return track.takeIf { request.token === token && acceptCallback(request) }
    }

    /** A sign-out or a new provider login must not resume a queue paused by a previous preview. */
    fun watch(provider: YandexMusicProvider) {
        if (watched === provider) return
        watched = provider
        scope.launch {
            provider.state.collect {
                val request = activeRequest
                if (request != null && request.provider === provider && !ownsPlayback(request)) stop(resume = false)
            }
        }
    }

    private fun playbackOwner(state: PlaybackState = PlaybackEngine.state.value): PreviewPlaybackOwner =
        PreviewPlaybackOwner.from(state, PlaybackEngine.currentAccountId, PlaybackEngine.manualSkips.value)

    private fun ownsPlayback(request: Request, state: PlaybackState = PlaybackEngine.state.value): Boolean =
        request.owner.matches(playbackOwner(state), request.provider.accountGeneration())

    private fun acceptCallback(request: Request): Boolean {
        if (activeRequest !== request) return false
        if (ownsPlayback(request)) return true
        stop(resume = false)
        return false
    }

    private fun resumeMainPlayback(paused: PausedMain) {
        val state = PlaybackEngine.state.value
        if (!paused.wasPlaying || state.intentPlaying || state.playing || !ownsPlayback(paused.request, state)) return
        val key = state.item?.key ?: return
        if (state.bgMixActive) PlaybackEngine.togglePlayPause() else PlaybackEngine.resume(key) {}
    }

    private fun play(context: Context, track: ProviderTrack, url: String, preview: Request) {
        val manager = context.getSystemService(AudioManager::class.java)
        audioManager = manager
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(MEDIA_ATTRIBUTES)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                ) {
                    if (acceptCallback(preview)) stop()
                }
            }
            .build()
        if (manager?.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            fail(track, MusicProviderFailure.Unavailable)
            return
        }
        focus = request
        if (!acceptCallback(preview)) {
            abandonFocus()
            return
        }
        val created = MediaPlayer()
        player = created
        created.setAudioAttributes(MEDIA_ATTRIBUTES)
        created.setOnPreparedListener { media ->
            if (player !== media || !acceptCallback(preview)) return@setOnPreparedListener
            _positionMs.value = 0L
            _state.value = ProviderPreviewState.Playing(track, media.duration.coerceAtLeast(0).toLong(), preview.token)
            media.start()
            startTicker(media, media.duration.coerceAtLeast(0).toLong(), preview)
        }
        created.setOnCompletionListener { media ->
            if (player === media && acceptCallback(preview)) stop()
        }
        created.setOnErrorListener { media, _, _ ->
            if (player === media && acceptCallback(preview)) fail(track, MusicProviderFailure.Unavailable)
            true
        }
        try {
            created.setDataSource(url)
            created.prepareAsync()
        } catch (e: Exception) {
            fail(track, MusicProviderFailure.Unavailable)
        }
    }

    private fun fail(track: ProviderTrack, failure: MusicProviderFailure) {
        _state.value = ProviderPreviewState.Failed(track, failure)
        cancelActive(resume = true)
        appContext?.let { Toast.makeText(it, R.string.music_provider_preview_failed, Toast.LENGTH_SHORT).show() }
    }

    /** Releases everything a playing or loading preview owns. With [resume] the paused main player continues. */
    private fun cancelActive(resume: Boolean, keepPause: Boolean = false) {
        val paused = pausedMain
        if (!keepPause) pausedMain = null
        activeRequest = null
        load?.cancel()
        load = null
        ticker?.cancel()
        ticker = null
        _positionMs.value = 0L
        releasePlayer()
        abandonFocus()
        if (resume && paused != null) resumeMainPlayback(paused)
    }

    /** Follows the decoder position for the small bar; the preview itself is controlled by MediaPlayer. */
    private fun startTicker(media: MediaPlayer, durationMs: Long, preview: Request) {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                if (player !== media || !acceptCallback(preview)) break
                val position = runCatching { media.currentPosition.toLong() }.getOrDefault(0L)
                _positionMs.value = position.coerceIn(0L, durationMs.coerceAtLeast(0L))
                kotlinx.coroutines.delay(200L)
            }
        }
    }

    private fun releasePlayer() {
        val current = player ?: return
        player = null
        runCatching { current.setOnPreparedListener(null) }
        runCatching { current.setOnCompletionListener(null) }
        runCatching { current.setOnErrorListener(null) }
        runCatching { if (current.isPlaying) current.stop() }
        runCatching { current.reset() }
        runCatching { current.release() }
    }

    private fun abandonFocus() {
        val request = focus ?: return
        focus = null
        runCatching { audioManager?.abandonAudioFocusRequest(request) }
    }

    private val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    init {
        // Next advances the manual-skip counter before the queue index changes. It wins even if the new row is paused.
        scope.launch {
            combine(PlaybackEngine.state, PlaybackEngine.manualSkips) { _, _ -> Unit }.collect {
                val request = activeRequest ?: return@collect
                val playback = PlaybackEngine.state.value
                if (!ownsPlayback(request, playback) || playback.playing || playback.intentPlaying) {
                    stop(resume = false)
                }
            }
        }
    }
}
