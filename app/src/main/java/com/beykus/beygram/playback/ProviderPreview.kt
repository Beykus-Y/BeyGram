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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the short preview player is doing. Only one preview is active at a time. */
internal sealed interface ProviderPreviewState {
    data object Idle : ProviderPreviewState

    data class Loading(val track: ProviderTrack) : ProviderPreviewState

    data class Playing(val track: ProviderTrack, val durationMs: Long) : ProviderPreviewState

    data class Failed(val track: ProviderTrack, val failure: MusicProviderFailure) : ProviderPreviewState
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

    /** The queue item the preview paused and whether the user had it playing (not merely buffering). */
    private var pausedKey: String? = null
    private var pausedWasPlaying = false

    /** The sign-in the current preview belongs to; a different generation stops it. */
    private var generation: Long? = null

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
        val hadActive = player != null || load != null
        cancelActive(resume = !hadActive)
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
        generation = current
        _state.value = ProviderPreviewState.Loading(track)
        if (pausedKey == null) pauseMainPlayback()
        load = scope.launch {
            val result = withContext(Dispatchers.IO) {
                provider.specialAudio(track.trackId, ProviderSpecialAudio.SMART_PREVIEW)
            }
            // A newer preview, a stop or a sign-in change wins over this answer.
            if (generation != current || (_state.value as? ProviderPreviewState.Loading)?.track?.trackId != track.trackId) {
                return@launch
            }
            if (provider.accountGeneration() != current) {
                stop()
                return@launch
            }
            when (result) {
                is ProviderResult.Failure -> fail(track, result.failure)
                is ProviderResult.Success -> play(app, track, result.value.url)
            }
        }
    }

    /** Stops the preview and, when it paused the main player, continues the same queue item at the same place. */
    fun stop(resume: Boolean = true) {
        val hadSomething = player != null || _state.value !is ProviderPreviewState.Idle
        _state.value = ProviderPreviewState.Idle
        cancelActive(resume = hadSomething && resume)
    }

    /** Stops the preview when the account changes or signs out; called once per process from the provider factory. */
    fun watch(provider: YandexMusicProvider) {
        if (watched === provider) return
        watched = provider
        scope.launch {
            var uid: String? = null
            provider.state.collect { state ->
                val next = (state as? MusicProviderState.SignedIn)?.account?.uid
                if (uid != null && uid != next) {
                    // The queue may belong to the account that just left: never resume it on its behalf.
                    pausedKey = null
                    pausedWasPlaying = false
                    _state.value = ProviderPreviewState.Idle
                    cancelActive(resume = false)
                }
                uid = next
            }
        }
    }

    /** Stops the main player for the preview. A password-style pause: intentPlaying goes to false and comes back on stop. */
    private fun pauseMainPlayback() {
        val playback = PlaybackEngine.state.value
        pausedKey = playback.item?.key
        pausedWasPlaying = playback.playing || playback.intentPlaying
        if (pausedWasPlaying) PlaybackEngine.pause()
    }

    private fun resumeMainPlayback() {
        val key = pausedKey
        val wasPlaying = pausedWasPlaying
        pausedKey = null
        pausedWasPlaying = false
        if (!wasPlaying || key == null) return
        val state = PlaybackEngine.state.value
        // Only the same, still paused queue item is continued: anything the user did meanwhile wins.
        if (state.item?.key != key || state.intentPlaying) return
        if (state.bgMixActive) PlaybackEngine.togglePlayPause() else PlaybackEngine.resume(key) {}
    }

    private fun play(context: Context, track: ProviderTrack, url: String) {
        val manager = context.getSystemService(AudioManager::class.java)
        audioManager = manager
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(MEDIA_ATTRIBUTES)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                ) {
                    stop()
                }
            }
            .build()
        if (manager?.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            fail(track, MusicProviderFailure.Unavailable)
            return
        }
        focus = request
        val created = MediaPlayer()
        player = created
        created.setAudioAttributes(MEDIA_ATTRIBUTES)
        created.setOnPreparedListener { media ->
            if (player !== media) return@setOnPreparedListener
            _positionMs.value = 0L
            _state.value = ProviderPreviewState.Playing(track, media.duration.coerceAtLeast(0).toLong())
            media.start()
            startTicker(media, media.duration.coerceAtLeast(0).toLong())
        }
        created.setOnCompletionListener { media ->
            if (player === media) stop()
        }
        created.setOnErrorListener { media, _, _ ->
            if (player === media) fail(track, MusicProviderFailure.Unavailable)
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
    private fun cancelActive(resume: Boolean) {
        load?.cancel()
        load = null
        ticker?.cancel()
        ticker = null
        _positionMs.value = 0L
        releasePlayer()
        abandonFocus()
        generation = null
        if (resume) resumeMainPlayback()
    }

    /** Follows the decoder position for the small bar; the preview itself is controlled by MediaPlayer. */
    private fun startTicker(media: MediaPlayer, durationMs: Long) {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                if (player !== media) break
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
        // A full track started while the preview plays (the user's own tap or the system controls) wins: the preview
        // stops without resuming anything, because the main player is already the sound the user asked for.
        scope.launch {
            PlaybackEngine.state.collect { playback ->
                if (_state.value is ProviderPreviewState.Playing && playback.playing) {
                    pausedKey = null
                    pausedWasPlaying = false
                    _state.value = ProviderPreviewState.Idle
                    cancelActive(resume = false)
                }
            }
        }
    }
}