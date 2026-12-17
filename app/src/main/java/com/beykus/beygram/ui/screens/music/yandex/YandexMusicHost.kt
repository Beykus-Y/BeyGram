package com.beykus.beygram.ui.screens.music.yandex

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Tune
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import com.beykus.beygram.playback.PlaybackEngine
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicAcousticStage
import com.beykus.beygram.ui.screens.music.MusicCompactAlbumCard
import com.beykus.beygram.ui.screens.music.MusicEditorialSectionHeader
import com.beykus.beygram.ui.screens.music.MusicFeaturedLikedCard
import com.beykus.beygram.ui.screens.music.MusicInlineFilterBar
import com.beykus.beygram.ui.screens.music.MusicShelfCoverCard
import com.beykus.beygram.ui.screens.music.compactAlbumColumns
import com.beykus.beygram.ui.screens.playback.BgRhythmSignal
import com.beykus.beygram.ui.screens.playback.rememberBgRhythmSignal
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.updateChannelFor
import com.beykus.beygram.data.yandex.PendingTextWave
import com.beykus.beygram.data.yandex.TextWaveOutcome
import com.beykus.beygram.data.yandex.TextWavePlayOutcome
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexSearchSections
import com.beykus.beygram.data.yandex.YandexTrackSearchBrowse
import com.beykus.beygram.data.yandex.YandexTrackSearchOwner
import com.beykus.beygram.data.yandex.YandexAccountIdentity
import com.beykus.beygram.data.yandex.YandexWave
import com.beykus.beygram.data.yandex.YandexWaveCatalog
import com.beykus.beygram.data.yandex.YandexWaveSettings
import com.beykus.beygram.data.yandex.seedsFor
import com.beykus.beygram.data.yandex.YandexWaveSettingsStore
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.data.yandex.YandexWaveFeedback
import com.beykus.beygram.data.yandex.YandexWaveResume
import com.beykus.beygram.ui.components.SearchField
import com.beykus.beygram.ui.components.beyGramPalette
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.IconButton
import com.beykus.beygram.ui.screens.music.LocalOpenProviderAlbum
import com.beykus.beygram.ui.screens.music.LocalOpenProviderArtist
import com.beykus.beygram.ui.screens.music.LocalOpenProviderPlaylist
import com.beykus.beygram.ui.screens.music.MusicSearchMessage
import com.beykus.beygram.ui.screens.music.MusicSearchSection
import com.beykus.beygram.ui.screens.music.MusicSearchSkeletonRows
import com.beykus.beygram.ui.screens.music.ProviderTrackMenuItems
import com.beykus.beygram.ui.screens.music.MusicCardColumn
import com.beykus.beygram.ui.screens.music.MusicQuickTile
import com.beykus.beygram.ui.screens.music.MusicCoverCard
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicGroupHeading
import com.beykus.beygram.ui.screens.music.MusicLoadingSkeleton
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.ProviderMusicHost
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.musicCard
import com.beykus.beygram.ui.screens.music.musicGridRows
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import com.beykus.beygram.ui.screens.playback.LocalPlaybackRepositorySource
import com.beykus.beygram.ui.screens.playback.PendingProviderLinkShare
import com.beykus.beygram.ui.screens.playback.ShareProviderLinkDialog
import com.beykus.beygram.ui.screens.playback.providerTrackSharePayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val WaveCardHeight = 168.dp

/**
 * Yandex Music in the music screens: its tab (likes, playlists, albums) and search results in both release channels.
 */
class YandexMusicHost : ProviderMusicHost {
    /** Requests run here, not in the composition, so a lazy item leaving the screen does not cancel or drop them. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var searchJob: Job? = null
    private var searchText by mutableStateOf("")
    private var searchTracks by mutableStateOf<List<ProviderTrack>?>(null)
    private var searchFailure by mutableStateOf<MusicProviderFailure?>(null)
    private var searchLoading by mutableStateOf(false)
    /** DEV only: artists, albums and playlists for the query. Null while loading or when the channel is not DEV. */
    private var searchSections by mutableStateOf<YandexSearchSections?>(null)
    private var searchSectionsFailed by mutableStateOf(false)

    /** Starts a search for [text] unless the same one is already running or finished. */
    private var searchUid: String? = null

