package com.beykus.beygram.ui.screens.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.music.MUSIC_FAVORITES_PLAYLIST_ID
import com.beykus.beygram.data.music.MusicLibraries
import com.beykus.beygram.data.music.MusicOutcome
import com.beykus.beygram.data.music.MusicPlaylist
import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.launch

/** Non-null only in the Debug-only, credential-free Advanced layout fixture. */
internal class AdvancedMusicPreviewHosts(
    val yandex: ProviderMusicHost,
    val soundCloud: ProviderMusicHost,
    val initialSource: MusicHomeSource,
)

/**
 * Music 2.0 Home Screen: full-bleed editorial & acoustic stage, unified floating glass chrome with inline
 * Telegram / Yandex source switch, single search trigger, high-density collections, and floating glass mini-player.
 */
@Composable
internal fun MyMusicScreen(
    accountId: String,
    telegram: TelegramRepository,
    onBack: () -> Unit,
    onSearch: (MusicHomeSource) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onProviderSignIn: () -> Unit = {},
    onOpenCollection: ((String) -> Unit)? = null,
    onOpenSettings: () -> Unit = {},
    /** The app tab dock owns the system bottom inset when Music is enabled as a root tab. */
    miniPlayerBottomInset: Boolean = true,
    previewProviderHosts: AdvancedMusicPreviewHosts? = null,
) {
    if (MusicHomeModeStore.observe() == MusicHomeMode.Simple) {
        key(accountId) {
            SimpleMusicDestination(accountId, telegram, onBack,
                onOpenSettings, onOpenPlaylist, miniPlayerBottomInset)
        }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val design = LocalDesignSystem.current
    val repository = remember(context) { MusicLibraries.get(context) }
    val storageError by repository.storageError.collectAsStateWithLifecycle()
    val library = rememberMusicLibrary(accountId)
    val nowMs = remember(library) { System.currentTimeMillis() }
    val favorites = remember(library) { library?.favorites?.tracks.orEmpty() }
    val recent = remember(library) { library?.let { recentTracks(it) }.orEmpty() }
    val playlists = remember(library) { library?.let { userPlaylists(it) }.orEmpty() }
    val collections = remember(library, nowMs) {
        library?.let { lib ->
            visibleSmartCollections(lib, nowMs).map { kind -> kind to kind.baseTracks(lib, nowMs).size }
        }.orEmpty()
    }
    var creating by remember { mutableStateOf(false) }

    fun playSection(collectionId: String, tracks: List<PlaylistTrack>, index: Int, shuffle: Boolean? = null) {
        scope.launch {
            playMusicPlaylist(context, telegram, accountId, syntheticPlaylist(collectionId, tracks), index, shuffle)
        }
    }

    val yandexHost = remember(context, previewProviderHosts) {
        previewProviderHosts?.yandex ?: ProviderMusicHosts.yandex()?.takeIf { it.isAvailable(context) }
    }
    val soundCloudHost = remember(context, previewProviderHosts) {
        previewProviderHosts?.soundCloud ?: ProviderMusicHosts.soundcloud()?.takeIf { it.isAvailable(context) }
    }
    var source by remember(context, previewProviderHosts) {
        mutableStateOf(previewProviderHosts?.initialSource ?: MusicHomeSourceStore.read(context))
    }
    val shownSource = source.whenAvailable(yandexHost != null, soundCloudHost != null)
    val providerHost = when (shownSource) {
        MusicHomeSource.Telegram -> null
        MusicHomeSource.Provider -> yandexHost
        MusicHomeSource.SoundCloud -> soundCloudHost
    }
    val providerAccount = providerHost?.rememberLibraryAccount()
    val providerTab = shownSource != MusicHomeSource.Telegram && providerHost != null
    // Start for the first Telegram visit, then keep file observation alive across source switches.
    // Leaving this screen or changing its account/repository drops the observation.
    val hasShownTelegram = remember(telegram, accountId) { mutableStateOf(false) }
    if (!providerTab) SideEffect { hasShownTelegram.value = true }
    val downloaded = if (!providerTab || hasShownTelegram.value) {
        key(telegram, accountId) {
            val candidates = remember(library, nowMs) {
                library?.let { MusicCollectionKind.Downloaded.baseTracks(it, nowMs) }.orEmpty()
            }
            rememberDownloadedTracks(telegram, accountId, candidates)
        }
    } else null
    val refreshing = providerHost?.isRefreshing() == true
    val allTelegramTracks = remember(favorites, recent) {
        (favorites + recent).distinctBy { it.trackKey }
    }

    MyMusicShell(
        showSourceSwitch = yandexHost != null || soundCloudHost != null,
        selectedSource = shownSource,
        providerLabel = yandexHost?.tabLabel().orEmpty(),
        soundCloudLabel = soundCloudHost?.tabLabel().orEmpty(),
        showSoundCloud = soundCloudHost != null,
        onSelectSource = { next ->
            source = next
            if (previewProviderHosts == null) MusicHomeSourceStore.write(context, next)
        },
        onBack = onBack,
        onSearch = { onSearch(shownSource) },
        onSettings = onOpenSettings,
        refreshEnabled = providerTab,
        refreshing = refreshing,
        onRefresh = { providerHost?.refresh() },
        bottomBar = {
            Column {
                PreviewNowBar()
                Box(
                    Modifier.fillMaxWidth()
                        .padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)
                        .testTag(if (miniPlayerBottomInset) MusicPlayerLocalInsetTag else MusicPlayerMainDockInsetTag)
                ) {
                    NowPlayingBar(
                        bottomInset = miniPlayerBottomInset,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            }
        },
    ) { insets, columns ->
        if (providerTab && providerHost != null) {
            with(providerHost) {
                libraryItems(
                    account = providerAccount,
                    columns = columns,
                    onPlay = { tracks, index -> ProviderArtwork.playTracks(context, tracks, index) },
                    onSignIn = onProviderSignIn,
                    onOpenCollection = onOpenCollection,
                    topInset = insets.top,
                )
            }
        } else {
            telegramMusicItems(
                topInset = insets.top,
                loading = library == null,
                storageError = storageError,
                favorites = favorites,
                recent = recent,
                downloadedCount = downloaded?.size,
                smartCollections = collections,
                playlists = playlists,
                coverForTrack = { track -> rememberTelegramTrackCover(telegram, accountId, track.origin) },
                onShuffleAll = if (allTelegramTracks.isNotEmpty()) {
                    { playSection(MUSIC_FAVORITES_PLAYLIST_ID, allTelegramTracks, 0, shuffle = true) }
                } else null,
                onCreatePlaylist = { creating = true },
                onOpenPlaylist = onOpenPlaylist,
                onPlayRecent = { index -> playSection(MusicCollectionKind.Recent.id, recent, index) },
            )
        }
    }

    if (creating) MusicTextDialog(
        title = stringResource(R.string.music_playlist_create),
        initial = "",
        label = stringResource(R.string.music_playlist_name),
        confirmText = stringResource(R.string.music_create),
        singleLine = true,
        allowBlank = false,
        onConfirm = { name ->
            creating = false
            scope.launch {
                when (val created = repository.createPlaylist(name)) {
                    is MusicOutcome.Failed -> context.reportMusicOutcome(created)
                    is MusicOutcome.Done -> onOpenPlaylist(created.value.id)
                }
            }
        },
        onDismiss = { creating = false },
    )
}

internal const val MusicPlayerLocalInsetTag = "music-player-local-navigation-inset"
internal const val MusicPlayerMainDockInsetTag = "music-player-main-dock-owns-inset"

/**
 * Pure UI shell shared by production [MyMusicScreen] and Roborazzi screenshot tests.
 */
@Composable
internal fun MyMusicShell(
    showSourceSwitch: Boolean,
    selectedSource: MusicHomeSource,
    providerLabel: String,
    onSelectSource: (MusicHomeSource) -> Unit,
    soundCloudLabel: String = "",
    showSoundCloud: Boolean = false,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    refreshEnabled: Boolean = false,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    bottomBar: (@Composable () -> Unit)? = null,
    items: LazyListScope.(insets: MusicScaffoldInsets, columns: Int) -> Unit,
) {
    val palette = beyGramPalette()
    val scrolledFraction by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    MusicGlassScaffold(
        modifier = Modifier.fillMaxSize().background(palette.screen),
        topBar = { onGlass ->
            MusicFloatingChromeBar(
                title = stringResource(R.string.music_library_title),
                scrolledFraction = scrolledFraction,
                showSourceSwitch = showSourceSwitch,
                selectedSource = selectedSource,
                providerLabel = providerLabel,
                soundCloudLabel = soundCloudLabel,
                showSoundCloud = showSoundCloud,
                onSelectSource = onSelectSource,
                onBack = onBack,
                onSearch = onSearch,
                onSettings = onSettings,
                onGlass = onGlass,
            )
        },
        bottomBar = bottomBar,
    ) { insets ->
        MusicRefreshBox(
            enabled = refreshEnabled,
            refreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = coverColumns(maxWidth)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
                ) {
                    items(insets, columns)
                }
            }
        }
    }
}

