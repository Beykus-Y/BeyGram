package com.beykus.beygram.ui.screens.music.soundcloud

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.soundcloud.SoundCloudMusicProvider
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicCollectionHeader
import com.beykus.beygram.ui.screens.music.MusicCoverCard
import com.beykus.beygram.ui.screens.music.MusicGroupHeading
import com.beykus.beygram.ui.screens.music.MusicLoadingSkeleton
import com.beykus.beygram.ui.screens.music.MusicPlaylistCoverFill
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicSearchMessage
import com.beykus.beygram.ui.screens.music.MusicSearchSection
import com.beykus.beygram.ui.screens.music.MusicSearchSkeletonRows
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
import com.beykus.beygram.ui.screens.music.ProviderMusicHost
import com.beykus.beygram.ui.screens.music.ProviderTrackMenuItems
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.musicGridRows
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Reference of a SoundCloud collection screen: a playlist, a system playlist or a user. */
internal object SoundCloudRef {
    private const val COLLECTION = "sc-collection|"
    private const val USER = "sc-user|"

    fun collection(kind: String): String = COLLECTION + kind
    fun user(userId: String): String = USER + userId

    fun parse(ref: String): String? = when {
        ref.startsWith(COLLECTION) -> ref.removePrefix(COLLECTION).takeIf { it.isNotBlank() }
        ref.startsWith(USER) -> "user:" + ref.removePrefix(USER)
        else -> null
    }
}

/**
 * SoundCloud in the music screens: its tab (trending and curated playlists), collection screens and search results.
 * SoundCloud works anonymously, so there is no sign-in card: the account is always the public catalog.
 */
class SoundCloudMusicHost : ProviderMusicHost {
    /** Requests run here, not in the composition, so a lazy item leaving the screen does not cancel or drop them. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var homeProvider: SoundCloudMusicProvider? = null
    private var trendingJob: Job? = null
    private var playlistsJob: Job? = null
    private var homeTracks by mutableStateOf(SoundCloudShelf<ProviderTrack>())
    private var homePlaylists by mutableStateOf(SoundCloudShelf<ProviderPlaylist>())

    /** Existing in-memory public shelf only. Reading it never starts, retries or subscribes to a network load. */
    internal fun cachedDiscoveriesFor(provider: SoundCloudMusicProvider?): List<ProviderTrack> =
        if (provider != null && homeProvider === provider) homeTracks.data.orEmpty() else emptyList()

    private var searchJob: Job? = null
    private var searchText by mutableStateOf("")
    private var searchTracks by mutableStateOf<List<ProviderTrack>?>(null)
    private var searchFailure by mutableStateOf<MusicProviderFailure?>(null)
    private var searchLoading by mutableStateOf(false)

    private fun loadTrending(force: Boolean) {
        val provider = homeProvider ?: return
        if (trendingJob?.isActive == true || (!force && homeTracks.requested)) return
        homeTracks = homeTracks.loading()
        trendingJob = scope.launch {
            homeTracks = homeTracks.complete(provider.trending(TRENDING_LIMIT))
        }
    }

    private fun loadPlaylists(force: Boolean) {
        val provider = homeProvider ?: return
        if (playlistsJob?.isActive == true || (!force && homePlaylists.requested)) return
        homePlaylists = homePlaylists.loading()
        playlistsJob = scope.launch {
            homePlaylists = homePlaylists.complete(provider.discoverPlaylists(PLAYLIST_LIMIT))
        }
    }

    private fun ensureSearch(provider: SoundCloudMusicProvider, text: String, force: Boolean = false) {
        if (text == searchText && (searchLoading || (!force && (searchTracks != null || searchFailure != null)))) return
        searchJob?.cancel()
        searchText = text
        searchTracks = null
        searchFailure = null
        searchLoading = text.isNotEmpty()
        if (text.isEmpty()) return
        searchJob = scope.launch {
            if (!force) delay(SEARCH_DEBOUNCE_MS)
            when (val result = provider.search(text, SEARCH_LIMIT)) {
                is ProviderResult.Success -> searchTracks = result.value
                is ProviderResult.Failure -> searchFailure = result.failure
            }
            searchLoading = false
        }
    }

