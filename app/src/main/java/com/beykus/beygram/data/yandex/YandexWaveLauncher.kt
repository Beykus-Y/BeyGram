package com.beykus.beygram.data.yandex

import android.content.Context
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.playback.PlaybackRadio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** A prepared request never adopts the account generation that replaced its originating login. */
internal fun bindYandexWaveStartGeneration(current: Long?, expected: Long?): Long? =
    current?.takeIf { expected == null || it == expected }

/** Opens a «Моя волна» for some seeds (the personal wave, or one track) and plays it. */
internal object YandexWaveLauncher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The router of the radio started last; a settings change swaps the upcoming tracks of that radio. */
    @Volatile
    private var active: YandexWaveRouter? = null

    /** The radio of the wave started last: its header caption follows a settings change. */
    @Volatile
    private var activeRadio: PlaybackRadio? = null

    /** A session whose requests run only under [generation], the sign-in the wave started under; the provider checks it under its lock. */
    internal fun openSession(
        provider: YandexMusicProvider,
        generation: Long,
        seeds: List<String>,
        given: Collection<String>,
        origins: Map<String, WaveTrackOrigin> = emptyMap(),
        includeWaveModel: Boolean = false,
    ) = YandexWaveSession(
        seeds = seeds,
        start = { s, queue -> provider.waveStart(generation, s, queue, includeWaveModel) },
        next = { id, queue -> provider.waveNext(generation, id, queue) },
        initialGiven = given,
        initialOrigins = origins,
    )

    /** The settings change started last; an older one that returns later must not replace it. */
    @Volatile
    private var settingsChange = 0

    /**
     * Changes the seeds of the radio that plays: the upcoming tracks are replaced, the playing one keeps playing. The
     * header caption becomes [subtitle], and the saved wave keeps the new seeds. [onDone] gets true once the new tracks
     * are queued; false means nothing was changed for the listener.
     */
    fun changeSeeds(context: Context, seeds: List<String>, subtitle: String, onDone: (Boolean) -> Unit) {
        val router = active
        val radio = activeRadio
        if (router == null || radio == null ||
            PlaybackEngine.activeRadio !== radio || !PlaybackEngine.currentQueueIsEndless()
        ) {
            onDone(false)
            return
        }
        val mine = ++settingsChange
        val app = context.applicationContext
        scope.launch {
            // A newer settings change (or a new radio) supersedes this one; its request may finish later.
            when (val result = router.swap(seeds) { mine == settingsChange }) {
                null -> onDone(false)
                is ProviderResult.Failure -> onDone(false)
                is ProviderResult.Success -> {
                    if (PlaybackEngine.activeRadio !== radio) {
                        onDone(false)
                        return@launch
                    }
                    val fresh = result.value.filter { it.isAvailable }
                    if (fresh.isEmpty()) {
                        onDone(false)
                    } else {
                        ProviderTracks.remember(fresh)
                        PlaybackEngine.replaceYandexUpcoming(app, fresh, radio) { router.more() }
                        radio.subtitle = subtitle
                        YandexWaveResume.settingsChanged(seeds, subtitle)
                        onDone(true)
                    }
                }
            }
        }
    }

    /**
     * Opens a radio session for [seeds] and plays its first batch; the player asks the session for more as the queue
     * runs low, so it never ends. [startTrack], when the session gives it, plays first. [subtitle] is what the player
     * header names as the source. [isCurrent] turns false once a newer selection superseded this start, and then the
     * wave is not played. [onDone] gets the failure, or null, once the first batch is handled.
     */
    fun start(
        context: Context,
        provider: YandexMusicProvider,
        seeds: List<String>,
        subtitle: String,
        startTrack: ProviderTrack?,
        isCurrent: () -> Boolean,
        onDone: (MusicProviderFailure?) -> Unit,
        /** Position of [startTrack] when it is already playing: the wave takes over there and the track is not restarted. */
        keepPositionMs: Long? = null,
        /** Required when the caller prepared its seeds against a specific sign-in. */
        expectedGeneration: Long? = null,
    ) {
        val generation = bindYandexWaveStartGeneration(provider.accountGeneration(), expectedGeneration)
        if (generation == null) {
            onDone(MusicProviderFailure.NotSignedIn)
            return
        }
        val app = context.applicationContext
        scope.launch {
            if (expectedGeneration != null && !isCurrent()) {
                onDone(null)
                return@launch
            }
            // Capture the same pinned generation under the provider lock at waveStart; never recapture here.
            val session = openSession(provider, generation, seeds, emptyList())
            when (val first = session.first()) {
                is ProviderResult.Failure -> onDone(first.failure)
                is ProviderResult.Success -> when {
                    !isCurrent() -> onDone(null)
                    // Signed out, or signed in again, while the first batch loaded: the wave is not played.
                    provider.accountGeneration() != generation -> onDone(MusicProviderFailure.NotSignedIn)
                    first.value.none { it.isAvailable } -> onDone(MusicProviderFailure.NotFound)
                    else -> {
                        // Stable sort: the chosen track moves to the front, the rest keep the service's order.
                        val ordered = startTrack?.let { seed -> first.value.sortedBy { it.trackId != seed.trackId } } ?: first.value
                        // A track that is playing must lead the queue, or the queue would restart it, so it is put first.
                        val leading = if (startTrack != null && keepPositionMs != null && ordered.none { it.trackId == startTrack.trackId }) {
                            listOf(startTrack) + ordered
                        } else {
                            ordered
                        }
                        val radio = PlaybackRadio(
                            title = app.getString(R.string.yandex_wave_title),
                            subtitle = subtitle,
                        )
                        val router = YandexWaveRouter(session) { s, given, origins ->
                            openSession(provider, generation, s, given, origins)
                        }
                        active = router
                        activeRadio = radio
                        ProviderArtwork.playTracks(app, leading, 0, { router.more() }, radio, keepPositionMs, WAVE_LAUNCH)
                        YandexWaveResume.attach(app, generation, { router.current }, radio, seeds, subtitle)
                        // After the queue started, so the tracker sees the radio as the player's queue.
                        YandexWaveFeedback.start(provider, generation, { router.current }, radio)
                        onDone(null)
                    }
                }
            }
        }
    }

    /** The text wave prepared last; a newer prompt, a new radio or a sign-out supersedes it. */
    @Volatile
    private var textJob: Job? = null

    /** The prepared text wave that is waiting for its «Слушать»; cleared when it plays or is dropped. */
    @Volatile
    private var pendingText: PendingTextWave? = null

    /**
     * Opens a Q2V («Люмен») wave for [prompt]: one text seed plus the ordinary radio settings, sent to the existing
     * Rotor session. The answer is only accepted when the service confirms the Q2V seed (or the wave's station id is
     * that seed); a fallback wave is reported as [TextWaveOutcome.Rejected], never as a started wave.
     *
     * [extraSeeds] are the chosen settings seeds (a genre and the like). They travel next to the text seed: the text
     * seed is the one and only prompt, and further topics belong in the same text.
     */
    fun prepareText(
        context: Context,
        provider: YandexMusicProvider,
        prompt: String,
        extraSeeds: List<String>,
        isCurrent: () -> Boolean,
        onDone: (TextWaveOutcome) -> Unit,
    ) {
        val seed = YandexQ2v.seed(prompt)
        if (seed == null) {
            onDone(TextWaveOutcome.Rejected)
            return
        }
        val app = context.applicationContext
        val generation = provider.accountGeneration()
        if (generation == null) {
            onDone(TextWaveOutcome.Failed(MusicProviderFailure.NotSignedIn))
            return
        }
        textJob?.cancel()
        pendingText = null
        val job = scope.launch {
            val session = openSession(
                provider = provider,
                generation = generation,
                seeds = listOf(seed) + extraSeeds,
                given = emptyList(),
                includeWaveModel = true,
            )
            val first = try {
                session.first()
            } catch (_: CancellationException) {
                // Only report it when this request is still the current one: a newer prompt has its own state.
                if (isCurrent()) onDone(TextWaveOutcome.Cancelled)
                return@launch
            }
            if (first is ProviderResult.Failure) {
                onDone(TextWaveOutcome.Failed(first.failure))
                return@launch
            }
            // The answer itself, for the wave name and the accepted seeds; without it nothing can be confirmed.
            val batch = session.firstBatch
            if (batch == null) {
                onDone(TextWaveOutcome.Failed(MusicProviderFailure.ServiceChanged))
                return@launch
            }
            if (!isCurrent()) {
                onDone(TextWaveOutcome.Cancelled)
                return@launch
            }
            // Signed out, or signed in again, while the first batch loaded: the result belongs to nobody.
            if (provider.accountGeneration() != generation) {
                onDone(TextWaveOutcome.Failed(MusicProviderFailure.NotSignedIn))
                return@launch
            }
            val accepted = batch.confirmsSeed(seed)
            if (!accepted) {
                onDone(TextWaveOutcome.Rejected)
                return@launch
            }
            val tracks = batch.tracks.filter { it.isAvailable }
            if (tracks.isEmpty()) {
                onDone(TextWaveOutcome.Failed(MusicProviderFailure.NotFound))
                return@launch
            }
            val name = batch.wave?.name ?: prompt.trim()
            val radio = PlaybackRadio(
                title = app.getString(R.string.yandex_wave_title),
                subtitle = name,
            )
            val router = YandexWaveRouter(session) { s, given, origins ->
                openSession(provider, generation, s, given, origins, includeWaveModel = true)
            }
            val wave = PendingTextWave(
                prompt = prompt.trim(),
                name = name,
                description = batch.wave?.description,
                provider = provider,
                generation = generation,
                seeds = listOf(seed) + extraSeeds,
                router = router,
                radio = radio,
                tracks = tracks,
            )
            pendingText = wave
            onDone(TextWaveOutcome.Ready(wave))
        }
        textJob = job
    }

    /**
     * Starts the prepared text wave: the same queue, resume and feedback path as any other wave. [TextWavePlayOutcome]
     * tells the caller whether it started; a superseded wave leaves the current playback untouched.
     */
    fun playText(context: Context, wave: PendingTextWave, isCurrent: () -> Boolean, onDone: (TextWavePlayOutcome) -> Unit) {
        val app = context.applicationContext
        if (pendingText !== wave) {
            onDone(TextWavePlayOutcome.Superseded)
            return
        }
        if (wave.provider.accountGeneration() != wave.generation) {
            onDone(TextWavePlayOutcome.Failed(MusicProviderFailure.NotSignedIn))
            return
        }
        if (!isCurrent()) {
            onDone(TextWavePlayOutcome.Superseded)
            return
        }
        pendingText = null
        active = wave.router
        activeRadio = wave.radio
        ProviderArtwork.playTracks(app, wave.tracks, 0, { wave.router.more() }, wave.radio, null, WAVE_LAUNCH)
        YandexWaveResume.attach(app, wave.generation, { wave.router.current }, wave.radio, wave.seeds, wave.name)
        YandexWaveFeedback.start(wave.provider, wave.generation, { wave.router.current }, wave.radio)
        onDone(TextWavePlayOutcome.Started)
    }

    /** Drops the prepared text wave that will not be played. */
    fun discardText(wave: PendingTextWave) {
        if (pendingText === wave) pendingText = null
    }
}