    private fun ensureSearch(provider: MusicProvider, text: String, uid: String, withSections: Boolean) {
        if (uid == searchUid && text == searchText && (searchLoading || searchTracks != null || searchFailure != null)) return
        searchJob?.cancel()
        searchUid = uid
        searchText = text
        searchTracks = null
        searchFailure = null
        searchSections = null
        searchSectionsFailed = false
        searchLoading = text.isNotEmpty()
        if (text.isEmpty()) return
        searchJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val yandex = provider as? YandexMusicProvider
            if (withSections && yandex != null) {
                // DEV: one `type=all` request gives the tracks and the sections together.
                when (val result = withContext(Dispatchers.IO) { yandex.searchAll(text, SEARCH_TRACK_LIMIT, SEARCH_SECTION_LIMIT) }) {
                    is ProviderResult.Success -> {
                        searchTracks = result.value.tracks
                        searchSections = result.value.sections
                    }
                    is ProviderResult.Failure -> {
                        searchFailure = result.failure
                        searchSectionsFailed = true
                    }
                }
            } else {
                when (val result = withContext(Dispatchers.IO) { provider.search(text) }) {
                    is ProviderResult.Success -> searchTracks = result.value
                    is ProviderResult.Failure -> searchFailure = result.failure
                }
            }
            searchLoading = false
        }
    }

    private fun clearSearch() {
        searchJob?.cancel()
        searchText = ""
        searchTracks = null
        searchFailure = null
        searchSections = null
        searchSectionsFailed = false
        searchLoading = false
    }

    // Library ------------------------------------------------------------------------------------------------------

    private var appContext: Context? = null
    private var libraryProvider: MusicProvider? = null
    private var libraryJob: Job? = null
    private var libraryUid: String? = null
    private var library by mutableStateOf<YandexLibrarySnapshot?>(null)
    /** True while the service is asked; the snapshot, if any, stays on screen meanwhile. */
    private var libraryLoading by mutableStateOf(false)
    private var libraryFailure by mutableStateOf<MusicProviderFailure?>(null)

    /**
     * Counts playback starts from this source. A collection still loading when another row starts playing must not
     * start later and replace that choice.
     */
    private var selectionGeneration = 0L

    /** Shows the stored snapshot of [uid] at once and asks the service when it is old or [force] is set. */
    private fun ensureLibrary(context: Context, provider: MusicProvider, uid: String, force: Boolean) {
        val sameAccount = libraryUid == uid
        if (sameAccount && libraryLoading) return
        if (!sameAccount) {
            libraryJob?.cancel()
            libraryUid = uid
            library = null
            libraryFailure = null
        }
        val known = library
        if (sameAccount && !force && known != null && !isStale(known)) return
        libraryLoading = true
        libraryJob = scope.launch {
            val stored = if (known == null) withContext(Dispatchers.IO) { YandexLibrarySnapshots.read(context, uid) } else known
            if (stored != null && libraryUid == uid) {
                library = stored
                ProviderTracks.rememberLikedIds(stored.likedIds)
            }
            if (stored != null && !force && !isStale(stored)) {
                libraryLoading = false
                return@launch
            }
            val fresh = withContext(Dispatchers.IO) { loadLibrary(provider, uid) }
            if (libraryUid != uid) return@launch
            when (fresh) {
                is ProviderResult.Success -> {
                    library = fresh.value
                    ProviderTracks.rememberLikedIds(fresh.value.likedIds)
                    libraryFailure = null
                    // Not after a sign-out during the request: the snapshot of a signed-out account is not kept.
                    val stillSignedIn = (provider.state.value as? MusicProviderState.SignedIn)?.account?.uid == uid
                    if (stillSignedIn) withContext(Dispatchers.IO) { YandexLibrarySnapshots.write(context, fresh.value) }
                }
                is ProviderResult.Failure -> libraryFailure = fresh.failure
            }
            libraryLoading = false
        }
    }

    /** One pass over the service: ids of the likes, the first liked tracks, playlists and albums. */
    private suspend fun loadLibrary(provider: MusicProvider, uid: String): ProviderResult<YandexLibrarySnapshot> {
        val ids = when (val result = provider.likedTrackIds()) {
            is ProviderResult.Failure -> return result
            is ProviderResult.Success -> result.value
        }
        val preview = when (val result = provider.tracks(ids.take(LIBRARY_PREVIEW_ROWS))) {
            is ProviderResult.Failure -> return result
            is ProviderResult.Success -> result.value.map { it.copy(liked = true) }
        }
        val own = when (val result = provider.playlists()) {
            is ProviderResult.Failure -> return result
            is ProviderResult.Success -> result.value
        }
        // Liked playlists and albums are extra: a refusal of either keeps the rest of the tab.
        val followed = (provider.likedPlaylists() as? ProviderResult.Success)?.value.orEmpty()
        val albums = (provider.likedAlbums() as? ProviderResult.Success)?.value.orEmpty()
        val playlists = (own + followed).distinctBy { "${it.ownerUid}:${it.kind}" }
        return ProviderResult.Success(
            YandexLibrarySnapshot(uid, System.currentTimeMillis(), ids, preview, playlists, albums)
        )
    }

    private fun isStale(snapshot: YandexLibrarySnapshot): Boolean =
        System.currentTimeMillis() - snapshot.savedAt > LIBRARY_MAX_AGE_MS

    private fun clearLibrary(context: Context?) {
        libraryJob?.cancel()
        libraryUid = null
        library = null
        libraryFailure = null
        libraryLoading = false
        if (context != null) scope.launch(Dispatchers.IO) { YandexLibrarySnapshots.clear(context) }
    }

    /** Plays tracks that must be loaded first, unless another selection was made while they loaded. */
    private fun playLoaded(
        load: suspend () -> ProviderResult<List<ProviderTrack>>,
        onPlay: (List<ProviderTrack>, Int) -> Unit,
        startTrackId: String? = null
    ) {
        val mine = ++selectionGeneration
        scope.launch {
            when (val tracks = withContext(Dispatchers.IO) { load() }) {
                is ProviderResult.Success -> if (tracks.value.isNotEmpty() && mine == selectionGeneration) {
                    val start = tracks.value.indexOfFirst { it.trackId == startTrackId }.coerceAtLeast(0)
                    onPlay(tracks.value, start)
                }
                is ProviderResult.Failure -> libraryFailure = tracks.failure
            }
        }
    }

    private var waveStarting by mutableStateOf(false)
    /** The «Моя волна» settings of the signed-in account; read on sign-in, saved on «Слушать». */
    private var waveSettings by mutableStateOf(YandexWaveSettings.DEFAULTS)
    private var waveSettingsOpen by mutableStateOf(false)
    /** The «Волна по описанию» request of the sheet: idle, loading, ready or failed. */
    private var textWaveState by mutableStateOf<TextWaveUiState>(TextWaveUiState.Idle)
    /** Whether the full Lumen composer is open. */
    private var textWaveSheetOpen by mutableStateOf(false)
    /** The words last typed in the composer, kept when the sheet closes so reopening does not lose them. */
    private var textWavePrompt by mutableStateOf("")
    /** The confirmed text wave behind [TextWaveUiState.Ready]: it starts only on «Слушать». */
    private var pendingTextWave by mutableStateOf<PendingTextWave?>(null)
    /** The cached server groups of the account, shown on DEV only; cleared with the account. Session-only, not saved. */
    private var serverCatalog by mutableStateOf<YandexWaveCatalog?>(null)
    /** Chosen server values (group id to value id) and the seeds they add; not saved yet. */
    private var serverChoice by mutableStateOf<Map<String, String>>(emptyMap())
    private var waveServerSeeds by mutableStateOf<List<String>>(emptyList())
    private var waveFailure by mutableStateOf<MusicProviderFailure?>(null)

    private var createPlaylistOpen by mutableStateOf(false)
    private var collectionFilterOpen by mutableStateOf(false)
    private var collectionFilter by mutableStateOf("")

    /**
     * Starts «Моя волна»: opens a radio session and plays its first batch; the player asks the session for more tracks
     * as the queue runs low, so it never ends. A selection made while the session opens wins over the wave.
     */
    private fun startWave(context: Context, provider: MusicProvider) {
        val yandex = provider as? YandexMusicProvider ?: return
        if (waveStarting) return
        val mine = ++selectionGeneration
        pendingTextWave?.let { YandexWaveLauncher.discardText(it) }
        pendingTextWave = null
        textWaveState = TextWaveUiState.Idle
        textWaveSheetOpen = false
        waveStarting = true
        waveFailure = null
        val covered = serverCatalog?.groups?.map { it.id }.orEmpty().toSet()
        val effectiveStatic = waveSettings.copy(
            activity = if ("contexts" in covered || "activity" in covered) YandexWaveSettings.Activity.NONE else waveSettings.activity,
            mood = if ("moodEnergy" in covered || "mood" in covered) YandexWaveSettings.Mood.DEFAULT else waveSettings.mood,
            character = if ("diversity" in covered || "character" in covered) YandexWave.Diversity.DEFAULT else waveSettings.character,
            language = if ("language" in covered) YandexWaveSettings.Language.DEFAULT else waveSettings.language,
        )
        YandexWaveLauncher.start(
            context = context,
            provider = yandex,
            seeds = effectiveStatic.seeds(YandexWave.MY_WAVE_SEED) + waveServerSeeds,
            subtitle = context.getString(R.string.yandex_wave_source_personal),
            startTrack = null,
            isCurrent = { mine == selectionGeneration },
            onDone = { failure ->
                waveStarting = false
                waveFailure = failure
            },
        )
    }

    /**
     * Requests a Q2V wave for [prompt]. One request per tap; a newer selection (another prompt, an ordinary wave or a
     * track) supersedes it, and a sign-out is caught by the provider generation.
     */
    private fun createTextWave(context: Context, provider: MusicProvider, prompt: String) {
        val yandex = provider as? YandexMusicProvider ?: return
        if (prompt.isBlank()) return
        val mine = ++selectionGeneration
        pendingTextWave?.let { YandexWaveLauncher.discardText(it) }
        pendingTextWave = null
        textWaveState = TextWaveUiState.Loading
        textWaveSheetOpen = true
        textWavePrompt = prompt
        waveFailure = null
        val extra = serverCatalog?.seedsFor(serverChoice).orEmpty()
        YandexWaveLauncher.prepareText(
            context = context,
            provider = yandex,
            prompt = prompt,
            extraSeeds = extra,
            isCurrent = { mine == selectionGeneration },
        ) { outcome ->
            textWaveState = when (outcome) {
                is TextWaveOutcome.Ready -> {
                    pendingTextWave = outcome.wave
                    TextWaveUiState.Ready(outcome.wave.prompt, outcome.wave.name, outcome.wave.description)
                }
                is TextWaveOutcome.Failed -> TextWaveUiState.Failed(prompt, waveFailureText(outcome.failure))
                TextWaveOutcome.Rejected -> TextWaveUiState.Failed(prompt, R.string.yandex_text_wave_rejected)
                TextWaveOutcome.Cancelled -> TextWaveUiState.Idle
            }
        }
    }

    /** Starts the prepared text wave; on success the sheet closes and the player shows the server's wave name. */
    private fun playTextWave(context: Context) {
        val wave = pendingTextWave ?: return
        val mine = selectionGeneration
        YandexWaveLauncher.playText(
            context = context,
            wave = wave,
            isCurrent = { mine == selectionGeneration },
        ) { outcome ->
            when (outcome) {
                TextWavePlayOutcome.Started -> {
                    pendingTextWave = null
                    textWaveState = TextWaveUiState.Idle
                    textWaveSheetOpen = false
                    waveSettingsOpen = false
                    waveFailure = null
                }
                is TextWavePlayOutcome.Failed ->
                    textWaveState = TextWaveUiState.Failed(wave.prompt, waveFailureText(outcome.failure))
                TextWavePlayOutcome.Superseded -> {
                    pendingTextWave = null
                    textWaveState = TextWaveUiState.Idle
                }
            }
        }
    }

    /** A direct selection: it supersedes any collection still loading. */
    private fun startPlayback(tracks: List<ProviderTrack>, index: Int, onPlay: (List<ProviderTrack>, Int) -> Unit) {
        selectionGeneration++
        onPlay(tracks, index)
    }

    /** Plays the whole liked list from [startTrackId], or from the top. */
    private fun playLiked(
        provider: MusicProvider,
        ids: List<String>,
        onPlay: (List<ProviderTrack>, Int) -> Unit,
        startTrackId: String? = null
    ) = playLoaded({ provider.tracks(ids) }, onPlay, startTrackId)

    private fun playPlaylist(provider: MusicProvider, playlist: ProviderPlaylist, onPlay: (List<ProviderTrack>, Int) -> Unit) =
        playLoaded({ provider.playlistTracks(playlist.kind, playlist.ownerUid.takeIf { !playlist.isOwn }) }, onPlay)

    private fun playAlbum(provider: MusicProvider, album: ProviderAlbum, onPlay: (List<ProviderTrack>, Int) -> Unit) =
        playLoaded({
            when (val result = provider.album(album.id)) {
                is ProviderResult.Success -> ProviderResult.Success(result.value.tracks)
                is ProviderResult.Failure -> result
            }
        }, onPlay)

    override fun isAvailable(context: Context): Boolean = MusicProviders.yandex(context) != null

    @Composable
    override fun tabLabel(): String = stringResource(R.string.yandex_tab_label)

    @Composable
    override fun isRefreshing(): Boolean = libraryLoading && library != null

    override fun refresh() {
        val context = appContext ?: return
        val provider = libraryProvider ?: return
        val uid = libraryUid ?: return
        ensureLibrary(context, provider, uid, force = true)
    }

    override fun albumRef(albumId: String): String = YandexCollectionRef.album(albumId)

    override fun artistRef(artistId: String): String = YandexArtistRef.artist(artistId)

    /**
     * Playlists opened from a link, by their screen reference. The screen's header and menu use them when the library
     * tab has not loaded the playlist yet. A few links are opened per session, so the map is cleared past 64 entries.
     */
    private val linkedPlaylists = java.util.concurrent.ConcurrentHashMap<String, ProviderPlaylist>()

    override fun playlistRef(playlist: ProviderPlaylist): String {
        val ref = YandexCollectionRef.playlist(playlist)
        if (linkedPlaylists.size >= 64) linkedPlaylists.clear()
        linkedPlaylists[ref] = playlist
        return ref
    }

    @Composable
    override fun CollectionScreen(ref: String, onBack: () -> Unit, onOpenCollection: (String) -> Unit) {
        val context = LocalContext.current
        val provider = remember(context) { MusicProviders.yandex(context) }
        YandexLandingRef.parseId(ref)?.let { landingId ->
            YandexLandingScreen(
                landingId = landingId,
                provider = provider,
                onBack = onBack,
                onOpenCollection = onOpenCollection,
            )
            return
        }
        if (ref == YandexWheelRef.MAIN) {
            val activeSeeds = remember(waveSettings, waveServerSeeds) {
                waveSettings.seeds(YandexWave.MY_WAVE_SEED) + waveServerSeeds
            }
            YandexWheelScreen(provider = provider, onBack = onBack, seeds = activeSeeds)
            return
        }
        if (ref == YandexHistoryRef.MAIN) {
            YandexHistoryScreen(provider = provider, onBack = onBack, onOpenCollection = onOpenCollection)
            return
        }
        YandexArtistRef.parseId(ref)?.let { artistId ->
            YandexArtistScreen(artistId = artistId, provider = provider, onBack = onBack, onOpenCollection = onOpenCollection)
            return
        }
        val parsed = remember(ref) { YandexCollectionRef.parse(ref) }
        val linkedPlaylist = remember(ref) { linkedPlaylists[ref] }
        if (parsed == null) {
            LaunchedEffect(ref) { onBack() }
            return
        }
        YandexCollectionScreen(
            ref = parsed,
            provider = provider,
            snapshot = library,
            onBack = onBack,
            onOpenCollection = onOpenCollection,
            linkedPlaylist = linkedPlaylist,
            onLibraryChanged = {
                val yandex = provider as? YandexMusicProvider ?: return@YandexCollectionScreen
                val uid = yandex.accountIdentity()?.uid ?: return@YandexCollectionScreen
                ensureLibrary(context.applicationContext, yandex, uid, force = true)
            },
        )
    }

    @Composable
    override fun rememberLibraryAccount(): MusicProviderAccount? {
        val context = LocalContext.current
        // Set here, in the composition, so the lazy items built right after already see the provider.
        val provider = remember(context) {
            MusicProviders.yandex(context).also {
                appContext = context.applicationContext
                libraryProvider = it
            }
        }
        val state by (provider?.state ?: SignedOutState).collectAsStateWithLifecycle()
        val account = (state as? MusicProviderState.SignedIn)?.account
        val uid = account?.uid
        LaunchedEffect(uid) {
            when {
                provider == null -> clearLibrary(null)
                uid == null -> clearLibrary(context.applicationContext)
                else -> ensureLibrary(context.applicationContext, provider, uid, force = false)
            }
        }
        return account.takeIf { provider != null }
    }

    override fun LazyListScope.libraryItems(
        account: MusicProviderAccount?,
        columns: Int,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        onSignIn: () -> Unit,
        onOpenCollection: ((String) -> Unit)?,
        topInset: Dp,
    ) {
        val provider = libraryProvider
        if (provider == null || account == null) {
            item(key = "yandex-signin") {
                Spacer(Modifier.height(topInset + 8.dp))
                SignInCard(onSignIn)
            }
            return
        }
        if (!account.hasSubscription) item(key = "yandex-no-subscription") {
            Spacer(Modifier.height(topInset + 8.dp))
            NoticeCard(stringResource(R.string.yandex_library_no_subscription))
        }
        val devChannel = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
        if (account.hasSubscription) item(key = "yandex-wave") {
            val context = LocalContext.current
            val offered by YandexWaveResume.offered.collectAsStateWithLifecycle()
            val playback by PlaybackEngine.state.collectAsStateWithLifecycle()
            val waveTitle = stringResource(R.string.yandex_wave_title)
            val waveActive = PlaybackEngine.activeRadio?.title == waveTitle && playback.item != null
            val wavePlaying = waveActive && (playback.playing || playback.intentPlaying)
            val currentItem = playback.item
            val rhythmSignal = if (wavePlaying && currentItem != null) {
                rememberBgRhythmSignal(
                    item = currentItem,
                    playing = playback.playing,
                    speed = playback.speed,
                    fallbackDurationMs = currentItem.durationSeconds * 1000L,
                    active = true,
                )
            } else {
                null
            }
            Column(Modifier.fillMaxWidth()) {
                val uid = (provider.state.value as? MusicProviderState.SignedIn)?.account?.uid.orEmpty()
                LaunchedEffect(uid) {
                    waveSettings = YandexWaveSettingsStore.load(context, uid)
                    serverCatalog = null
                    serverChoice = YandexWaveSettingsStore.loadServerChoice(context, uid)
                    waveServerSeeds = emptyList()
                    pendingTextWave?.let { YandexWaveLauncher.discardText(it) }
                    pendingTextWave = null
                    textWaveState = TextWaveUiState.Idle
                    textWaveSheetOpen = false
                    textWavePrompt = ""
                }
                LaunchedEffect(waveSettingsOpen, uid) {
                    if (devChannel && (waveSettingsOpen || serverChoice.isNotEmpty()) && serverCatalog == null) {
                        val catalog = (provider as? YandexMusicProvider)?.waveSettingsCatalog()
                        if (catalog is ProviderResult.Success) {
                            serverCatalog = catalog.value
                            waveServerSeeds = catalog.value.seedsFor(serverChoice)
                        }
                    }
                }
                val summary = waveSummary(context, waveSettings, serverCatalog, serverChoice)
                val subtitle = when {
                    waveStarting -> stringResource(R.string.yandex_wave_starting)
                    waveActive && wavePlaying -> stringResource(R.string.yandex_wave_now_playing)
                    waveActive -> stringResource(R.string.yandex_wave_paused)
                    offered != null -> stringResource(R.string.yandex_wave_resume, offered!!.track.performer, offered!!.track.title)
                    waveFailure != null -> stringResource(waveFailureText(waveFailure!!))
                    else -> summary
                }
                val primaryAction: (() -> Unit)? = when {
                    waveActive -> ({ PlaybackEngine.togglePlayPause() })
                    offered != null -> ({ YandexWaveResume.resume() })
                    else -> onPlay?.let { ({ startWave(context, provider) }) }
                }
                YandexWaveHeroStage(
                    topInset = topInset,
                    starting = waveStarting,
                    active = waveActive,
                    playing = wavePlaying,
                    subtitle = subtitle,
                    rhythmSignalProvider = { rhythmSignal ?: IdleRhythmSignal },
                    onPrimaryAction = primaryAction,
                    onSettings = { waveSettingsOpen = true },
                    onDescribe = { textWaveSheetOpen = true },
                )
                if (waveSettingsOpen) YandexWaveSettingsSheet(
                    initial = waveSettings,
                    serverGroups = if (devChannel) serverCatalog?.groups.orEmpty() else emptyList(),
                    serverChoice = serverChoice,
                    onListen = { chosen, choice ->
                        waveSettingsOpen = false
                        val extra = serverCatalog?.seedsFor(choice).orEmpty()
                        val covered = serverCatalog?.groups?.map { it.id }.orEmpty().toSet()
                        val effectiveStatic = chosen.copy(
                            activity = if ("contexts" in covered || "activity" in covered) YandexWaveSettings.Activity.NONE else chosen.activity,
                            mood = if ("moodEnergy" in covered || "mood" in covered) YandexWaveSettings.Mood.DEFAULT else chosen.mood,
                            character = if ("diversity" in covered || "character" in covered) YandexWave.Diversity.DEFAULT else chosen.character,
                            language = if ("language" in covered) YandexWaveSettings.Language.DEFAULT else chosen.language,
                        )
                        val seeds = effectiveStatic.seeds(YandexWave.MY_WAVE_SEED) + extra
                        val summaryText = waveSummary(context, effectiveStatic, serverCatalog, choice)
                        if (waveActive) {
                            YandexWaveLauncher.changeSeeds(
                                context = context,
                                seeds = seeds,
                                subtitle = summaryText,
                            ) { changed ->
                                if (changed) {
                                    waveSettings = chosen
                                    serverChoice = choice
                                    waveServerSeeds = extra
                                    YandexWaveSettingsStore.save(context, uid, chosen)
                                    YandexWaveSettingsStore.saveServerChoice(context, uid, choice)
                                }
                            }
                        } else {
                            waveSettings = chosen
                            serverChoice = choice
                            waveServerSeeds = extra
                            YandexWaveSettingsStore.save(context, uid, chosen)
                            YandexWaveSettingsStore.saveServerChoice(context, uid, choice)
                            if (onPlay != null) startWave(context, provider)
                        }
                    },
                    onDismiss = { waveSettingsOpen = false },
                )
            }
        }
        if (account.hasSubscription) item(key = "yandex-lumen") {
            val context = LocalContext.current
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(8.dp))
                YandexLumenEntryCard(
                    readyName = (textWaveState as? TextWaveUiState.Ready)?.name,
                    onOpen = { textWaveSheetOpen = true },
                )
                Spacer(Modifier.height(6.dp))
                if (textWaveSheetOpen) YandexTextWaveSheet(
                    state = textWaveState,
                    initialPrompt = textWavePrompt,
                    onPromptChange = { text -> textWavePrompt = text },
                    onCreate = { prompt ->
                        textWavePrompt = prompt
                        createTextWave(context, provider, prompt)
                    },
                    onPlay = { playTextWave(context) },
                    onEdit = {
                        pendingTextWave?.let { YandexWaveLauncher.discardText(it) }
                        pendingTextWave = null
                        textWaveState = TextWaveUiState.Idle
                    },
                    onDismiss = { textWaveSheetOpen = false },
                )
            }
        }
        // DEV only: compact 3-column action rail replacing the 3 stacked 72dp tiles.
        if (account.hasSubscription && devChannel) {
            item(key = "yandex-action-rail-dev") {
                YandexActionRail(
                    onOpenLanding = { onOpenCollection?.invoke(YandexLandingRef.landing(YandexLandingRef.MAIN)) },
                    onOpenWheel = { onOpenCollection?.invoke(YandexWheelRef.MAIN) },
                    onOpenHistory = { onOpenCollection?.invoke(YandexHistoryRef.MAIN) },
                )
            }
        }
        val failure = libraryFailure
        if (failure != null && !libraryLoading) item(key = "yandex-failure") {
            FailureCard(
                text = stringResource(failureText(failure)),
                onRetry = { appContext?.let { ensureLibrary(it, provider, account.uid, force = true) } }
            )
        }
        val snapshot = library?.takeIf { it.uid == account.uid }
        when {
            snapshot == null && libraryLoading -> item(key = "yandex-loading") {
                if (!account.hasSubscription) Spacer(Modifier.height(topInset + 8.dp))
                MusicLoadingSkeleton()
            }
            snapshot == null -> Unit
            snapshot.likedIds.isEmpty() && snapshot.playlists.isEmpty() && snapshot.albums.isEmpty() ->
                item(key = "yandex-empty") { MusicEmptyText(stringResource(R.string.yandex_library_empty)) }
            else -> libraryContent(snapshot, provider, columns, onPlay, onOpenCollection)
        }
        if (createPlaylistOpen) {
            item(key = "yandex-create-playlist-dialog") {
                val ctx = LocalContext.current
                val yandex = provider as? YandexMusicProvider
                if (yandex != null) {
                    YandexCreatePlaylistDialog(
                        onConfirm = { title, description, isPublic ->
                            createPlaylistOpen = false
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    yandex.createPlaylist(
                                        title = title,
                                        visibility = if (isPublic) "public" else "private",
                                        description = description.takeIf { it.isNotBlank() },
                                    )
                                }
                                if (res is ProviderResult.Success) {
                                    ensureLibrary(ctx.applicationContext, yandex, account.uid, force = true)
                                } else {
                                    Toast.makeText(ctx, R.string.yandex_playlist_write_error, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onDismiss = { createPlaylistOpen = false },
                    )
                }
            }
        }
        item(key = "yandex-bottom") { Spacer(Modifier.height(16.dp)) }
    }

    /** Likes, playlists, albums and the newest likes. */
    private fun LazyListScope.libraryContent(
        snapshot: YandexLibrarySnapshot,
        provider: MusicProvider,
        columns: Int,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        onOpenCollection: ((String) -> Unit)?
    ) {
        val devWrites = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
        yandexLibraryContentItems(
            likedCount = snapshot.likedIds.size,
            playlists = snapshot.playlists,
            albums = snapshot.albums,
            likedPreview = snapshot.likedPreview,
            showFilterToggle = devWrites && (snapshot.playlists.isNotEmpty() || snapshot.albums.isNotEmpty()),
            filterOpen = devWrites && collectionFilterOpen,
            filterQuery = if (devWrites) collectionFilter else "",
            onToggleFilter = {
                collectionFilterOpen = !collectionFilterOpen
                if (!collectionFilterOpen) collectionFilter = ""
            },
            onFilterQueryChange = { collectionFilter = it },
            canCreatePlaylist = devWrites,
            onCreatePlaylist = { if (devWrites) createPlaylistOpen = true },
            onOpenLiked = {
                if (onOpenCollection != null) onOpenCollection(YandexCollectionRef.LIKED)
                else if (onPlay != null) playLiked(provider, snapshot.likedIds, onPlay)
            },
            onPlayLiked = onPlay?.let { play -> { playLiked(provider, snapshot.likedIds, play) } },
            onOpenPlaylist = { playlist ->
                if (onOpenCollection != null) onOpenCollection(YandexCollectionRef.playlist(playlist))
                else if (onPlay != null) playPlaylist(provider, playlist, onPlay)
            },
            onOpenAlbum = { album ->
                if (onOpenCollection != null) onOpenCollection(YandexCollectionRef.album(album.id))
                else if (onPlay != null) playAlbum(provider, album, onPlay)
            },
            onPlayLikedPreview = { index, track ->
                if (onPlay != null && track.isAvailable) {
                    if (snapshot.likedIds.size > snapshot.likedPreview.size) {
                        playLiked(provider, snapshot.likedIds, onPlay, track.trackId)
                    } else {
                        startPlayback(snapshot.likedPreview, index, onPlay)
                    }
                }
            },
            onShowAllLiked = if (onOpenCollection != null) ({ onOpenCollection(YandexCollectionRef.LIKED) }) else null,
        )
    }

    private fun waveFailureText(failure: MusicProviderFailure): Int = when (failure) {
        MusicProviderFailure.Network -> R.string.yandex_error_network
        MusicProviderFailure.Unavailable, MusicProviderFailure.RateLimited -> R.string.yandex_error_unavailable
        MusicProviderFailure.SubscriptionRequired -> R.string.yandex_library_no_subscription
        else -> R.string.yandex_wave_failed
    }

    @Composable
    private fun CoverSquare(url: String?, modifier: Modifier) {
        val palette = beyGramPalette()
        TrackArtwork(
            artworkPath = rememberProviderCover(url),
            audioPath = null,
            modifier = modifier,
            background = palette.accentSoft,
            tint = palette.accentInk,
            symbolSize = 32.dp,
            cornerRadius = 14.dp
        )
    }

    /** A round tinted badge with an icon, at the start of a notice card. */
    @Composable
    private fun IconBadge(icon: ImageVector, tint: Color = beyGramPalette().accentInk) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(beyGramPalette().accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
    }

    /** A plain note at the top of the tab, such as the missing subscription. */
    @Composable
    private fun NoticeCard(text: String) {
        val palette = beyGramPalette()
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = MusicScreenGutter, vertical = 6.dp)
                .musicCard()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(Icons.Rounded.Info)
            Spacer(Modifier.width(12.dp))
            Text(
                text,
                color = palette.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }

    /** What went wrong, with a retry button. The snapshot below, if any, stays on screen. */
    @Composable
    private fun FailureCard(text: String, onRetry: () -> Unit) {
        val palette = beyGramPalette()
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = MusicScreenGutter, vertical = 6.dp)
                .musicCard()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(Icons.Rounded.ErrorOutline, tint = palette.danger)
            Spacer(Modifier.width(12.dp))
            Text(
                text,
                color = palette.textPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onRetry, modifier = Modifier.heightIn(min = 40.dp)) {
                Text(stringResource(R.string.yandex_library_retry))
            }
        }
    }

    @Composable
    override fun SearchResults(
        query: String,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        limit: Int?,
        onMore: (() -> Unit)?
    ) {
        val context = LocalContext.current
        // Every hook runs on every composition; the early exits come after them, so the slots never change shape.
        val provider = remember(context) { MusicProviders.yandex(context) }
        val state by (provider?.state ?: SignedOutState).collectAsStateWithLifecycle()
        val uid = (state as? MusicProviderState.SignedIn)?.account?.uid
        val signedIn = uid != null
        val text = query.trim()
        val openAlbum = LocalOpenProviderAlbum.current
        val openArtist = LocalOpenProviderArtist.current
        val openPlaylist = LocalOpenProviderPlaylist.current
        val shareSource = LocalPlaybackRepositorySource.current
        val chooserTitle = stringResource(R.string.music_provider_share_link)
        // DEV only, and only on the full results: the carded preview keeps its track list.
        val devSections = limit == null && updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
        LaunchedEffect(text, uid, devSections) {
            if (provider == null || uid == null) clearSearch() else ensureSearch(provider, text, uid, devSections)
        }

        val yandex = provider as? YandexMusicProvider
        val accountIdentity by (yandex?.takeIf { devSections }?.accountIdentityState ?: NoYandexAccount)
            .collectAsStateWithLifecycle()
        val owner = accountIdentity?.takeIf { it.uid == uid }?.let { YandexTrackSearchOwner(text, it) }
        val trackBrowse = remember(owner) { mutableStateOf<YandexTrackSearchBrowse?>(null) }
        val trackJob = remember(trackBrowse) { mutableStateOf<Job?>(null) }
        val trackScope = rememberCoroutineScope()
        DisposableEffect(trackJob) { onDispose { trackJob.value?.cancel() } }

        fun ownsTrackSearch(): Boolean = owner?.let {
            it.matches(searchText, yandex?.accountIdentity()) && searchUid == it.account.uid
        } == true

        fun requestTrackPage() {
            if (yandex == null || owner == null || !ownsTrackSearch()) return
            val generation = owner.account.generation
            val current = trackBrowse.value ?: YandexTrackSearchBrowse()
            if (current.loading) return
            val page = current.nextPage ?: return
            trackBrowse.value = current.begin()
            trackJob.value = trackScope.launch {
                val result = yandex.searchTrackPage(text, page, generation)
                if (ownsTrackSearch()) trackBrowse.value = trackBrowse.value?.complete(page, result)
            }
        }

        val browse = trackBrowse.value
        val browseOwner = if (browse == null) null else owner
        var pendingShare by remember(text, uid, browseOwner) { mutableStateOf<PendingProviderLinkShare?>(null) }
        if (provider == null || !signedIn || text.isEmpty() || searchText != text || searchUid != uid) return
        fun canUseRows(): Boolean = browseOwner == null || (trackBrowse.value != null && ownsTrackSearch())
        fun shareTrack(track: ProviderTrack) {
            if (!canUseRows()) return
            val payload = providerTrackSharePayload(track) ?: return
            val source = shareSource
            if (source != null) pendingShare = PendingProviderLinkShare(payload, source)
            else if (!ProviderTracks.sharePublicText(context, payload.text, chooserTitle)) {
                Toast.makeText(context, R.string.share_external_unavailable, Toast.LENGTH_SHORT).show()
            }
        }

        val found = browse?.tracks ?: searchTracks
        val shown = if (limit != null) found?.take(limit) else found
        MusicSearchSection(
            title = stringResource(R.string.yandex_search_title),
            onMore = if (limit != null && found != null && found.size > limit) onMore else null,
            carded = limit != null
        ) {
            if (browse == null) {
                if (devSections) searchSections?.let { YandexSearchArtistsRow(it.artists, onOpenArtist = openArtist) }
                if (searchLoading) MusicSearchSkeletonRows()
                searchFailure?.let { MusicSearchMessage(stringResource(failureText(it))) }
                val hasOtherHits = devSections && searchSections?.let {
                    it.artists.isNotEmpty() || it.albums.isNotEmpty() || it.playlists.isNotEmpty()
                } == true
                if (found != null && found.isEmpty() && !hasOtherHits) {
                    MusicSearchMessage(stringResource(R.string.yandex_search_empty))
                }
            } else {
                TextButton(
                    onClick = {
                        trackJob.value?.cancel()
                        trackBrowse.value = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.yandex_search_back_to_overview)) }
                if (browse.tracks.isEmpty() && !browse.loading && browse.failure == null) {
                    MusicSearchMessage(stringResource(R.string.yandex_search_empty))
                }
            }
            shown?.forEachIndexed { index, track ->
                SearchTrackRow(
                    track = track,
                    onClick = if (onPlay != null && track.isAvailable) {
                        {
                            if (canUseRows()) startPlayback(found.orEmpty(), index, onPlay)
                        }
                    } else {
                        null
                    },
                    onOpenAlbum = openAlbum,
                    onShare = ::shareTrack,
                    browseOwner = browseOwner,
                    canUseRows = ::canUseRows,
                )
            }
            if (browse != null) {
                if (browse.loading) MusicSearchSkeletonRows()
                browse.failure?.let { MusicSearchMessage(stringResource(failureText(it))) }
                if (browse.nextPage != null && !browse.loading) {
                    TextButton(onClick = ::requestTrackPage, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(if (browse.failure != null) R.string.yandex_library_retry else R.string.search_show_more))
                    }
                }
                if (browse.limitReached) MusicSearchMessage(stringResource(R.string.yandex_search_tracks_limit))
            } else if (devSections) {
                if (!found.isNullOrEmpty() && owner != null) {
                    TextButton(onClick = ::requestTrackPage, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.yandex_search_all_tracks))
                    }
                }
                searchSections?.let { sections ->
                    YandexSearchAlbumsRow(sections.albums, onOpenAlbum = openAlbum)
                    YandexSearchPlaylistsRow(sections.playlists, onOpenPlaylist = openPlaylist)
                }
                // A failed track search shows its own message; the sections do not repeat it.
                if (searchSectionsFailed && searchFailure == null) {
                    MusicSearchMessage(stringResource(R.string.yandex_search_sections_error))
                }
            }
        }
        if (canUseRows()) pendingShare?.let { ShareProviderLinkDialog(it, onClose = { pendingShare = null }) }
    }

    /** DEV entry to the root landing page, as a quick-access tile. */
    @Composable
    private fun LandingEntryRow(onClick: () -> Unit) {
        Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter).padding(bottom = 10.dp)) {
            MusicQuickTile(
                icon = Icons.Rounded.Explore,
                title = stringResource(R.string.yandex_landing_entry),
                count = null,
                onClick = onClick,
            )
        }
    }

    @Composable
    private fun SearchTrackRow(
        track: ProviderTrack,
        onClick: (() -> Unit)?,
        onOpenAlbum: ((String) -> Unit)?,
        onShare: (ProviderTrack) -> Unit,
        browseOwner: YandexTrackSearchOwner?,
        canUseRows: () -> Boolean,
    ) {
        val palette = beyGramPalette()
        key(track.key, browseOwner) {
            var menu by remember { mutableStateOf(false) }
            ProviderTrackRow(
                track = track,
                onClick = onClick,
                trailing = {
                    Box {
                        IconButton(onClick = { if (canUseRows()) menu = true }) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.music_track_menu), tint = palette.textSecondary)
                        }
                        BeyGramPopover(expanded = menu, onDismissRequest = { menu = false }) {
                            if (browseOwner == null) {
                                ProviderTrackMenuItems(
                                    track = track,
                                    onDismiss = { menu = false },
                                    showPlayNext = true,
                                    onOpenAlbum = onOpenAlbum,
                                    onShare = onShare,
                                )
                            } else {
                                // Keep this menu read-only until shared provider actions have a sign-in owner.
                                val albumId = track.albumId
                                if (onOpenAlbum != null && !albumId.isNullOrBlank()) {
                                    BeyGramPopoverItem(
                                        text = stringResource(R.string.music_provider_open_album),
                                        leadingIcon = { Icon(Icons.Rounded.Album, null, tint = palette.textSecondary) },
                                        onClick = {
                                            menu = false
                                            if (canUseRows()) onOpenAlbum(albumId)
                                        },
                                    )
                                }
                                BeyGramPopoverItem(
                                    text = stringResource(R.string.music_provider_share_link),
                                    leadingIcon = { Icon(Icons.Rounded.Share, null, tint = palette.textSecondary) },
                                    onClick = {
                                        menu = false
                                        if (canUseRows()) onShare(track)
                                    },
                                )
                            }
                        }
                    }
                },
            )
        }
    }

    /** The whole tab before sign-in: what the tab holds and a button to the sign-in screen. */
    @Composable
    private fun SignInCard(onSignIn: () -> Unit) {
        val palette = beyGramPalette()
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = MusicScreenGutter, vertical = 6.dp)
                .musicCard()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.LibraryMusic)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.yandex_library_signin_title),
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.yandex_library_signin_text),
                color = palette.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(14.dp))
            Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.yandex_library_signin_action))
            }
        }
    }

    private fun failureText(failure: MusicProviderFailure): Int = when (failure) {
        MusicProviderFailure.Network -> R.string.yandex_error_network
        MusicProviderFailure.Unavailable, MusicProviderFailure.RateLimited -> R.string.yandex_error_unavailable
        else -> R.string.yandex_error_generic
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
        const val SEARCH_SECTION_LIMIT = 6
        const val SEARCH_TRACK_LIMIT = 20
        const val LIBRARY_PREVIEW_ROWS = 5
        /** How long a stored library is shown without asking the service again. */
        const val LIBRARY_MAX_AGE_MS = 10 * 60_000L
        /** Stands in for the provider state when the provider is absent, so the collection stays unconditional. */
        val SignedOutState = MutableStateFlow<MusicProviderState>(MusicProviderState.SignedOut)
        val NoYandexAccount = MutableStateFlow<YandexAccountIdentity?>(null)
    }
}

