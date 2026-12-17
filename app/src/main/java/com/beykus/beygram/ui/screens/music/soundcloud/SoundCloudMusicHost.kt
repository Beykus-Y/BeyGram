package com.beykus.beygram.ui.screens.music.soundcloud

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.data.soundcloud.SoundCloudMusicProvider
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.beyGramPalette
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
import kotlinx.coroutines.withContext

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

    private var appContext: Context? = null
    private var homeProvider: SoundCloudMusicProvider? = null
    private var homeJob: Job? = null
    private var homeLoading by mutableStateOf(false)
    private var homeFailed by mutableStateOf(false)
    private var homeTracks by mutableStateOf<List<ProviderTrack>?>(null)
    private var homePlaylists by mutableStateOf<List<ProviderPlaylist>?>(null)

    private var searchJob: Job? = null
    private var searchText by mutableStateOf("")
    private var searchTracks by mutableStateOf<List<ProviderTrack>?>(null)
    private var searchFailure by mutableStateOf<MusicProviderFailure?>(null)
    private var searchLoading by mutableStateOf(false)

    private fun ensureHome(context: Context, provider: SoundCloudMusicProvider, force: Boolean) {
        if (!force && (homeLoading || homeTracks != null)) return
        homeJob?.cancel()
        homeLoading = true
        homeFailed = false
        homeJob = scope.launch {
            val tracksResult = withContext(Dispatchers.IO) { provider.trending(TRENDING_LIMIT) }
            val playlistsResult = withContext(Dispatchers.IO) { provider.discoverPlaylists(PLAYLIST_LIMIT) }
            homeTracks = (tracksResult as? ProviderResult.Success)?.value.orEmpty()
            homePlaylists = (playlistsResult as? ProviderResult.Success)?.value.orEmpty()
            homeFailed = tracksResult is ProviderResult.Failure && playlistsResult is ProviderResult.Failure
            homeLoading = false
        }
    }

    private fun ensureSearch(provider: SoundCloudMusicProvider, text: String) {
        if (text == searchText && (searchLoading || searchTracks != null || searchFailure != null)) return
        searchJob?.cancel()
        searchText = text
        searchTracks = null
        searchFailure = null
        searchLoading = text.isNotEmpty()
        if (text.isEmpty()) return
        searchJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            when (val result = withContext(Dispatchers.IO) { provider.search(text, SEARCH_LIMIT) }) {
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
    override fun isRefreshing(): Boolean = homeLoading && homeTracks != null

    override fun refresh() {
        val context = appContext ?: return
        val provider = homeProvider ?: return
        ensureHome(context, provider, force = true)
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
                appContext = context.applicationContext
                homeProvider = soundCloud
                ensureHome(context.applicationContext, soundCloud, force = false)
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
        val tracks = homeTracks
        val playlists = homePlaylists
        if (tracks == null && playlists == null) {
            item(key = if (homeFailed) "soundcloud-failed" else "soundcloud-loading") {
                val appContext = LocalContext.current.applicationContext
                Spacer(Modifier.height(topInset + 8.dp))
                if (homeFailed) {
                    MusicRetryRow(
                        text = stringResource(R.string.soundcloud_load_failed),
                        onRetry = {
                            homeProvider?.let { provider -> ensureHome(appContext, provider, force = true) }
                        },
                    )
                } else {
                    MusicLoadingSkeleton()
                }
            }
            return
        }
        item(key = "soundcloud-top-inset") { Spacer(Modifier.height(topInset + 8.dp)) }
        val list = tracks.orEmpty()
        if (list.isNotEmpty()) {
            item(key = "soundcloud-trending") {
                MusicSearchSection(
                    title = stringResource(R.string.soundcloud_home_trending),
                    onMore = null,
                    carded = false,
                ) {
                    list.forEachIndexed { index, track ->
                        SoundCloudTrackRow(
                            track = track,
                            onClick = onPlay?.let { play -> { play(list, index) } },
                        )
                    }
                }
            }
        }
        val playlistList = playlists.orEmpty()
        if (playlistList.isNotEmpty()) {
            item(key = "soundcloud-playlists-head") {
                MusicGroupHeading(title = stringResource(R.string.soundcloud_home_playlists))
            }
            musicGridRows(key = "soundcloud-playlists", count = playlistList.size, columns = columns) { index ->
                val playlist = playlistList[index]
                val cover = rememberProviderCover(playlist.coverUrl)
                MusicCoverCard(
                    title = playlist.title,
                    subtitle = playlist.ownerName,
                    onClick = { onOpenCollection?.invoke(playlistRef(playlist)) },
                ) { modifier -> MusicPlaylistCoverFill(cover, modifier) }
            }
        }
        if (homeFailed && list.isEmpty() && playlistList.isEmpty()) {
            item(key = "soundcloud-refresh-failed") {
                val appContext = LocalContext.current.applicationContext
                MusicRetryRow(
                    text = stringResource(R.string.soundcloud_load_failed),
                    onRetry = {
                        homeProvider?.let { provider -> ensureHome(appContext, provider, force = true) }
                    },
                )
            }
        }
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
            searchFailure?.let { MusicSearchMessage(stringResource(R.string.soundcloud_load_failed)) }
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

/** A SoundCloud track in the shared row with the track menu: play next and share its link. */
@Composable
internal fun SoundCloudTrackRow(
    track: ProviderTrack,
    onClick: (() -> Unit)?,
    number: Int? = null,
) {
    val palette = beyGramPalette()
    var menu by remember(track.key) { mutableStateOf(false) }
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
    var failed by remember(ref) { mutableStateOf(false) }
    var reloadToken by remember(ref) { mutableStateOf(0) }

    LaunchedEffect(ref, provider, reloadToken) {
        if (provider == null || kind == null) {
            failed = true
            return@LaunchedEffect
        }
        failed = false
        tracks = null
        when (val result = withContext(Dispatchers.IO) { provider.collection(kind) }) {
            is ProviderResult.Success -> {
                title = result.value.first
                tracks = result.value.second
            }
            is ProviderResult.Failure -> failed = true
        }
    }

    MusicSubscreenScaffold(title = title, onBack = onBack, alwaysShowTitle = true) { insets ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            item(key = "soundcloud-collection-top") { Spacer(Modifier.height(insets.top + 8.dp)) }
            when {
                failed -> item(key = "soundcloud-collection-failed") {
                    MusicRetryRow(
                        text = stringResource(R.string.soundcloud_load_failed),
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