/** A text wave the service confirmed and that waits for the listener to start it. */
internal class PendingTextWave internal constructor(
    /** The words the listener typed, trimmed. */
    val prompt: String,
    /** The wave name the service gave, or the prompt when the answer had none. */
    val name: String,
    /** The editorial description the service gave, when present. */
    val description: String?,
    internal val provider: YandexMusicProvider,
    internal val generation: Long,
    internal val seeds: List<String>,
    internal val router: YandexWaveRouter,
    internal val radio: PlaybackRadio,
    internal val tracks: List<ProviderTrack>,
)

/** What came of a text wave request. */
internal sealed interface TextWaveOutcome {
    /** The service confirmed the prompt; [wave] waits for «Слушать». */
    data class Ready(val wave: PendingTextWave) : TextWaveOutcome

    /** The request failed for a reason the UI can explain. */
    data class Failed(val failure: MusicProviderFailure) : TextWaveOutcome

    /** The service did not take the prompt (no Q2V seed accepted); this is not a started wave. */
    data object Rejected : TextWaveOutcome

    /** A newer request or selection superseded this one; nothing is shown and nothing plays. */
    data object Cancelled : TextWaveOutcome
}

/** What came of starting a prepared text wave. */
internal sealed interface TextWavePlayOutcome {
    /** The wave is now the player's queue. */
    data object Started : TextWavePlayOutcome

    /** Playback could not start; the previous queue is untouched. */
    data class Failed(val failure: MusicProviderFailure) : TextWavePlayOutcome

    /** A newer request, radio or sign-in replaced it; nothing changed. */
    data object Superseded : TextWavePlayOutcome
}

/**
 * Where a «Моя волна» started from the landing page is reported from. HYPOTHESIS until a live report confirms it: the value
 * follows the web and desktop clients (`radio-mobile-wave_landing_screen-my_wave-radio-default`). Other seeds use it too.
 */
internal val WAVE_LAUNCH = PlaybackLaunchContext(page = "wave_landing_screen", card = "my_wave", launch = "radio-default", radio = true)
