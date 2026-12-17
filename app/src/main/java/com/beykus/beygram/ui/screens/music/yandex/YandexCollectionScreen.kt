package com.beykus.beygram.ui.screens.music.yandex

import android.widget.Toast

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.beykus.beygram.BeyGramApplication
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.data.music.provider.YANDEX_TRACK_KEY_PREFIX
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.updateChannelFor
import com.beykus.beygram.data.yandex.YandexChangeOutcome
import com.beykus.beygram.data.yandex.YandexLikeKind
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexPlaylistTrack
import com.beykus.beygram.data.yandex.YandexWave
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.playback.YandexTrackResolver
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import com.beykus.beygram.ui.screens.playback.rememberBottomPlayerBarVisible
import com.beykus.beygram.ui.screens.chat.openInBrowser
import com.beykus.beygram.ui.screens.music.MusicCollectionActions
import com.beykus.beygram.ui.screens.music.MusicCollectionHeader
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicGroupHeading
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicPlaylistCoverFill
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.PreviewNowBar
import com.beykus.beygram.ui.screens.music.ProviderTrackMenuItems
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.musicCollectionSummary
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.LocalPlaybackRepositorySource
import com.beykus.beygram.ui.screens.playback.PendingProviderLinkShare
import com.beykus.beygram.ui.screens.playback.ProviderLinkSharePayload
import com.beykus.beygram.ui.screens.playback.ShareProviderLinkDialog
import com.beykus.beygram.ui.screens.playback.providerAlbumSharePayload
import com.beykus.beygram.ui.screens.playback.providerPlaylistSharePayload
import com.beykus.beygram.ui.screens.playback.providerTrackSharePayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the header of a collection shows, known before the tracks or from them. */
private data class CollectionHead(val title: String, val subtitle: String, val coverUrl: String?, val count: Int?)

/** Liked tracks are loaded a page at a time as the list scrolls. */
private const val LIKED_PAGE = 50

/** Rows from the end at which the next liked page is asked for. */
private const val LIKED_PREFETCH = 15