    override fun isAvailable(context: Context): Boolean = MusicProviders.soundCloud(context) != null

    @Composable
    override fun tabLabel(): String = stringResource(R.string.soundcloud_tab_label)

    @Composable
    override fun isRefreshing(): Boolean =
        (homeTracks.inFlight || homePlaylists.inFlight) && (homeTracks.data != null || homePlaylists.data != null)

    override fun refresh() {
        loadTrending(force = true)
        loadPlaylists(force = true)
    }

    override fun albumRef(albumId: String): String = SoundCloudRef.collection("playlist:$albumId")

    override fun artistRef(artistId: String): String = SoundCloudRef.user(artistId)

    override fun playlistRef(playlist: ProviderPlaylist): String = SoundCloudRef.collection(playlist.kind)

    @Composable
    override fun CollectionScreen(ref: String, onBack: () -> Unit, onOpenCollection: (String) -> Unit) {
        val context = LocalContext.current
        val provider = remember(context) { MusicProviders.soundCloud(context) as? SoundCloudMusicProvider }
        SoundCloudCollectionScreen(ref = ref, provider = provider, onBack = onBack)
    }

    @Composable
    override fun rememberLibraryAccount(): MusicProviderAccount? {
        val context = LocalContext.current
        val provider = remember(context) { MusicProviders.soundCloud(context) }
        val soundCloud = provider as? SoundCloudMusicProvider
        LaunchedEffect(soundCloud) {
            if (soundCloud != null) {
                if (homeProvider !== soundCloud) {
                    trendingJob?.cancel()
                    playlistsJob?.cancel()
                    trendingJob = null
                    playlistsJob = null
                    homeTracks = SoundCloudShelf()
                    homePlaylists = SoundCloudShelf()
                }
                homeProvider = soundCloud
                loadTrending(force = false)
                loadPlaylists(force = false)
            }
        }
        val state by (provider?.state ?: SignedOutFallback).collectAsStateWithLifecycle()
        return (state as? MusicProviderState.SignedIn)?.account
    }

    override fun LazyListScope.libraryItems(
        account: MusicProviderAccount?,
        columns: Int,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        onSignIn: () -> Unit,
        onOpenCollection: ((String) -> Unit)?,
        topInset: Dp,
    ) {
        if (account == null) {
            item(key = "soundcloud-empty") { Spacer(Modifier.height(topInset + 8.dp)) }
            return
        }
        soundCloudHomeItems(
            tracks = homeTracks,
            playlists = homePlaylists,
            columns = columns,
            onPlay = onPlay,
            onOpenPlaylist = { onOpenCollection?.invoke(playlistRef(it)) },
            retryTracks = { loadTrending(force = true) },
            retryPlaylists = { loadPlaylists(force = true) },
            topInset = topInset,
        )
    }

    @Composable
    override fun SearchResults(
        query: String,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        limit: Int?,
        onMore: (() -> Unit)?,
    ) {
        val context = LocalContext.current
        val provider = remember(context) { MusicProviders.soundCloud(context) as? SoundCloudMusicProvider }
        val text = query.trim()
        LaunchedEffect(provider, text) {
            if (provider == null) {
                searchTracks = null
                searchFailure = null
                searchLoading = false
                searchText = ""
            } else {
                ensureSearch(provider, text)
            }
        }
        if (provider == null || text.isEmpty() || searchText != text) return
        val found = searchTracks
        val shown = if (limit != null) found?.take(limit) else found
        MusicSearchSection(
            title = stringResource(R.string.soundcloud_search_title),
            onMore = if (limit != null && found != null && found.size > limit) onMore else null,
            carded = limit != null,
        ) {
            if (searchLoading) MusicSearchSkeletonRows()
            searchFailure?.let { failure ->
                MusicRetryRow(
                    text = stringResource(soundCloudCatalogFailureLabel(failure)),
                    onRetry = { ensureSearch(provider, text, force = true) },
                )
            }
            if (found != null && found.isEmpty()) MusicSearchMessage(stringResource(R.string.soundcloud_search_empty))
            shown?.forEachIndexed { index, track ->
                SoundCloudTrackRow(
                    track = track,
                    onClick = if (onPlay != null && track.isAvailable) {
                        { onPlay(found.orEmpty(), index) }
                    } else {
                        null
                    },
                )
            }
        }
    }