private val IdleRhythmSignal = BgRhythmSignal()

/**
 * Full-bleed "Моя волна" hero stage: renders [MusicAcousticStage] from the very top edge behind the floating chrome
 * bar, with crisp live status badge, bold editorial title, mood/track subtitle, and tactile action deck.
 */
@Composable
internal fun YandexWaveHeroStage(
    topInset: Dp,
    starting: Boolean,
    active: Boolean,
    playing: Boolean,
    subtitle: String,
    rhythmSignalProvider: () -> BgRhythmSignal = { IdleRhythmSignal },
    onPrimaryAction: (() -> Unit)?,
    onSettings: () -> Unit,
    onDescribe: (() -> Unit)? = null,
    deterministicTimeSec: Float? = null,
) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f
    val design = LocalDesignSystem.current

    Box(
        Modifier
            .fillMaxWidth()
            .then(
                if (onPrimaryAction != null && !starting) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.yandex_wave_play),
                        onClick = onPrimaryAction,
                    )
                } else {
                    Modifier
                }
            )
    ) {
        val auroraTertiary = lerp(palette.accent, if (darkTheme) Color(0xFF38BDF8) else Color(0xFFEC4899), 0.38f)
        MusicAcousticStage(
            primary = palette.accent,
            secondary = palette.accentSoft,
            tertiary = auroraTertiary,
            canvasColor = palette.screen,
            darkTheme = darkTheme,
            active = active && playing,
            animate = active && playing,
            rhythmSignalProvider = rhythmSignalProvider,
            deterministicTimeSec = deterministicTimeSec,
            modifier = Modifier.matchParentSize(),
        )

        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = topInset + 18.dp, start = MusicScreenGutter, end = MusicScreenGutter, bottom = 18.dp),
        ) {
            // Status badge
            val badgeLabel = when {
                active && playing -> stringResource(R.string.music_wave_badge_live)
                active -> stringResource(R.string.music_wave_badge_paused)
                else -> stringResource(R.string.music_wave_badge_idle)
            }
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(
                        if (active && playing) palette.accentSoft
                        else palette.surface.copy(alpha = 0.72f)
                    )
                    .border(0.75.dp, palette.divider.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (playing) palette.accent else palette.textSecondary)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = badgeLabel,
                    color = if (active && playing) palette.accentInk else palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.yandex_wave_title),
                color = palette.textPrimary,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val buttonLabel = when {
                    active && playing -> stringResource(R.string.common_pause)
                    else -> stringResource(R.string.yandex_wave_play_short)
                }
                Row(
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .then(
                            if (onPrimaryAction != null && !starting) {
                                Modifier.clickable(role = Role.Button, onClick = onPrimaryAction)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (starting) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = palette.onAccent, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (active && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = palette.onAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = buttonLabel,
                        color = palette.onAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                if (onDescribe != null) {
                    Row(
                        Modifier
                            .heightIn(min = 44.dp)
                            .clip(CircleShape)
                            .glassCard(design, palette.surface.copy(alpha = 0.78f), palette.textSecondary, CircleShape)
                            .clickable(role = Role.Button, onClick = onDescribe)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            null,
                            tint = palette.accentInk,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.yandex_wave_describe),
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }

                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .glassCard(design, palette.surface.copy(alpha = 0.78f), palette.textSecondary, CircleShape)
                        .clickable(role = Role.Button, onClick = onSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.yandex_wave_settings_open),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Compact scrollable DEV action rail ("Главная", "Волна-колесо", "История прослушиваний") so every chip shows its
 * full label without truncation.
 */
@Composable
internal fun YandexActionRail(
    onOpenLanding: () -> Unit,
    onOpenWheel: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = MusicScreenGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "landing") {
            YandexActionRailChip(
                icon = Icons.Rounded.Explore,
                label = stringResource(R.string.yandex_landing_entry),
                onClick = onOpenLanding,
            )
        }
        item(key = "wheel") {
            YandexActionRailChip(
                icon = Icons.Rounded.Waves,
                label = stringResource(R.string.yandex_wheel_entry),
                onClick = onOpenWheel,
            )
        }
        item(key = "history") {
            YandexActionRailChip(
                icon = Icons.Rounded.History,
                label = stringResource(R.string.yandex_history_entry),
                onClick = onOpenHistory,
            )
        }
    }
}

@Composable
private fun YandexActionRailChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = CircleShape
    Row(
        modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .glassCard(design, palette.surface2.copy(alpha = 0.82f), palette.textSecondary, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = palette.accentInk, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/**
 * Pure LazyList items for the Yandex library (playlists shelf, compact albums grid, liked preview),
 * shared by [YandexMusicHost] and Roborazzi screenshot tests.
 */
internal fun LazyListScope.yandexLibraryContentItems(
    likedCount: Int,
    playlists: List<ProviderPlaylist>,
    albums: List<ProviderAlbum>,
    likedPreview: List<ProviderTrack>,
    showFilterToggle: Boolean,
    filterOpen: Boolean,
    filterQuery: String,
    onToggleFilter: () -> Unit,
    onFilterQueryChange: (String) -> Unit,
    canCreatePlaylist: Boolean,
    onCreatePlaylist: () -> Unit,
    onOpenLiked: () -> Unit,
    onPlayLiked: (() -> Unit)?,
    onOpenPlaylist: (ProviderPlaylist) -> Unit,
    onOpenAlbum: (ProviderAlbum) -> Unit,
    onPlayLikedPreview: (Int, ProviderTrack) -> Unit,
    onShowAllLiked: (() -> Unit)?,
    coverForUrl: @Composable (String?) -> String? = { rememberProviderCover(it) },
) {
    val query = filterQuery.trim()
    val visiblePlaylists = if (!filterOpen || query.isEmpty()) playlists else playlists.filter {
        it.title.contains(query, ignoreCase = true) || (it.ownerName?.contains(query, ignoreCase = true) == true)
    }
    val visibleAlbums = if (!filterOpen || query.isEmpty()) albums else albums.filter {
        it.title.contains(query, ignoreCase = true) || it.performer.contains(query, ignoreCase = true)
    }

    if (likedCount > 0 || visiblePlaylists.isNotEmpty() || canCreatePlaylist) {
        item(key = "yandex-playlists-section") {
            var playlistsExpanded by remember { mutableStateOf(false) }
            val showExpandedGrid = (playlistsExpanded || (filterOpen && query.isNotEmpty())) && visiblePlaylists.isNotEmpty()
            Column(Modifier.fillMaxWidth()) {
                MusicEditorialSectionHeader(
                    title = stringResource(R.string.yandex_library_playlists),
                    count = visiblePlaylists.size.takeIf { it > 0 },
                    filterActive = filterOpen,
                    onToggleFilter = if (showFilterToggle) onToggleFilter else null,
                    actionLabel = when {
                        playlistsExpanded -> stringResource(R.string.music_show_less)
                        canCreatePlaylist -> stringResource(R.string.yandex_playlist_create_action)
                        else -> null
                    },
                    onAction = {
                        if (playlistsExpanded) playlistsExpanded = false else onCreatePlaylist()
                    },
                )
                MusicInlineFilterBar(
                    visible = filterOpen,
                    query = filterQuery,
                    onChange = onFilterQueryChange,
                    placeholder = stringResource(R.string.yandex_collection_filter_hint),
                )
                Spacer(Modifier.height(6.dp))
                if (showExpandedGrid) {
                    val palette = beyGramPalette()
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter)) {
                        val cols = compactAlbumColumns(maxWidth)
                        val rows = (visiblePlaylists.size + cols - 1) / cols
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (r in 0 until rows) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    for (c in 0 until cols) {
                                        val idx = r * cols + c
                                        Box(Modifier.weight(1f)) {
                                            if (idx < visiblePlaylists.size) {
                                                val playlist = visiblePlaylists[idx]
                                                val coverPath = coverForUrl(playlist.coverUrl)
                                                MusicCompactAlbumCard(
                                                    title = playlist.title,
                                                    subtitle = if (playlist.isOwn || playlist.ownerName == null) {
                                                        pluralStringResource(R.plurals.music_track_count, playlist.trackCount, playlist.trackCount)
                                                    } else {
                                                        playlist.ownerName
                                                    },
                                                    onClick = { onOpenPlaylist(playlist) },
                                                ) { modifier ->
                                                    TrackArtwork(
                                                        artworkPath = coverPath,
                                                        audioPath = null,
                                                        modifier = modifier,
                                                        background = palette.accentSoft,
                                                        tint = palette.accentInk,
                                                        symbolSize = 20.dp,
                                                        cornerRadius = 10.dp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val palette = beyGramPalette()
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = MusicScreenGutter),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (likedCount > 0) {
                            item(key = "yandex-featured-liked") {
                                MusicFeaturedLikedCard(
                                    title = stringResource(R.string.yandex_library_liked),
                                    subtitle = pluralStringResource(R.plurals.music_track_count, likedCount, likedCount),
                                    onOpen = onOpenLiked,
                                    onPlay = onPlayLiked,
                                )
                            }
                        }
                        items(visiblePlaylists, key = { "${it.ownerUid}:${it.kind}" }) { playlist ->
                            val coverPath = coverForUrl(playlist.coverUrl)
                            MusicShelfCoverCard(
                                title = playlist.title,
                                subtitle = if (playlist.isOwn || playlist.ownerName == null) {
                                    pluralStringResource(R.plurals.music_track_count, playlist.trackCount, playlist.trackCount)
                                } else {
                                    playlist.ownerName
                                },
                                onClick = { onOpenPlaylist(playlist) },
                            ) { modifier ->
                                TrackArtwork(
                                    artworkPath = coverPath,
                                    audioPath = null,
                                    modifier = modifier,
                                    background = palette.accentSoft,
                                    tint = palette.accentInk,
                                    symbolSize = 32.dp,
                                    cornerRadius = 16.dp,
                                )
                            }
                        }
                        if (visiblePlaylists.size > 4) {
                            item(key = "yandex-playlists-expand") {
                                MusicShelfCoverCard(
                                    title = stringResource(R.string.music_show_all),
                                    subtitle = visiblePlaylists.size.toString(),
                                    onClick = { playlistsExpanded = true },
                                ) { modifier ->
                                    Box(
                                        modifier
                                            .clip(styledShape(16.dp))
                                            .background(palette.surface2)
                                            .border(1.dp, palette.divider, styledShape(16.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.GridView, null, tint = palette.accentInk, modifier = Modifier.size(32.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (visibleAlbums.isNotEmpty()) {
        item(key = "yandex-albums-heading") {
            Spacer(Modifier.height(6.dp))
            MusicEditorialSectionHeader(
                title = stringResource(R.string.yandex_library_albums),
                count = visibleAlbums.size,
            )
        }
        item(key = "yandex-albums-compact-grid") {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter)) {
                val albumCols = compactAlbumColumns(maxWidth)
                val rows = (visibleAlbums.size + albumCols - 1) / albumCols
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in 0 until rows) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (c in 0 until albumCols) {
                                val idx = r * albumCols + c
                                Box(Modifier.weight(1f)) {
                                    if (idx < visibleAlbums.size) {
                                        val album = visibleAlbums[idx]
                                        val palette = beyGramPalette()
                                        val coverPath = coverForUrl(album.coverUrl)
                                        MusicCompactAlbumCard(
                                            title = album.title,
                                            subtitle = listOfNotNull(
                                                album.performer.takeIf { it.isNotBlank() },
                                                album.year?.toString(),
                                            ).joinToString(" · ").ifBlank { null },
                                            onClick = { onOpenAlbum(album) },
                                        ) { modifier ->
                                            TrackArtwork(
                                                artworkPath = coverPath,
                                                audioPath = null,
                                                modifier = modifier,
                                                background = palette.accentSoft,
                                                tint = palette.accentInk,
                                                symbolSize = 20.dp,
                                                cornerRadius = 10.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (likedPreview.isNotEmpty()) {
        item(key = "yandex-liked-heading") {
            Spacer(Modifier.height(6.dp))
            MusicEditorialSectionHeader(
                title = stringResource(R.string.yandex_library_liked),
                count = likedCount.takeIf { it > 0 },
                actionLabel = if (onShowAllLiked != null) stringResource(R.string.music_show_all) else null,
                onAction = { onShowAllLiked?.invoke() },
            )
        }
        item(key = "yandex-liked-preview") {
            MusicCardColumn {
                likedPreview.forEachIndexed { index, track ->
                    ProviderTrackRow(
                        track = track,
                        onClick = if (track.isAvailable) ({ onPlayLikedPreview(index, track) }) else null,
                    )
                }
            }
        }
    }
}