/**
 * One Yandex collection: a playlist, an album or the whole liked list. Header with the cover, «Слушать» and
 * «Перемешать», then the tracks; an album numbers its tracks. Each row has a menu: play next, like, its album, share
 * the link. Nothing here forwards or exports a file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexCollectionScreen(
    ref: YandexCollectionRef,
    provider: MusicProvider?,
    snapshot: YandexLibrarySnapshot?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
    /** The playlist of a link this screen was opened by; used while the library has not loaded the playlist. */
    linkedPlaylist: ProviderPlaylist? = null,
    onLibraryChanged: () -> Unit = {},
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The queue extension of a liked tap outlives the screen, so it runs in the application scope.
    val appScope = remember(context) { (context.applicationContext as BeyGramApplication).applicationScope }
    val likedTitle = stringResource(R.string.yandex_library_liked)
    val playlistTitle = stringResource(R.string.yandex_library_playlists)
    val shareSource = LocalPlaybackRepositorySource.current
    val chooserTitle = stringResource(R.string.music_provider_share_link)
    var pendingShare by remember(ref) { mutableStateOf<PendingProviderLinkShare?>(null) }
    // Whether this screen's own action liked the album. The server's state is not read on open, so the first label is
    // «add»; a failed call leaves the state as it was.
    var albumLikedHere by remember(ref) { mutableStateOf(false) }
    val devWrites = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
    val matchedPlaylist = (ref as? YandexCollectionRef.Playlist)?.let { playlistRef ->
        snapshot?.playlists?.firstOrNull { it.isRefOf(playlistRef) } ?: linkedPlaylist
    }
    val currentUid = (provider as? YandexMusicProvider)?.accountIdentity()?.uid
    val isOwnPlaylist = (ref as? YandexCollectionRef.Playlist)?.let { playlistRef ->
        matchedPlaylist?.isOwn == true || (playlistRef.ownerUid == null && currentUid != null) || (currentUid != null && playlistRef.ownerUid == currentUid)
    } == true
    var playlistLikedHere by remember(ref) { mutableStateOf(matchedPlaylist?.let { !it.isOwn } == true && snapshot?.playlists?.any { it == matchedPlaylist } == true) }
    var editPlaylistOpen by remember(ref) { mutableStateOf(false) }
    var deletePlaylistOpen by remember(ref) { mutableStateOf(false) }
    var addTrackTarget by remember(ref) { mutableStateOf<ProviderTrack?>(null) }

    fun openShare(payload: ProviderLinkSharePayload?) {
        if (payload == null) return
        val source = shareSource
        if (source != null) pendingShare = PendingProviderLinkShare(payload, source)
        else if (!ProviderTracks.sharePublicText(context, payload.text, chooserTitle)) {
            Toast.makeText(context, R.string.share_external_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    var head by remember(ref) {
        mutableStateOf(
            when (ref) {
                YandexCollectionRef.Liked -> CollectionHead(likedTitle, "", null, snapshot?.likedIds?.size)
                is YandexCollectionRef.Playlist -> (snapshot?.playlists?.firstOrNull { it.isRefOf(ref) } ?: linkedPlaylist)
                    ?.let { CollectionHead(it.title, if (it.isOwn) "" else it.ownerName.orEmpty(), it.coverUrl, it.trackCount) }
                    ?: CollectionHead(playlistTitle, "", null, null)
                is YandexCollectionRef.Album -> snapshot?.albums?.firstOrNull { it.id == ref.id }
                    ?.let { album ->
                        CollectionHead(album.title, listOfNotNull(album.performer.takeIf { it.isNotBlank() }, album.year?.toString()).joinToString(" · "), album.coverUrl, album.trackCount)
                    }
                    ?: CollectionHead("", "", null, null)
            }
        )
    }
    // A playlist's uuid comes from the library snapshot or from the link it was opened by, so the menu never waits for the library.
    val playlistUuid = (ref as? YandexCollectionRef.Playlist)?.let { playlistRef ->
        (snapshot?.playlists?.firstOrNull { it.isRefOf(playlistRef) } ?: linkedPlaylist)?.uuid
    }
    var tracks by remember(ref) { mutableStateOf<List<ProviderTrack>>(emptyList()) }
    var discStarts by remember(ref) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    // Other versions/releases of this album the service lists; empty for playlists and the liked list.
    var relatedReleases by remember(ref) { mutableStateOf<List<ProviderAlbum>>(emptyList()) }
    var loading by remember(ref) { mutableStateOf(true) }
    var failure by remember(ref) { mutableStateOf<MusicProviderFailure?>(null) }
    // The liked list: every id at once, the tracks a page at a time.
    var likedIds by remember(ref) { mutableStateOf<List<String>?>(null) }
    // All liked tracks, loaded in the background after the first page; a tap queues the rest as soon as it has loaded.
    var allLiked by remember(ref) { mutableStateOf<LikedPreload<MusicProvider>?>(null) }
    // The queue extension of the latest liked tap. It may outlive the screen, because playback still waits for its rest.
    var extendJob by remember(ref) { mutableStateOf<Job?>(null) }
    var attempt by remember(ref) { mutableStateOf(0) }
    val devMetadata = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
    var infoTrack by remember(ref) { mutableStateOf<ProviderTrack?>(null) }

    /** Starts the whole-list load for [owner] and the liked [ids] it is given. */
    fun startLikedPreload(owner: MusicProvider, ids: List<String>): LikedPreload<MusicProvider> {
        // Likes the user changes while this load runs win over the state it fetched.
        val startedAt = ProviderTracks.likeRevision()
        return LikedPreload(
            scope = appScope,
            dispatcher = Dispatchers.IO,
            owner = owner,
            ids = ids.toList(),
            startedAt = startedAt,
            fetch = { likedIdsCopy -> loadAllLiked(owner, likedIdsCopy) },
            publish = { list -> ProviderTracks.remember(list, startedAt) },
        )
    }

    /** Retires a load made for another provider or other liked ids: its tracks never reach the cache or a queue. */
    fun retireStaleLikedPreload(owner: MusicProvider, ids: List<String>?) {
        val preload = allLiked ?: return
        if (preload.isStaleFor(owner, ids)) {
            preload.retire()
            allLiked = null
        }
    }

    // Leaving the screen stops the warm-up, unless a tap still waits for the rest of its list.
    DisposableEffect(ref) {
        onDispose {
            if (extendJob?.isActive != true) allLiked?.retire()
        }
    }

    LaunchedEffect(ref, provider, attempt) {
        if (provider == null) return@LaunchedEffect
        // A load made for another provider stops before anything is asked of the service.
        retireStaleLikedPreload(provider, null)
        loading = true
        failure = null
        relatedReleases = emptyList()
        val result: ProviderResult<List<ProviderTrack>> = withContext(Dispatchers.IO) {
            when (ref) {
                YandexCollectionRef.Liked -> {
                    val ids = snapshot?.likedIds?.takeIf { attempt == 0 }
                        ?: when (val fresh = provider.likedTrackIds()) {
                            is ProviderResult.Failure -> return@withContext fresh
                            is ProviderResult.Success -> fresh.value
                        }
                    // A load made for other liked ids stops before its tracks can reach the cache.
                    retireStaleLikedPreload(provider, ids)
                    likedIds = ids
                    ProviderTracks.rememberLikedIds(ids)
                    provider.tracks(ids.take(LIKED_PAGE))
                }
                is YandexCollectionRef.Playlist -> provider.playlistTracks(ref.kind, ref.ownerUid)
                is YandexCollectionRef.Album -> if (provider is YandexMusicProvider) {
                    when (val details = provider.albumDetails(ref.id)) {
                        is ProviderResult.Failure -> details
                        is ProviderResult.Success -> {
                            val d = details.value
                            val info = d.album
                            val meta = listOfNotNull(
                                info.performer.takeIf { it.isNotBlank() },
                                info.year?.toString(),
                                d.genre?.takeIf { it.isNotBlank() },
                                d.labels.takeIf { it.isNotEmpty() }?.joinToString(", "),
                            ).joinToString(" · ")
                            head = CollectionHead(info.title, meta, info.coverUrl, d.tracks.size)
                            if (d.volumes.size > 1) {
                                val starts = LinkedHashMap<Int, Int>()
                                var offset = 0
                                d.volumes.forEachIndexed { discIdx, discTracks ->
                                    starts[offset] = discIdx + 1
                                    offset += discTracks.size
                                }
                                discStarts = starts
                            } else {
                                discStarts = emptyMap()
                            }
                            relatedReleases = d.relatedReleases
                            ProviderResult.Success(d.tracks)
                        }
                    }
                } else when (val album = provider.album(ref.id)) {
                    is ProviderResult.Failure -> album
                    is ProviderResult.Success -> {
                        val info = album.value.album
                        head = CollectionHead(
                            info.title,
                            listOfNotNull(info.performer.takeIf { it.isNotBlank() }, info.year?.toString()).joinToString(" · "),
                            info.coverUrl,
                            album.value.tracks.size
                        )
                        ProviderResult.Success(album.value.tracks)
                    }
                }
            }
        }
        when (result) {
            is ProviderResult.Success -> {
                val list = if (ref == YandexCollectionRef.Liked) result.value.map { it.copy(liked = true) } else result.value
                ProviderTracks.remember(list)
                tracks = list
                if (ref == YandexCollectionRef.Liked) head = head.copy(count = likedIds?.size)
            }
            is ProviderResult.Failure -> failure = result.failure
        }
        loading = false
    }

    // The rest of the liked list loads once the first page shows, so a tap can queue it without waiting.
    LaunchedEffect(ref, provider, likedIds, loading) {
        val ids = likedIds
        if (ref != YandexCollectionRef.Liked || provider == null || loading || ids == null) return@LaunchedEffect
        retireStaleLikedPreload(provider, ids)
        if (ids.size <= tracks.size || allLiked != null) return@LaunchedEffect
        allLiked = startLikedPreload(provider, ids)
    }

    // Next liked page once the list nears its end.
    val listState = rememberLazyListState()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - LIKED_PREFETCH
        }
    }
    var pageLoading by remember(ref) { mutableStateOf(false) }
    // A page the service refused waits for the retry button, so a failing page is not asked for in a loop.
    var pageFailed by remember(ref) { mutableStateOf(false) }
    // The service returned an empty page: the rest of the ids has no tracks to show, so no page is asked again.
    var pagesDone by remember(ref) { mutableStateOf(false) }
    LaunchedEffect(ref, provider) {
        if (ref != YandexCollectionRef.Liked || provider == null) return@LaunchedEffect
        // Ready for a page: near the end, nothing loading and tracks left. Each finished page makes it false and then
        // true again while the end is still in view, so the next page follows.
        snapshotFlow {
            val ids = likedIds
            nearEnd && !loading && !pageLoading && !pageFailed && !pagesDone && failure == null && ids != null && tracks.size < ids.size
        }.distinctUntilChanged().filter { it }.collect {
            val ids = likedIds ?: return@collect
            pageLoading = true
            val next = withContext(Dispatchers.IO) { provider.tracks(ids.drop(tracks.size).take(LIKED_PAGE)) }
            if (next is ProviderResult.Success) {
                val page = next.value.map { it.copy(liked = true) }
                ProviderTracks.remember(page)
                if (page.isEmpty()) pagesDone = true else tracks = tracks + page
            } else {
                pageFailed = true
            }
            pageLoading = false
        }
    }

    // The latest tap wins: a shuffle still waiting for an earlier tap is dropped, and so is an earlier queue extension.
    var playJob by remember(ref) { mutableStateOf<Job?>(null) }

    /**
     * Plays from [index]. A tapped liked row starts at once with the tracks loaded so far, and the rest of the liked list
     * joins its queue when the whole list has loaded. A shuffle waits for the whole list, so its queue holds all of it.
     */
    fun play(index: Int, shuffle: Boolean) {
        playJob?.cancel()
        playJob = null
        extendJob?.cancel()
        extendJob = null
        val ids = likedIds
        if (ref != YandexCollectionRef.Liked || provider == null || ids == null || ids.size <= tracks.size) {
            startList(context, tracks, index, shuffle, collectionLaunchContext(ref))
            return
        }
        retireStaleLikedPreload(provider, ids)
        // The preload is reused; one that failed is started again.
        val preload = allLiked?.takeUnless { it.tracks.failedOrEmpty() } ?: startLikedPreload(provider, ids).also { allLiked = it }
        val loaded = tracks
        if (shuffle) {
            playJob = scope.launch {
                startList(context, preload.tracks.await() ?: loaded, 0, true, collectionLaunchContext(ref))
            }
            return
        }
        val tapped = loaded.getOrNull(index) ?: return
        // The tapped file downloads now; the player asks for the same key and reuses this download.
        if (tapped.isAvailable) {
            YandexTrackResolver.ensureConfigured(context)
            YandexTrackResolver.request(tapped.key)
        }
        val queued = loaded.drop(index).mapTo(HashSet()) { it.trackId }
        val headKeys = loaded.drop(index).filter { it.isAvailable }.map { it.key }
        // Not the screen scope: the rest still joins the queue after the screen is left. A later tap or list retires it.
        extendJob = appScope.launch(Dispatchers.Main.immediate) {
            playLikedTap(
                tappedId = tapped.trackId,
                headKeys = headKeys,
                queued = queued,
                startNow = {
                    if (startList(context, loaded, index, false, collectionLaunchContext(ref))) {
                        PlaybackEngine.state.value.queue.map { it.key } to PlaybackEngine.queueGeneration
                    } else {
                        emptyList<String>() to 0L
                    }
                },
                loadAll = { preload.tracks.await() },
                appendRest = { generation, rest ->
                    if (PlaybackEngine.appendYandexTracks(rest, generation)) ProviderTracks.remember(rest, preload.startedAt)
                },
            )
        }
    }

    val glassBackdrop = if (design.recordsGlassBackdrop) rememberGlassBackdrop() else null
    val bottomBarVisible = rememberBottomPlayerBarVisible(hideWhenImeVisible = true)
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier
            .glassScreenBackground(design, palette.screen)
            .then(if (glassBackdrop != null) Modifier.glassBackdropSource(glassBackdrop) else Modifier),
        containerColor = Color.Transparent,
        topBar = {
            MusicCollectionTopBar(
                title = head.title,
                onBack = onBack,
                actions = {
                    if (ref is YandexCollectionRef.Album) {
                        val menuTitle = head.title
                        val yandex = provider as? YandexMusicProvider
                        // The account like is a DEV-only write: prod builds never see the item or send the call.
                        val devLikes = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
                        YandexCollectionMenu(
                            menuKey = ref.id,
                            webLink = ProviderTracks.albumWebLink(ref.id),
                            waveLabel = if (yandex != null) stringResource(R.string.yandex_wave_album) else null,
                            likeLabel = if (yandex != null && devLikes) {
                                stringResource(
                                    if (albumLikedHere) R.string.yandex_collection_unlike_album
                                    else R.string.yandex_collection_like_album,
                                )
                            } else null,
                            onLike = yandex?.takeIf { devLikes }?.let { source ->
                                { _: android.content.Context ->
                                    val target = !albumLikedHere
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            source.setCollectionLiked(YandexLikeKind.ALBUM, ref.id, target)
                                        }
                                        if (result is ProviderResult.Success) albumLikedHere = target
                                    }
                                }
                            },
                            onWave = yandex?.let { source ->
                                { context: android.content.Context ->
                                    YandexWaveLauncher.start(
                                        context = context,
                                        provider = source,
                                        seeds = listOf(YandexWave.albumSeed(ref.id)),
                                        subtitle = context.getString(R.string.yandex_wave_source_album, menuTitle),
                                        startTrack = null,
                                        isCurrent = { true },
                                        onDone = {},
                                    )
                                }
                            },
                        ) { _, _ ->
                            openShare(providerAlbumSharePayload(menuTitle, ref.id, head.coverUrl))
                        }
                    }
                    playlistUuid?.let { uuid ->
                        val menuTitle = head.title
                        val yandex = provider as? YandexMusicProvider
                        val playlistRef = ref as? YandexCollectionRef.Playlist
                        // The seed is `playlist:<owner uid>_<kind>`; the owner comes from the library or the link.
                        val owner = playlistRef?.let { r ->
                            (snapshot?.playlists?.firstOrNull { it.isRefOf(r) } ?: linkedPlaylist)?.ownerUid ?: r.ownerUid
                        }
                        val kind = playlistRef?.kind
                        YandexCollectionMenu(
                            menuKey = uuid,
                            webLink = ProviderTracks.playlistWebLink(uuid),
                            waveLabel = if (yandex != null && owner != null && kind != null) stringResource(R.string.yandex_wave_playlist) else null,
                            likeLabel = if (yandex != null && devWrites && !isOwnPlaylist && owner != null && kind != null) {
                                stringResource(
                                    if (playlistLikedHere) R.string.yandex_collection_unlike_playlist
                                    else R.string.yandex_collection_like_playlist,
                                )
                            } else null,
                            onLike = yandex?.takeIf { devWrites && !isOwnPlaylist && owner != null && kind != null }?.let { source ->
                                { _: android.content.Context ->
                                    val target = !playlistLikedHere
                                    val id = YandexLikeKind.playlistId(owner!!, kind!!)
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            source.setCollectionLiked(YandexLikeKind.PLAYLIST, id, target)
                                        }
                                        if (result is ProviderResult.Success) {
                                            playlistLikedHere = target
                                            onLibraryChanged()
                                        }
                                    }
                                }
                            },
                            editLabel = if (yandex != null && devWrites && isOwnPlaylist && kind != null) {
                                stringResource(R.string.yandex_playlist_edit_action)
                            } else null,
                            onEdit = if (yandex != null && devWrites && isOwnPlaylist && kind != null) ({ editPlaylistOpen = true }) else null,
                            deleteLabel = if (yandex != null && devWrites && isOwnPlaylist && kind != null) {
                                stringResource(R.string.yandex_playlist_delete_action)
                            } else null,
                            onDelete = if (yandex != null && devWrites && isOwnPlaylist && kind != null) ({ deletePlaylistOpen = true }) else null,
                            onWave = if (yandex != null && owner != null && kind != null) ({ context: android.content.Context ->
                                YandexWaveLauncher.start(
                                    context = context,
                                    provider = yandex,
                                    seeds = listOf(YandexWave.playlistSeed(owner, kind)),
                                    subtitle = context.getString(R.string.yandex_wave_source_playlist, menuTitle),
                                    startTrack = null,
                                    isCurrent = { true },
                                    onDone = {},
                                )
                            }) else null,
                        ) { _, _ ->
                            openShare(providerPlaylistSharePayload(menuTitle, uuid, head.coverUrl))
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = PaddingValues(bottom = if (bottomBarVisible) 96.dp else 24.dp),
        ) {
            item(key = "header") {
                val count = head.count ?: tracks.size
                MusicCollectionHeader(
                    title = head.title,
                    subtitle = head.subtitle,
                    summary = if (loading && head.count == null) "" else musicCollectionSummary(
                        count,
                        if (tracks.size >= count) tracks.sumOf { it.durationMs } / 1_000L else 0L
                    )
                ) { modifier ->
                    MusicPlaylistCoverFill(
                        coverPath = rememberProviderCover(head.coverUrl),
                        modifier = modifier,
                        liked = ref == YandexCollectionRef.Liked
                    )
                }
            }
            item(key = "actions") {
                MusicCollectionActions(
                    enabled = tracks.any { it.isAvailable },
                    onPlay = { play(0, false) },
                    onShuffle = { play(0, true) }
                )
            }
            val error = failure
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                error != null -> item(key = "failure") {
                    MusicRetryRow(stringResource(R.string.music_collection_failed), onRetry = { attempt++ })
                }
                tracks.isEmpty() -> item(key = "empty") { MusicEmptyText(stringResource(R.string.yandex_library_empty)) }
                // One lazy item per row: a liked list of thousands composes only what is on screen, and the list
                // position tells when to load the next page.
                else -> itemsIndexed(tracks, key = { index, track -> "track-$index-${track.trackId}" }) { index, track ->
                    discStarts[index]?.let { discNumber ->
                        MusicGroupHeading(title = stringResource(R.string.yandex_album_disc, discNumber))
                    }
                    Box(Modifier.padding(horizontal = MusicScreenGutter)) {
                        TrackRowWithMenu(
                            track = track,
                            number = if (ref is YandexCollectionRef.Album) index + 1 else null,
                            inAlbum = (ref as? YandexCollectionRef.Album)?.id,
                            onClick = if (track.isAvailable) ({ play(index, false) }) else null,
                            onOpenCollection = onOpenCollection,
                            onShare = ::openShare,
                            onAddToPlaylist = if (devWrites && provider is YandexMusicProvider) ({ addTrackTarget = track }) else null,
                            onRemoveFromPlaylist = if (devWrites && isOwnPlaylist && provider is YandexMusicProvider && ref is YandexCollectionRef.Playlist) {
                                {
                                    scope.launch {
                                        val outcome = withContext(Dispatchers.IO) {
                                            provider.removeTrackFromPlaylist(ref.kind, track.trackId, index)
                                        }
                                        when (outcome) {
                                            is YandexChangeOutcome.Changed -> {
                                                attempt++
                                                onLibraryChanged()
                                            }
                                            YandexChangeOutcome.RevisionConflict -> {
                                                Toast.makeText(context, R.string.yandex_playlist_revision_conflict, Toast.LENGTH_SHORT).show()
                                                attempt++
                                            }
                                            is YandexChangeOutcome.Failed -> {
                                                Toast.makeText(context, R.string.yandex_playlist_write_error, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            } else null,
                            onTrackInfo = if (devMetadata && provider is YandexMusicProvider) ({ infoTrack = track }) else null,
                        )
                    }
                }
            }
            if (relatedReleases.isNotEmpty()) {
                item(key = "related-heading") {
                    MusicGroupHeading(title = stringResource(R.string.yandex_album_related))
                }
                item(key = "related") { ArtistAlbumCarousel(relatedReleases, onOpenCollection) }
            }
            if (pageLoading) item(key = "page-loading") { MusicLoadingRow() }
            if (pageFailed) item(key = "page-failure") {
                MusicRetryRow(stringResource(R.string.music_collection_failed), onRetry = { pageFailed = false })
            }
        }
    }
    CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)
        ) {
            PreviewNowBar()
            NowPlayingBar(bottomInset = true, floatingDock = design.usesGlassPanels)
        }
    }
    }
    pendingShare?.let { ShareProviderLinkDialog(it, onClose = { pendingShare = null }) }
    val yandexProvider = provider as? YandexMusicProvider
    val playlistKind = (ref as? YandexCollectionRef.Playlist)?.kind
    if (editPlaylistOpen && yandexProvider != null && playlistKind != null) {
        YandexEditPlaylistDialog(
            initialTitle = head.title,
            initialDescription = "",
            initialPublic = false,
            onConfirm = { newTitle, newDescription, isPublic ->
                editPlaylistOpen = false
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        val r1 = if (newTitle != head.title) yandexProvider.renamePlaylist(playlistKind, newTitle) else ProviderResult.Success(Unit)
                        val r2 = if (newDescription.isNotBlank()) yandexProvider.setPlaylistDescription(playlistKind, newDescription) else ProviderResult.Success(Unit)
                        val r3 = yandexProvider.setPlaylistVisibility(playlistKind, if (isPublic) "public" else "private")
                        r1 is ProviderResult.Success && r2 is ProviderResult.Success && r3 is ProviderResult.Success
                    }
                    if (ok) {
                        head = head.copy(title = newTitle)
                        onLibraryChanged()
                    } else {
                        Toast.makeText(context, R.string.yandex_playlist_write_error, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { editPlaylistOpen = false },
        )
    }
    if (deletePlaylistOpen && yandexProvider != null && playlistKind != null) {
        YandexDeletePlaylistDialog(
            title = head.title,
            onConfirm = {
                deletePlaylistOpen = false
                scope.launch {
                    val res = withContext(Dispatchers.IO) { yandexProvider.deletePlaylist(playlistKind) }
                    if (res is ProviderResult.Success) {
                        onLibraryChanged()
                        onBack()
                    } else {
                        Toast.makeText(context, R.string.yandex_playlist_write_error, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { deletePlaylistOpen = false },
        )
    }
    addTrackTarget?.let { targetTrack ->
        if (yandexProvider != null) {
            YandexAddToPlaylistDialog(
                playlists = snapshot?.playlists?.filter { it.isOwn }.orEmpty(),
                onPick = { playlist ->
                    addTrackTarget = null
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) {
                            yandexProvider.addTrackToPlaylist(
                                playlist.kind,
                                YandexPlaylistTrack(targetTrack.trackId, targetTrack.albumId),
                            )
                        }
                        when (outcome) {
                            is YandexChangeOutcome.Changed -> {
                                Toast.makeText(context, R.string.yandex_playlist_track_added, Toast.LENGTH_SHORT).show()
                                onLibraryChanged()
                            }
                            YandexChangeOutcome.RevisionConflict -> {
                                Toast.makeText(context, R.string.yandex_playlist_revision_conflict, Toast.LENGTH_SHORT).show()
                            }
                            is YandexChangeOutcome.Failed -> {
                                Toast.makeText(context, R.string.yandex_playlist_write_error, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onDismiss = { addTrackTarget = null },
            )
        }
    }
    infoTrack?.let { chosen ->
        val yandex = provider as? YandexMusicProvider
        if (yandex != null) {
            YandexTrackInfoSheet(track = chosen, provider = yandex, onDismiss = { infoTrack = null })
        }
    }
}

@Composable
private fun TrackRowWithMenu(
    track: ProviderTrack,
    number: Int?,
    inAlbum: String?,
    onClick: (() -> Unit)?,
    onOpenCollection: (String) -> Unit,
    onShare: (ProviderLinkSharePayload?) -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onTrackInfo: (() -> Unit)? = null,
) {
    val palette = beyGramPalette()
    var menu by remember(track.trackId) { mutableStateOf(false) }
    ProviderTrackRow(
        track = track,
        number = number,
        onClick = onClick,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.music_track_menu), tint = palette.textSecondary)
                    }
                    BeyGramPopover(expanded = menu, onDismissRequest = { menu = false }) {
                        if (onAddToPlaylist != null) {
                            BeyGramPopoverItem(
                                text = stringResource(R.string.yandex_playlist_add_track_action),
                                onClick = {
                                    menu = false
                                    onAddToPlaylist()
                                },
                            )
                        }
                        if (onRemoveFromPlaylist != null) {
                            BeyGramPopoverItem(
                                text = stringResource(R.string.yandex_playlist_remove_track_action),
                                onClick = {
                                    menu = false
                                    onRemoveFromPlaylist()
                                },
                            )
                        }
                        if (onTrackInfo != null) {
                            BeyGramPopoverItem(
                                text = stringResource(R.string.yandex_track_info_action),
                                onClick = {
                                    menu = false
                                    onTrackInfo()
                                },
                            )
                        }
                        ProviderTrackMenuItems(
                            track = track,
                            onDismiss = { menu = false },
                            showPlayNext = true,
                            // Inside its own album the entry would reopen the same screen.
                            onOpenAlbum = if (track.albumId != null && track.albumId != inAlbum) {
                                { albumId -> onOpenCollection(YandexCollectionRef.album(albumId)) }
                            } else {
                                null
                            },
                            onShare = { chosen -> onShare(providerTrackSharePayload(chosen)) }
                        )
                    }
                }
            }
        }
    )
}

/**
 * The overflow menu of an album or playlist screen: share its link through [onShare], or open its page in a browser.
 * [menuKey] keeps the open state apart for each collection.
 */
@Composable
private fun YandexCollectionMenu(
    menuKey: String,
    webLink: String,
    waveLabel: String? = null,
    onWave: ((android.content.Context) -> Unit)? = null,
    likeLabel: String? = null,
    onLike: ((android.content.Context) -> Unit)? = null,
    editLabel: String? = null,
    onEdit: (() -> Unit)? = null,
    deleteLabel: String? = null,
    onDelete: (() -> Unit)? = null,
    onShare: (android.content.Context, String) -> Unit,
) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    val shareLabel = stringResource(R.string.music_provider_share_link)
    var menu by remember(menuKey) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Rounded.MoreVert, stringResource(R.string.feature_more_actions), tint = palette.textPrimary)
        }
        BeyGramPopover(expanded = menu, onDismissRequest = { menu = false }) {
            if (likeLabel != null && onLike != null) BeyGramPopoverItem(
                text = likeLabel,
                onClick = {
                    menu = false
                    onLike(context)
                }
            )
            if (editLabel != null && onEdit != null) BeyGramPopoverItem(
                text = editLabel,
                onClick = {
                    menu = false
                    onEdit()
                }
            )
            if (deleteLabel != null && onDelete != null) BeyGramPopoverItem(
                text = deleteLabel,
                onClick = {
                    menu = false
                    onDelete()
                }
            )
            if (waveLabel != null && onWave != null) BeyGramPopoverItem(
                text = waveLabel,
                onClick = {
                    menu = false
                    onWave(context)
                }
            )
            BeyGramPopoverItem(
                text = shareLabel,
                onClick = {
                    menu = false
                    onShare(context, shareLabel)
                }
            )
            BeyGramPopoverItem(
                text = stringResource(R.string.music_open_in_browser),
                onClick = {
                    menu = false
                    openInBrowser(context, webLink)
                }
            )
        }
    }
}

