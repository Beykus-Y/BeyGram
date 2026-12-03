package com.beykus.beygram.playback

import android.content.Context
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.data.yandex.YandexMusicProvider
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the karaoke switch of the current track can say. [available] is the service flag of the current track;
 * [enabled] means its karaoke file is the one playing; [loading] covers the link and the download.
 */
internal data class KaraokeUiState(
    val trackKey: String? = null,
    val available: Boolean = false,
    val enabled: Boolean = false,
    val loading: Boolean = false,
    val failure: MusicProviderFailure? = null,
)

/**
 * Switches the current Yandex track between the original and the service's ready instrumental (`karaoke` special
 * audio) without changing the queue: the row keeps its key, occurrence, position and feedback. The alternate file is
 * downloaded to a separate cache directory and the regular player takes the row over from BG Mix (whose prepared audio
 * no longer matches the file).
 *
 * The service may answer with the original (`nq`) when the account has no karaoke file; that is reported as a failure
 * and the original keeps playing. Nothing here sends plays or Rotor feedback.
 */
internal object KaraokePlayback {
    private const val DIR_NAME = "music-yandex-karaoke"
    private const val MAX_FILES = 3
    private const val DELETE_DELAY_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(KaraokeUiState())
    val state: StateFlow<KaraokeUiState> = _state.asStateFlow()

    /** Karaoke files in use, by player key. Rows keep their alternate file for the lifetime of the process. */
    private val enabled = LinkedHashMap<String, File>()
    private var job: Job? = null
    private var generation: Long? = null
    private var watched: YandexMusicProvider? = null

    init {
        scope.launch {
            PlaybackEngine.state.collect { playback -> refresh(playback) }
        }
    }

    /** Toggles the current track, when the service reports a karaoke file for it. [onFailure] runs on the main thread. */
    fun toggle(context: Context, onFailure: (MusicProviderFailure) -> Unit = {}) {
        val playback = PlaybackEngine.state.value
        val key = playback.item?.key ?: return
        val track = ProviderTracks.byKey(key) ?: return
        if (ProviderSpecialAudio.KARAOKE !in track.specialAudio) return
        if (_state.value.loading) return
        if (enabled.containsKey(key)) {
            job?.cancel()
            job = null
            disable(key)
        } else {
            job?.cancel()
            enable(context.applicationContext, key, track, onFailure)
        }
    }

    /** Drops the karaoke files of an account that is no longer signed in; called from the provider factory. */
    fun watch(provider: YandexMusicProvider) {
        if (watched === provider) return
        watched = provider
        scope.launch {
            var uid: String? = null
            provider.state.collect { state ->
                val next = (state as? MusicProviderState.SignedIn)?.account?.uid
                if (uid != null && uid != next) {
                    job?.cancel()
                    job = null
                    generation = null
                    enabled.clear()
                    _state.value = KaraokeUiState()
                }
                uid = next
            }
        }
    }

    private fun refresh(playback: PlaybackState) {
        val key = playback.item?.key
        val current = _state.value
        // The row changed (or stopped) while its karaoke file was downloading: that download belongs to nothing now.
        if (current.loading && current.trackKey != key) {
            job?.cancel()
            job = null
            generation = null
        }
        val track = key?.let(ProviderTracks::byKey)
        val available = track != null && ProviderSpecialAudio.KARAOKE in track.specialAudio
        val enabledHere = key != null && enabled.containsKey(key)
        if (current.trackKey == key) {
            // A request or a failure of this track owns the state until it finishes or the track changes.
            if (current.loading) return
            if (current.failure != null && !enabledHere) return
        }
        _state.value = KaraokeUiState(trackKey = key, available = available, enabled = enabledHere)
    }