    private companion object {
        const val TRENDING_LIMIT = 30
        const val PLAYLIST_LIMIT = 12
        const val SEARCH_LIMIT = 30
        const val SEARCH_DEBOUNCE_MS = 350L
        val SignedOutFallback = kotlinx.coroutines.flow.MutableStateFlow<MusicProviderState>(MusicProviderState.SignedOut)
    }
}

/** Independent shelves let a finished section show while the other is loading or failing. */
internal data class SoundCloudShelf<T>(
    val data: List<T>? = null,
    val failure: MusicProviderFailure? = null,
    val inFlight: Boolean = false,
) {
    val requested: Boolean get() = data != null || failure != null || inFlight

    fun loading() = copy(inFlight = true, failure = null)

    fun complete(result: ProviderResult<List<T>>): SoundCloudShelf<T> = when (result) {
        is ProviderResult.Success -> SoundCloudShelf(data = result.value)
        is ProviderResult.Failure -> copy(inFlight = false, failure = result.failure)
    }
}

internal fun LazyListScope.soundCloudHomeItems(
    tracks: SoundCloudShelf<ProviderTrack>,
    playlists: SoundCloudShelf<ProviderPlaylist>,
    columns: Int,
    onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
    onOpenPlaylist: (ProviderPlaylist) -> Unit,
    retryTracks: () -> Unit,
    retryPlaylists: () -> Unit,
    topInset: Dp,
) {
    item("soundcloud-top") {
        Spacer(Modifier.height(topInset + 8.dp))
        SoundCloudCatalogIntro()
    }
    item("soundcloud-tracks-title") { MusicGroupHeading(stringResource(R.string.soundcloud_home_trending)) }
    soundCloudStatus("tracks", tracks, retryTracks)
    val list = tracks.data.orEmpty()
    itemsIndexed(list, key = { _, track -> "soundcloud-home/${track.key}" }, contentType = { _, _ -> "soundcloud-track" }) { index, track ->
        SoundCloudTrackRow(track, onPlay?.let { play -> { play(list, index) } })
    }
    item("soundcloud-playlists-title") { MusicGroupHeading(stringResource(R.string.soundcloud_home_playlists)) }
    soundCloudStatus("playlists", playlists, retryPlaylists)
    val playlistList = playlists.data.orEmpty()
    musicGridRows(key = "soundcloud-playlists", count = playlistList.size, columns = columns) { index ->
        val playlist = playlistList[index]
        val cover = rememberProviderCover(playlist.coverUrl)
        MusicCoverCard(
            title = playlist.title,
            subtitle = playlist.ownerName,
            onClick = { onOpenPlaylist(playlist) },
        ) { modifier -> MusicPlaylistCoverFill(cover, modifier) }
    }
}

private fun LazyListScope.soundCloudStatus(key: String, shelf: SoundCloudShelf<*>, retry: () -> Unit) {
    val error = shelf.failure
    when {
        error != null -> item("soundcloud-$key-error") {
            MusicRetryRow(text = stringResource(soundCloudCatalogFailureLabel(error)), onRetry = retry)
        }
        shelf.data == null -> item("soundcloud-$key-loading") {
            Column(Modifier.testTag("soundcloud-$key-loading")) {
                MusicSearchMessage(stringResource(R.string.soundcloud_loading))
                MusicSearchSkeletonRows()
            }
        }
        shelf.data.isEmpty() -> item("soundcloud-$key-empty") {
            MusicSearchMessage(stringResource(R.string.soundcloud_empty))
        }
    }
}