/** Whether this playlist is the one a collection reference names: the account's own playlist, or one of its owner's. */
private fun ProviderPlaylist.isRefOf(ref: YandexCollectionRef.Playlist): Boolean =
    kind == ref.kind && (ref.ownerUid == null && isOwn || ownerUid == ref.ownerUid)

/**
 * Tracks of every liked id, in id order. Tracks already known are reused and the rest come in one request; ids the
 * service does not return are left out. Null when the request fails.
 */
private suspend fun loadAllLiked(provider: MusicProvider, ids: List<String>): List<ProviderTrack>? =
    try {
        collectAllLiked(provider, ids)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A failed request is not a crash: the tap then queues only the tracks loaded so far.
        null
    }

/** Whether a finished preload gave nothing, so a tap starts it again. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun Deferred<List<ProviderTrack>?>.failedOrEmpty(): Boolean =
    isCompleted && (getCompletionExceptionOrNull() != null || getCompleted() == null)

private suspend fun collectAllLiked(provider: MusicProvider, ids: List<String>): List<ProviderTrack>? {
    val known = ids.mapNotNull { ProviderTracks.byKey(YANDEX_TRACK_KEY_PREFIX + it) }
    val knownIds = known.mapTo(HashSet()) { it.trackId }
    val missing = ids.filter { it !in knownIds }
    val fetched = if (missing.isEmpty()) {
        emptyList()
    } else {
        when (val result = provider.tracks(missing)) {
            is ProviderResult.Failure -> return null
            is ProviderResult.Success -> result.value
        }
    }
    val byId = (known + fetched).associateBy { it.trackId }
    // Published by the preload that asked for them, and only while that load is still current.
    return ids.mapNotNull { byId[it]?.copy(liked = true) }
}

/** Starts [list] at [index], or shuffled when [shuffle] is set. Returns false when no track of it can play. */
private fun startList(
    context: android.content.Context,
    list: List<ProviderTrack>,
    index: Int,
    shuffle: Boolean,
    launch: PlaybackLaunchContext?,
): Boolean {
    val playable = list.filter { it.isAvailable }
    if (playable.isEmpty()) return false
    if (shuffle) {
        ProviderArtwork.playTracks(context, playable.shuffled(), 0, launch)
    } else {
        ProviderArtwork.playTracks(context, list, index, launch)
    }
    return true
}

/**
 * Where a track started from this collection is reported from (`from`). Liked tracks have no page name confirmed yet, so
 * they send none. A playlist with no owner uid is the user's own.
 */
private fun collectionLaunchContext(ref: YandexCollectionRef): PlaybackLaunchContext? = when (ref) {
    YandexCollectionRef.Liked -> null
    is YandexCollectionRef.Album -> PlaybackLaunchContext(page = "album", card = "track")
    is YandexCollectionRef.Playlist ->
        PlaybackLaunchContext(page = if (ref.ownerUid == null) "own_playlists" else "user_playlists", card = "track")
}

