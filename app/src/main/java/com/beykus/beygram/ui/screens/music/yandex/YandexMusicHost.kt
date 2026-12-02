package com.beykus.beygram.ui.screens.music.yandex

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Tune
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.playback.PlaybackEngine
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.beykus.beygram.ui.screens.music.WaveBackdrop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexSearchSections
import com.beykus.beygram.data.yandex.YandexWave
import com.beykus.beygram.data.yandex.YandexWaveCatalog
import com.beykus.beygram.data.yandex.YandexWaveSettings
import com.beykus.beygram.data.yandex.seedsFor
import com.beykus.beygram.data.yandex.YandexWaveSettingsStore
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.data.yandex.YandexWaveFeedback
import com.beykus.beygram.data.yandex.YandexWaveResume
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
    /** The cached server groups of the account, shown on DEV only; cleared with the account. Session-only, not saved. */
    private var serverCatalog by mutableStateOf<YandexWaveCatalog?>(null)
    /** Chosen server values (group id to value id) and the seeds they add; not saved yet. */
    private var serverChoice by mutableStateOf<Map<String, String>>(emptyMap())
    private var waveServerSeeds by mutableStateOf<List<String>>(emptyList())
    private var waveFailure by mutableStateOf<MusicProviderFailure?>(null)

    private var createPlaylistOpen by mutableStateOf(false)
    private var collectionFilter by mutableStateOf("")

    /**
     * Starts «Моя волна»: opens a radio session and plays its first batch; the player asks the session for more tracks
     * as the queue runs low, so it never ends. A selection made while the session opens wins over the wave.
     */
    private fun startWave(context: Context, provider: MusicProvider) {
        val yandex = provider as? YandexMusicProvider ?: return
        if (waveStarting) return
        val mine = ++selectionGeneration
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
        onOpenCollection: ((String) -> Unit)?
    ) {
        val provider = libraryProvider
        if (provider == null || account == null) {
            item(key = "yandex-signin") { SignInCard(onSignIn) }
            return
        }
        item(key = "yandex-top") { Spacer(Modifier.height(8.dp)) }
        if (!account.hasSubscription) item(key = "yandex-no-subscription") {
            NoticeCard(stringResource(R.string.yandex_library_no_subscription))
        }
        if (account.hasSubscription) item(key = "yandex-wave") {
            val context = LocalContext.current
            val offered by YandexWaveResume.offered.collectAsStateWithLifecycle()
            val playback by PlaybackEngine.state.collectAsStateWithLifecycle()
            val waveTitle = stringResource(R.string.yandex_wave_title)
            // The radio is not a flow, so it is read on each playback change; the state flow drives recomposition.
            val waveActive = PlaybackEngine.activeRadio?.title == waveTitle && playback.item != null
            Column(Modifier.fillMaxWidth()) {
            val uid = (provider.state.value as? MusicProviderState.SignedIn)?.account?.uid.orEmpty()
            LaunchedEffect(uid) {
                waveSettings = YandexWaveSettingsStore.load(context, uid)
                serverCatalog = null
                serverChoice = YandexWaveSettingsStore.loadServerChoice(context, uid)
                waveServerSeeds = emptyList()
            }
            // DEV only: the server's settings groups are fetched when the sheet opens (or on sign-in) and cached per account.
            val devChannel = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
            LaunchedEffect(waveSettingsOpen, uid) {
                if (devChannel && (waveSettingsOpen || serverChoice.isNotEmpty()) && serverCatalog == null) {
                    val catalog = (provider as? YandexMusicProvider)?.waveSettingsCatalog()
                    if (catalog is ProviderResult.Success) {
                        serverCatalog = catalog.value
                        waveServerSeeds = catalog.value.seedsFor(serverChoice)
                    }
                }
            }
            WaveTile(
                starting = waveStarting,
                summary = waveSummary(context, waveSettings, serverCatalog, serverChoice),
                failure = waveFailure,
                resume = offered,
                active = waveActive,
                playing = waveActive && (playback.playing || playback.intentPlaying),
                onStart = if (onPlay != null) ({ startWave(context, provider) }) else null,
                onResume = { YandexWaveResume.resume() },
                onTogglePlayPause = { PlaybackEngine.togglePlayPause() },
                onSettings = { waveSettingsOpen = true },
            )
            Spacer(Modifier.height(12.dp))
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
                        // The playing track keeps playing; the upcoming ones change. On failure nothing is saved.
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
        // DEV only: the root landing page, read-only. It is the only entry to the landing screen for now.
        if (account.hasSubscription && updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta) {
            item(key = "yandex-landing-dev") {
                LandingEntryRow(onClick = { onOpenCollection?.invoke(YandexLandingRef.landing(YandexLandingRef.MAIN)) })
            }
            item(key = "yandex-wheel-dev") {
                Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter).padding(bottom = 10.dp)) {
                    MusicQuickTile(
                        icon = Icons.Rounded.Waves,
                        title = stringResource(R.string.yandex_wheel_entry),
                        count = null,
                        onClick = { onOpenCollection?.invoke(YandexWheelRef.MAIN) },
                    )
                }
            }
            item(key = "yandex-history-dev") {
                Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter).padding(bottom = 10.dp)) {
                    MusicQuickTile(
                        icon = Icons.Rounded.History,
                        title = stringResource(R.string.yandex_history_entry),
                        count = null,
                        onClick = { onOpenCollection?.invoke(YandexHistoryRef.MAIN) },
                    )
                }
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
            snapshot == null && libraryLoading -> item(key = "yandex-loading") { MusicLoadingSkeleton() }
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

    /** Likes, playlists, albums and the newest likes. Each row of a cover grid is its own lazy item. */
    private fun LazyListScope.libraryContent(
        snapshot: YandexLibrarySnapshot,
        provider: MusicProvider,
        columns: Int,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        onOpenCollection: ((String) -> Unit)?
    ) {
        val devWrites = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
        if (devWrites && (snapshot.playlists.isNotEmpty() || snapshot.albums.isNotEmpty())) {
            item(key = "yandex-collection-filter") {
                OutlinedTextField(
                    value = collectionFilter,
                    onValueChange = { collectionFilter = it },
                    placeholder = { Text(stringResource(R.string.yandex_collection_filter_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 6.dp),
                )
            }
        }
        val query = if (devWrites) collectionFilter.trim() else ""
        val visiblePlaylists = if (query.isEmpty()) snapshot.playlists else snapshot.playlists.filter {
            it.title.contains(query, ignoreCase = true) || (it.ownerName?.contains(query, ignoreCase = true) == true)
        }
        val visibleAlbums = if (query.isEmpty()) snapshot.albums else snapshot.albums.filter {
            it.title.contains(query, ignoreCase = true) || it.performer.contains(query, ignoreCase = true)
        }
        val likedCount = snapshot.likedIds.size
        if (likedCount > 0) item(key = "yandex-liked-tile") {
            LikedTile(
                count = likedCount,
                onOpen = {
                    if (onOpenCollection != null) onOpenCollection(YandexCollectionRef.LIKED)
                    else if (onPlay != null) playLiked(provider, snapshot.likedIds, onPlay)
                },
                onPlay = onPlay?.let { play -> { playLiked(provider, snapshot.likedIds, play) } }
            )
        }

        if (visiblePlaylists.isNotEmpty() || devWrites) {
            item(key = "yandex-playlists-heading") {
                Spacer(Modifier.height(8.dp))
                MusicGroupHeading(
                    title = stringResource(R.string.yandex_library_playlists),
                    actionLabel = if (devWrites) stringResource(R.string.yandex_playlist_create_action) else null,
                    onAction = { if (devWrites) createPlaylistOpen = true },
                )
            }
            if (visiblePlaylists.isNotEmpty()) {
                musicGridRows(key = "yandex-playlists", count = visiblePlaylists.size, columns = columns) { index ->
                    val playlist = visiblePlaylists[index]
                    MusicCoverCard(
                        title = playlist.title,
                        subtitle = if (playlist.isOwn || playlist.ownerName == null) {
                            pluralStringResource(R.plurals.music_track_count, playlist.trackCount, playlist.trackCount)
                        } else {
                            playlist.ownerName
                        },
                        onClick = {
                            if (onOpenCollection != null) onOpenCollection(YandexCollectionRef.playlist(playlist))
                            else if (onPlay != null) playPlaylist(provider, playlist, onPlay)
                        }
                    ) { modifier -> CoverSquare(playlist.coverUrl, modifier) }
                }
            }
        }

        if (visibleAlbums.isNotEmpty()) {
            item(key = "yandex-albums-heading") {
                Spacer(Modifier.height(8.dp))
                MusicGroupHeading(title = stringResource(R.string.yandex_library_albums))
            }
            musicGridRows(key = "yandex-albums", count = visibleAlbums.size, columns = columns) { index ->
                val album = visibleAlbums[index]
                MusicCoverCard(
                    title = album.title,
                    subtitle = listOfNotNull(album.performer.takeIf { it.isNotBlank() }, album.year?.toString())
                        .joinToString(" · ")
                        .ifBlank { null },
                    onClick = {
                        if (onOpenCollection != null) onOpenCollection(YandexCollectionRef.album(album.id))
                        else if (onPlay != null) playAlbum(provider, album, onPlay)
                    }
                ) { modifier -> CoverSquare(album.coverUrl, modifier) }
            }
        }

        if (snapshot.likedPreview.isNotEmpty()) {
            item(key = "yandex-liked-heading") {
                Spacer(Modifier.height(8.dp))
                MusicGroupHeading(
                    title = stringResource(R.string.yandex_library_liked),
                    actionLabel = if (onOpenCollection != null) stringResource(R.string.music_show_all) else null,
                    onAction = { onOpenCollection?.invoke(YandexCollectionRef.LIKED) }
                )
            }
            item(key = "yandex-liked-preview") {
                MusicCardColumn {
                    snapshot.likedPreview.forEachIndexed { index, track ->
                        ProviderTrackRow(
                            track = track,
                            onClick = if (onPlay != null && track.isAvailable) {
                                {
                                    // The preview is the head of the liked list: the queue goes on with the rest of it.
                                    if (snapshot.likedIds.size > snapshot.likedPreview.size) {
                                        playLiked(provider, snapshot.likedIds, onPlay, track.trackId)
                                    } else {
                                        startPlayback(snapshot.likedPreview, index, onPlay)
                                    }
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
    }

    /** The «Моя волна» card at the top of the tab: one tap starts an endless stream of recommendations. */
    @Composable
    private fun WaveTile(
        starting: Boolean,
        summary: String,
        failure: MusicProviderFailure?,
        resume: YandexWaveResume.Saved?,
        active: Boolean,
        playing: Boolean,
        onStart: (() -> Unit)?,
        onResume: () -> Unit,
        onTogglePlayPause: () -> Unit,
        onSettings: () -> Unit,
    ) {
        val palette = beyGramPalette()
        val subtitle = when {
            starting -> stringResource(R.string.yandex_wave_starting)
            active && playing -> stringResource(R.string.yandex_wave_now_playing)
            active -> stringResource(R.string.yandex_wave_paused)
            resume != null -> stringResource(R.string.yandex_wave_resume, resume.track.performer, resume.track.title)
            failure != null -> stringResource(waveFailureText(failure))
            else -> summary
        }
        val action: (() -> Unit)? = when {
            active -> onTogglePlayPause
            resume != null -> onResume
            else -> onStart
        }
        Box(
            Modifier.fillMaxWidth()
                .padding(horizontal = MusicScreenGutter)
                .height(WaveCardHeight)
                .musicCard()
                .background(palette.accentSoft.copy(alpha = 0.35f))
                .then(
                    if (action != null && !starting) {
                        Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.yandex_wave_play),
                            onClick = action
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            WaveBackdrop(
                color = palette.accent,
                secondary = palette.accentSoft,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier.align(Alignment.TopEnd).padding(14.dp).size(56.dp).clip(CircleShape).background(palette.accent),
                contentAlignment = Alignment.Center
            ) {
                if (starting) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = palette.onAccent, strokeWidth = 2.5.dp)
                } else {
                    Icon(
                        if (active && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null,
                        tint = palette.onAccent,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            IconButton(
                onClick = onSettings,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(palette.surface.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.yandex_wave_settings_open), tint = palette.textPrimary, modifier = Modifier.size(22.dp))
                }
            }
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                Text(
                    stringResource(R.string.yandex_wave_title),
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }


    private fun waveFailureText(failure: MusicProviderFailure): Int = when (failure) {
        MusicProviderFailure.Network -> R.string.yandex_error_network
        MusicProviderFailure.Unavailable, MusicProviderFailure.RateLimited -> R.string.yandex_error_unavailable
        MusicProviderFailure.SubscriptionRequired -> R.string.yandex_library_no_subscription
        else -> R.string.yandex_wave_failed
    }

    /** The wide «Мне нравится» tile: the count and a play button that starts the whole list. */
    @Composable
    private fun LikedTile(count: Int, onOpen: () -> Unit, onPlay: (() -> Unit)?) {
        val palette = beyGramPalette()
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = MusicScreenGutter)
                .heightIn(min = 76.dp)
                .musicCard()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(palette.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Favorite, null, tint = palette.accentInk, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.yandex_library_liked),
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    pluralStringResource(R.plurals.music_track_count, count, count),
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
            if (onPlay != null) FilledIconButton(
                onClick = onPlay,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = palette.accent)
            ) {
                Icon(Icons.Rounded.PlayArrow, stringResource(R.string.yandex_library_play), tint = palette.onAccent)
            }
        }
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
        var pendingShare by remember(text, uid) { mutableStateOf<PendingProviderLinkShare?>(null) }
        fun shareTrack(track: ProviderTrack) {
            val payload = providerTrackSharePayload(track) ?: return
            val source = shareSource
            if (source != null) pendingShare = PendingProviderLinkShare(payload, source)
            else if (!ProviderTracks.sharePublicText(context, payload.text, chooserTitle)) {
                Toast.makeText(context, R.string.share_external_unavailable, Toast.LENGTH_SHORT).show()
            }
        }

        // DEV only, and only on the full results: the carded preview keeps its track list.
        val devSections = limit == null && updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
        LaunchedEffect(text, uid, devSections) {
            if (provider == null || uid == null) clearSearch() else ensureSearch(provider, text, uid, devSections)
        }

        if (provider == null || !signedIn || text.isEmpty() || searchText != text || searchUid != uid) return
        val found = searchTracks
        val shown = if (limit != null) found?.take(limit) else found
        MusicSearchSection(
            title = stringResource(R.string.yandex_search_title),
            onMore = if (limit != null && found != null && found.size > limit) onMore else null,
            carded = limit != null
        ) {
            if (devSections) searchSections?.let { YandexSearchArtistsRow(it.artists, onOpenArtist = openArtist) }
            if (searchLoading) MusicSearchSkeletonRows()
            searchFailure?.let { MusicSearchMessage(stringResource(failureText(it))) }
            if (found != null && found.isEmpty()) MusicSearchMessage(stringResource(R.string.yandex_search_empty))
            shown?.forEachIndexed { index, track ->
                SearchTrackRow(
                    track = track,
                    onClick = if (onPlay != null && track.isAvailable) {
                        { startPlayback(found.orEmpty(), index, onPlay) }
                    } else {
                        null
                    },
                    onOpenAlbum = openAlbum,
                    onShare = ::shareTrack
                )
            }
            if (devSections) {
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
        pendingShare?.let { ShareProviderLinkDialog(it, onClose = { pendingShare = null }) }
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

    /** A search result with the track menu: play next, like, its album and its link. */
    @Composable
    private fun SearchTrackRow(
        track: ProviderTrack,
        onClick: (() -> Unit)?,
        onOpenAlbum: ((String) -> Unit)?,
        onShare: (ProviderTrack) -> Unit
    ) {
        val palette = beyGramPalette()
        var menu by remember(track.trackId) { mutableStateOf(false) }
        ProviderTrackRow(
            track = track,
            onClick = onClick,
            trailing = {
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.music_track_menu), tint = palette.textSecondary)
                    }
                    BeyGramPopover(expanded = menu, onDismissRequest = { menu = false }) {
                        ProviderTrackMenuItems(
                            track = track,
                            onDismiss = { menu = false },
                            showPlayNext = true,
                            onOpenAlbum = onOpenAlbum,
                            onShare = onShare
                        )
                    }
                }
            }
        )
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
    }
}