@Composable
private fun SoundCloudCatalogIntro() {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val orange = Color(0xFFF27543)
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .glassCard(design, palette.surface2, orange, styledShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(styledShape(12.dp)).background(orange.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = palette.textPrimary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.soundcloud_tab_label),
                Modifier.semantics { heading() },
                color = palette.textPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(stringResource(R.string.soundcloud_catalog_hint), color = palette.textSecondary, fontSize = 13.sp)
        }
    }
}

private fun soundCloudCatalogFailureLabel(failure: MusicProviderFailure): Int = when (failure) {
    MusicProviderFailure.RateLimited -> R.string.soundcloud_rate_limited
    MusicProviderFailure.Network, MusicProviderFailure.Unavailable -> R.string.soundcloud_playback_network
    else -> R.string.soundcloud_load_failed
}

/** A SoundCloud track in the shared row with the track menu: play next and share its link. */
@Composable
internal fun SoundCloudTrackRow(
    track: ProviderTrack,
    onClick: (() -> Unit)?,
    number: Int? = null,
) {
    val palette = beyGramPalette()
    var menu by remember(track.key, LocalPlaybackAccountId.current) { mutableStateOf(false) }
    ProviderTrackRow(
        track = track,
        onClick = onClick,
        number = number,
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
                        onOpenAlbum = null,
                        showLike = false,
                    )
                }
            }
        },
    )
}

/** Full screen of one SoundCloud playlist or user: title, tracks and playback of the whole list. */
@Composable
private fun SoundCloudCollectionScreen(
    ref: String,
    provider: SoundCloudMusicProvider?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val kind = remember(ref) { SoundCloudRef.parse(ref) }
    var title by remember(ref) { mutableStateOf("SoundCloud") }
    var tracks by remember(ref) { mutableStateOf<List<ProviderTrack>?>(null) }
    var failure by remember(ref) { mutableStateOf<MusicProviderFailure?>(null) }
    var reloadToken by remember(ref) { mutableStateOf(0) }

    LaunchedEffect(ref, provider, reloadToken) {
        if (provider == null || kind == null) {
            failure = MusicProviderFailure.Unavailable
            return@LaunchedEffect
        }
        failure = null
        tracks = null
        when (val result = provider.collection(kind)) {
            is ProviderResult.Success -> {
                title = result.value.first
                tracks = result.value.second
            }
            is ProviderResult.Failure -> failure = result.failure
        }
    }

    MusicSubscreenScaffold(title = title, onBack = onBack, alwaysShowTitle = true) { insets ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            item(key = "soundcloud-collection-top") { Spacer(Modifier.height(insets.top + 8.dp)) }
            when {
                failure != null -> item(key = "soundcloud-collection-failed") {
                    MusicRetryRow(
                        text = stringResource(soundCloudCatalogFailureLabel(failure ?: MusicProviderFailure.Unknown)),
                        onRetry = { reloadToken += 1 },
                    )
                }
                tracks == null -> item(key = "soundcloud-collection-loading") { MusicLoadingSkeleton() }
                else -> {
                    val list = tracks.orEmpty()
                    item(key = "soundcloud-collection-header") {
                        MusicCollectionHeader(
                            title = title,
                            subtitle = stringResource(R.string.soundcloud_tab_label),
                            summary = stringResource(R.string.soundcloud_tracks_few, list.size),
                        ) { modifier -> MusicPlaylistCoverFill(null, modifier) }
                    }
                    if (list.isEmpty()) {
                        item(key = "soundcloud-collection-empty") {
                            MusicSearchMessage(stringResource(R.string.soundcloud_empty))
                        }
                    }
                    itemsIndexed(list, key = { _, track -> "sc-track-${track.key}" }) { index, track ->
                        SoundCloudTrackRow(
                            track = track,
                            onClick = { ProviderArtwork.playTracks(context, list, index) },
                            number = index + 1,
                        )
                    }
                }
            }
        }
    }
}