/**
 * Pure LazyList items for the Telegram tab, usable directly in production and in Roborazzi tests.
 */
internal fun LazyListScope.telegramMusicItems(
    topInset: Dp,
    loading: Boolean,
    storageError: Boolean,
    favorites: List<PlaylistTrack>,
    recent: List<PlaylistTrack>,
    downloadedCount: Int?,
    smartCollections: List<Pair<MusicCollectionKind, Int>>,
    playlists: List<MusicPlaylist>,
    coverForTrack: @Composable (PlaylistTrack) -> String?,
    onShuffleAll: (() -> Unit)?,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onPlayRecent: (Int) -> Unit,
) {
    if (loading) {
        item(key = "library-loading") {
            Spacer(Modifier.height(topInset + 8.dp))
            MusicLoadingSkeleton()
        }
        return
    }
    if (storageError) {
        item(key = "storage-error") {
            Spacer(Modifier.height(topInset + 4.dp))
            StorageErrorBanner()
        }
    }

    item(key = "telegram-hero") {
        val totalTracks = (favorites + recent).distinctBy { it.trackKey }.size
        val heroCovers = playlists.mapNotNull { it.coverPath }.take(3)
        TelegramEditorialHero(
            topInset = if (storageError) 8.dp else topInset,
            trackCount = totalTracks,
            coverPaths = heroCovers,
            onShuffle = onShuffleAll,
        )
    }

    item(key = "vault-strip") {
        val tiles = buildList {
            add(MusicTile(Icons.Rounded.Star, stringResource(R.string.music_favorites_title), favorites.size, MUSIC_FAVORITES_PLAYLIST_ID))
            add(MusicTile(Icons.Rounded.History, stringResource(R.string.music_section_recent), recent.size, MusicCollectionKind.Recent.id))
            add(MusicTile(Icons.Rounded.DownloadDone, stringResource(R.string.music_section_downloaded), downloadedCount, MusicCollectionKind.Downloaded.id))
            smartCollections.forEach { (kind, count) ->
                add(MusicTile(collectionIcon(kind), stringResource(musicCollectionTitleRes(kind)), count, kind.id))
            }
        }
        Spacer(Modifier.height(4.dp))
        MusicVaultStrip(count = tiles.size) { index ->
            val tile = tiles[index]
            MusicVaultPill(
                icon = tile.icon,
                title = tile.title,
                count = tile.count,
                onClick = { onOpenPlaylist(tile.routeId) },
            )
        }
    }

    item(key = "playlists-section") {
        val palette = beyGramPalette()
        var filterOpen by remember { mutableStateOf(false) }
        var filterQuery by remember { mutableStateOf("") }
        var playlistsExpanded by remember { mutableStateOf(false) }
        val visiblePlaylists = remember(playlists, filterQuery, filterOpen) {
            val q = if (filterOpen) filterQuery.trim() else ""
            if (q.isEmpty()) playlists else playlists.filter { it.title.contains(q, ignoreCase = true) }
        }
        val showExpandedGrid = playlistsExpanded || (filterOpen && filterQuery.isNotBlank())
        Column(Modifier.fillMaxWidth()) {
            MusicEditorialSectionHeader(
                title = stringResource(R.string.music_section_playlists),
                count = playlists.size,
                filterActive = filterOpen,
                onToggleFilter = if (playlists.size > 3) {
                    {
                        filterOpen = !filterOpen
                        if (!filterOpen) filterQuery = ""
                    }
                } else null,
                actionLabel = when {
                    playlistsExpanded -> stringResource(R.string.music_show_less)
                    playlists.isNotEmpty() -> stringResource(R.string.music_create)
                    else -> null
                },
                onAction = {
                    if (playlistsExpanded) playlistsExpanded = false else onCreatePlaylist()
                },
            )
            MusicInlineFilterBar(
                visible = filterOpen,
                query = filterQuery,
                onChange = { filterQuery = it },
                placeholder = stringResource(R.string.yandex_collection_filter_hint),
            )
            Spacer(Modifier.height(6.dp))
            if (showExpandedGrid && visiblePlaylists.isNotEmpty()) {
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
                                            MusicCompactAlbumCard(
                                                title = playlist.title,
                                                subtitle = pluralStringResource(R.plurals.music_track_count, playlist.tracks.size, playlist.tracks.size),
                                                onClick = { onOpenPlaylist(playlist.id) },
                                            ) { mod ->
                                                TrackArtwork(
                                                    artworkPath = playlist.coverPath,
                                                    audioPath = null,
                                                    modifier = mod,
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
                LazyRow(
                    contentPadding = PaddingValues(horizontal = MusicScreenGutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (playlists.isEmpty()) {
                        item(key = "tg-create-playlist") {
                            MusicShelfCoverCard(
                                title = stringResource(R.string.music_playlist_create),
                                subtitle = null,
                                onClick = onCreatePlaylist,
                            ) { modifier ->
                                Box(
                                    modifier
                                        .clip(styledShape(16.dp))
                                        .background(palette.accentSoft.copy(alpha = 0.72f))
                                        .border(1.dp, palette.accent.copy(alpha = 0.25f), styledShape(16.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Add, null, tint = palette.accentInk, modifier = Modifier.size(34.dp))
                                }
                            }
                        }
                    } else {
                        items(visiblePlaylists, key = { it.id }) { playlist ->
                            MusicShelfCoverCard(
                                title = playlist.title,
                                subtitle = pluralStringResource(R.plurals.music_track_count, playlist.tracks.size, playlist.tracks.size),
                                onClick = { onOpenPlaylist(playlist.id) },
                            ) { modifier ->
                                TrackArtwork(
                                    artworkPath = playlist.coverPath,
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
                            item(key = "tg-playlists-expand") {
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

    item(key = "recent-heading") {
        MusicEditorialSectionHeader(
            title = stringResource(R.string.music_section_recent),
            count = recent.size.takeIf { it > 0 },
            actionLabel = if (recent.isEmpty()) null else stringResource(R.string.music_show_all),
            onAction = { onOpenPlaylist(MusicCollectionKind.Recent.id) },
        )
    }

    item(key = "recent-card") {
        MusicCardColumn {
            if (recent.isEmpty()) {
                MusicEmptyText(stringResource(R.string.music_empty_recent))
            } else {
                recent.take(MUSIC_PREVIEW_ROWS).forEachIndexed { index, track ->
                    MusicTrackRow(
                        track = track,
                        unavailable = false,
                        onClick = { onPlayRecent(index) },
                        coverPath = coverForTrack(track),
                    )
                }
            }
        }
    }

    item(key = "local-only-note") {
        val palette = beyGramPalette()
        Text(
            text = stringResource(R.string.music_local_only_note),
            color = palette.textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp),
        )
    }
}

@Composable
internal fun TelegramEditorialHero(
    topInset: Dp,
    trackCount: Int,
    coverPaths: List<String>,
    onShuffle: (() -> Unit)?,
) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showVinylCollage = maxWidth >= 340.dp && density.fontScale < 1.5f
        Box(Modifier.fillMaxWidth()) {
            val auroraTertiary = lerp(palette.accent, if (darkTheme) Color(0xFF38BDF8) else Color(0xFFEC4899), 0.35f)
            MusicAcousticStage(
                primary = palette.accent,
                secondary = palette.accentSoft,
                tertiary = auroraTertiary,
                canvasColor = palette.screen,
                darkTheme = darkTheme,
                active = false,
                animate = false,
                deterministicTimeSec = 1.4f,
                modifier = Modifier.matchParentSize(),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = topInset + 14.dp, start = MusicScreenGutter, end = MusicScreenGutter, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.music_hero_eyebrow_telegram),
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.music_telegram_title),
                        color = palette.textPrimary,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pluralStringResource(R.plurals.music_track_count, trackCount, trackCount),
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val shuffleEnabled = onShuffle != null
                        Row(
                            Modifier
                                .heightIn(min = 42.dp)
                                .clip(CircleShape)
                                .background(if (shuffleEnabled) palette.accent else palette.surface2)
                                .then(if (shuffleEnabled) Modifier.clickable(role = Role.Button, onClick = onShuffle!!) else Modifier)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                null,
                                tint = if (shuffleEnabled) palette.onAccent else palette.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.player_shuffle),
                                color = if (shuffleEnabled) palette.onAccent else palette.textSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (showVinylCollage) {
                    Spacer(Modifier.width(12.dp))
                    VinylCrateFan(coverPaths = coverPaths)
                }
            }
        }
    }
}

@Composable
private fun VinylCrateFan(coverPaths: List<String>) {
    val palette = beyGramPalette()
    Box(Modifier.size(width = 112.dp, height = 112.dp), contentAlignment = Alignment.Center) {
        // Back vinyl disc
        Box(
            Modifier
                .size(86.dp)
                .offset(x = 12.dp, y = (-6).dp)
                .clip(CircleShape)
                .background(palette.surface2)
                .border(1.5.dp, palette.divider, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(palette.accentSoft))
        }
        // Secondary tilted sleeve
        Box(
            Modifier
                .size(74.dp)
                .offset(x = (-10).dp, y = 8.dp)
                .rotate(-8f)
                .shadow(4.dp, styledShape(14.dp))
                .clip(styledShape(14.dp))
                .background(palette.surface)
                .border(1.dp, palette.divider, styledShape(14.dp)),
        ) {
            TrackArtwork(
                artworkPath = coverPaths.getOrNull(1),
                audioPath = null,
                modifier = Modifier.fillMaxSize(),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 24.dp,
                cornerRadius = 14.dp,
            )
        }
        // Front primary sleeve
        Box(
            Modifier
                .size(80.dp)
                .offset(x = 4.dp, y = 4.dp)
                .rotate(4f)
                .shadow(8.dp, styledShape(16.dp))
                .clip(styledShape(16.dp))
                .background(palette.surface)
                .border(1.dp, palette.divider.copy(alpha = 0.8f), styledShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (coverPaths.isNotEmpty()) {
                TrackArtwork(
                    artworkPath = coverPaths.firstOrNull(),
                    audioPath = null,
                    modifier = Modifier.fillMaxSize(),
                    background = palette.accentSoft,
                    tint = palette.accentInk,
                    symbolSize = 28.dp,
                    cornerRadius = 16.dp,
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = palette.accentInk, modifier = Modifier.size(30.dp))
                }
            }
        }
    }
}

private data class MusicTile(val icon: ImageVector, val title: String, val count: Int?, val routeId: String)

private fun collectionIcon(kind: MusicCollectionKind): ImageVector = when (kind) {
    MusicCollectionKind.Recent -> Icons.Rounded.History
    MusicCollectionKind.Downloaded -> Icons.Rounded.DownloadDone
    MusicCollectionKind.Frequent -> Icons.Rounded.Whatshot
    MusicCollectionKind.Added -> Icons.Rounded.NewReleases
    MusicCollectionKind.Lately -> Icons.Rounded.Restore
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicRefreshBox(
    enabled: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    if (enabled) {
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = modifier) { content() }
    } else {
        Box(modifier) { content() }
    }
}

@Composable
private fun StorageErrorBanner() {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(styledShape(14.dp))
            .background(palette.warningSurface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WarningAmber, null, tint = palette.warningText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.music_storage_error),
            color = palette.warningText,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Full-width fallback for a narrow or large-text toolbar with three sources, also used by screenshot tests.
 */
@Composable
internal fun MusicSourceSwitch(
    selected: MusicHomeSource,
    providerLabel: String,
    onSelect: (MusicHomeSource) -> Unit,
    soundCloudLabel: String = "",
    showSoundCloud: Boolean = false,
) {
    val palette = beyGramPalette()
    val telegramLabel = stringResource(R.string.music_source_telegram)
    val options = buildList {
        add(MusicHomeSource.Telegram to telegramLabel)
        if (providerLabel.isNotBlank()) add(MusicHomeSource.Provider to providerLabel)
        if (showSoundCloud) add(MusicHomeSource.SoundCloud to soundCloudLabel)
    }
    val group = Modifier.fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 4.dp)
        .glassCard(LocalDesignSystem.current, palette.surface2, palette.textSecondary, styledShape(14.dp))
        .padding(4.dp)
        .selectableGroup()
    if (LocalDensity.current.fontScale >= 1.5f) {
        Column(group, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { (source, label) ->
                MusicSourceSegment(
                    label, selected == source, { onSelect(source) }, Modifier.fillMaxWidth(),
                    roomForSoundCloud = true, maxLines = 2,
                )
            }
        }
    } else {
        Row(group, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { (source, label) ->
                MusicSourceSegment(
                    label, selected == source, { onSelect(source) }, Modifier.weight(1f),
                    roomForSoundCloud = options.size > 2,
                )
            }
        }
    }
}

@Composable
private fun MusicSourceSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    roomForSoundCloud: Boolean,
    maxLines: Int = 1,
) {
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.TabSelect)
    val fill by animateColorAsState(
        if (selected) palette.accentSoft else palette.accentSoft.copy(alpha = 0f),
        animationSpec = motion.animationSpec(),
        label = "music-source-fill"
    )
    Box(
        modifier.heightIn(min = if (roomForSoundCloud) 48.dp else 40.dp)
            .clip(styledShape(11.dp))
            .background(fill)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = if (roomForSoundCloud) 6.dp else 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) palette.accentInk else palette.textSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 15.sp,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}