    private fun enable(
        context: Context,
        key: String,
        track: ProviderTrack,
        onFailure: (MusicProviderFailure) -> Unit,
    ) {
        val provider = MusicProviders.yandex(context) as? YandexMusicProvider
        val currentGeneration = provider?.accountGeneration()
        if (provider == null || currentGeneration == null) {
            fail(key, MusicProviderFailure.NotSignedIn, onFailure)
            return
        }
        generation = currentGeneration
        _state.value = KaraokeUiState(trackKey = key, available = true, loading = true)
        job = scope.launch {
            val result = withContext(Dispatchers.IO) {
                provider.specialAudio(track.trackId, ProviderSpecialAudio.KARAOKE)
            }
            if (generation != currentGeneration) return@launch
            if (provider.accountGeneration() != currentGeneration) {
                fail(key, MusicProviderFailure.NotSignedIn, onFailure)
                return@launch
            }
            val audio = when (result) {
                is ProviderResult.Failure -> {
                    fail(key, result.failure, onFailure)
                    return@launch
                }
                is ProviderResult.Success -> result.value
            }
            val file = try {
                withContext(Dispatchers.IO) { download(context, audio.url, audio.codec) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(key, MusicProviderFailure.Unavailable, onFailure)
                return@launch
            }
            // The controller owns the copy from here, not the provider download bookkeeping.
            YandexAudioDownloader.reserved.remove(file.absolutePath)
            // The queue may have moved on while the file downloaded: its copy belongs to no row then.
            if (PlaybackEngine.state.value.item?.key != key) {
                file.delete()
                if (_state.value.trackKey == key) _state.value = KaraokeUiState()
                return@launch
            }
            val now = PlaybackEngine.state.value
            if (PlaybackEngine.replaceCurrentSource(file.absolutePath, now.positionMs, now.intentPlaying || now.playing)) {
                enabled[key] = file
                prune(context)
                _state.value = KaraokeUiState(trackKey = key, available = true, enabled = true)
            } else {
                file.delete()
                fail(key, MusicProviderFailure.ServiceChanged, onFailure)
            }
        }
    }

    private fun disable(key: String) {
        val now = PlaybackEngine.state.value
        if (now.item?.key == key) {
            PlaybackEngine.replaceCurrentSource("", now.positionMs, now.intentPlaying || now.playing)
        }
        val file = enabled.remove(key)
        if (file != null) {
            // The player may still hold the old source for a moment; remove the copy after it lets go.
            scope.launch {
                delay(DELETE_DELAY_MS)
                if (PlaybackEngine.state.value.item?.path != file.absolutePath) file.delete()
            }
        }
        _state.value = KaraokeUiState(trackKey = key, available = true, enabled = false)
    }

    private fun fail(key: String, failure: MusicProviderFailure, onFailure: (MusicProviderFailure) -> Unit) {
        generation = null
        if (PlaybackEngine.state.value.item?.key != key) return
        _state.value = KaraokeUiState(trackKey = key, available = true, failure = failure)
        onFailure(failure)
    }

    /** Downloads the alternate file into the karaoke directory; the link expires, so it is not reused. */
    private suspend fun download(context: Context, url: String, codec: String): File {
        val dir = File(context.cacheDir, DIR_NAME)
        dir.mkdirs()
        val job = currentCoroutineContext()[Job]
        return YandexAudioDownloader.download(YandexAudioLink(url, codec), dir, cancelJob = job)
    }

    /** Keeps the files of the toggled rows and the newest few of the rest; the directory never grows without bound. */
    private fun prune(context: Context) {
        val dir = File(context.cacheDir, DIR_NAME)
        val keep = enabled.values.mapTo(HashSet()) { it.absolutePath }
        val currentPath = PlaybackEngine.state.value.item?.path
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var extra = (MAX_FILES - keep.size).coerceAtLeast(0)
        files.forEach { file ->
            if (file.absolutePath in keep || file.absolutePath == currentPath) return@forEach
            if (extra > 0) {
                extra -= 1
            } else {
                file.delete()
            }
        }
    }
}