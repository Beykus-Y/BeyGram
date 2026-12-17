package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexSearchArtist
import com.beykus.beygram.data.yandex.YandexSearchPage
import com.beykus.beygram.data.yandex.YandexSearchType
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.music.MusicCoverCard
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.musicGridRows
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext

/**
 * The `search:<type>:<query>` reference of a full search-category list. The type is a fixed wire word, so the query
 * after the second colon may itself contain colons. A plain string the shared navigation keeps, as for artists.
 */
internal object YandexSearchRef {
    private const val PREFIX = "search:"

    fun search(query: String, type: YandexSearchType): String = PREFIX + type.wire + ":" + query

    fun parse(ref: String): Pair<YandexSearchType, String>? {
        if (!ref.startsWith(PREFIX)) return null
        val rest = ref.removePrefix(PREFIX)
        val split = rest.indexOf(':')
        if (split < 0) return null
        val type = YandexSearchType.fromWire(rest.substring(0, split)) ?: return null
        return type to rest.substring(split + 1)
    }
}

/** Cap on items parsed per page; the service decides the real page size, reported back as `perPage`. */
private const val CATEGORY_PAGE_SIZE = 50

/** How close to the end the next page is asked for. */
private const val CATEGORY_PREFETCH = 6

private val CATEGORY_LAUNCH = PlaybackLaunchContext(page = "search", card = "track")

/**
 * The full, paginated results of one search category (DEV): every track, artist, album or playlist the service finds
 * for the query, a page at a time. A track plays from its row; an artist, album or playlist opens its own screen. A
 * failed page waits for a retry instead of looping. Read-only; the account comes from the provider's session.
 */
@Composable
internal fun YandexSearchCategoryScreen(
    query: String,
    type: YandexSearchType,
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = beyGramPalette()
    val yandex = provider as? YandexMusicProvider
    var attempt by remember(query, type) { mutableStateOf(0) }
    var loading by remember(query, type) { mutableStateOf(true) }
    var failure by remember(query, type) { mutableStateOf<MusicProviderFailure?>(null) }
    var tracks by remember(query, type) { mutableStateOf<List<ProviderTrack>>(emptyList()) }
    var artists by remember(query, type) { mutableStateOf<List<YandexSearchArtist>>(emptyList()) }
    var albums by remember(query, type) { mutableStateOf<List<ProviderAlbum>>(emptyList()) }
    var playlists by remember(query, type) { mutableStateOf<List<ProviderPlaylist>>(emptyList()) }
    var total by remember(query, type) { mutableStateOf(0) }
    var pageLoading by remember(query, type) { mutableStateOf(false) }
    var pageFailed by remember(query, type) { mutableStateOf(false) }
    var pagesDone by remember(query, type) { mutableStateOf(false) }
    // The next page index to ask for. The service's own perPage decides how many items a page holds, so the index is
    // counted explicitly rather than derived from the number of items shown.
    var nextPage by remember(query, type) { mutableStateOf(1) }

    val count = when (type) {
        YandexSearchType.TRACK -> tracks.size
        YandexSearchType.ARTIST -> artists.size
        YandexSearchType.ALBUM -> albums.size
        YandexSearchType.PLAYLIST -> playlists.size
    }

    fun absorb(page: YandexSearchPage, replace: Boolean) {
        total = page.total
        tracks = (if (replace) page.tracks else tracks + page.tracks).distinctBy { it.trackId }
        artists = (if (replace) page.artists else artists + page.artists).distinctBy { it.id }
        albums = (if (replace) page.albums else albums + page.albums).distinctBy { it.id }
        playlists = (if (replace) page.playlists else playlists + page.playlists)
            .distinctBy { "${it.ownerUid}:${it.kind}" }
        val newSize = when (type) {
            YandexSearchType.TRACK -> tracks.size
            YandexSearchType.ARTIST -> artists.size
            YandexSearchType.ALBUM -> albums.size
            YandexSearchType.PLAYLIST -> playlists.size
        }
        // An empty page, or everything the service counted, ends the pagination.
        val pageSize = when (type) {
            YandexSearchType.TRACK -> page.tracks.size
            YandexSearchType.ARTIST -> page.artists.size
            YandexSearchType.ALBUM -> page.albums.size
            YandexSearchType.PLAYLIST -> page.playlists.size
        }
        if (pageSize == 0 || (page.total > 0 && newSize >= page.total)) pagesDone = true
    }

    LaunchedEffect(query, type, yandex, attempt) {
        if (yandex == null || query.isBlank()) {
            loading = false
            failure = if (yandex == null) MusicProviderFailure.Unavailable else null
            return@LaunchedEffect
        }
        loading = true
        failure = null
        pagesDone = false
        pageFailed = false
        nextPage = 1
        when (val res = withContext(Dispatchers.IO) { yandex.searchCategory(query, type, page = 0, limit = CATEGORY_PAGE_SIZE) }) {
            is ProviderResult.Success -> absorb(res.value, replace = true)
            is ProviderResult.Failure -> failure = res.failure
        }
        loading = false
    }

    val listState = rememberLazyListState()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - CATEGORY_PREFETCH
        }
    }
    // The next page once the list nears its end and more may remain. A refused page waits for the retry. When the
    // service reports no total, paging continues until an empty page marks the end (pagesDone).
    LaunchedEffect(query, type, yandex) {
        if (yandex == null) return@LaunchedEffect
        snapshotFlow {
            nearEnd && !loading && !pageLoading && !pageFailed && !pagesDone && failure == null &&
                (total == 0 || count < total)
        }.distinctUntilChanged().filter { it }.collect {
            pageLoading = true
            val res = withContext(Dispatchers.IO) { yandex.searchCategory(query, type, page = nextPage, limit = CATEGORY_PAGE_SIZE) }
            if (res is ProviderResult.Success) {
                absorb(res.value, replace = false)
                nextPage += 1
            } else {
                pageFailed = true
            }
            pageLoading = false
        }
    }

    val title = stringResource(
        when (type) {
            YandexSearchType.TRACK -> R.string.yandex_search_section_tracks
            YandexSearchType.ARTIST -> R.string.yandex_search_section_artists
            YandexSearchType.ALBUM -> R.string.yandex_search_section_albums
            YandexSearchType.PLAYLIST -> R.string.yandex_search_section_playlists
        },
    )
    MusicSubscreenScaffold(title = title, onBack = onBack, listState = listState, alwaysShowTitle = true) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = insets.top + 8.dp, bottom = insets.bottom + 24.dp),
        ) {
            item(key = "query") {
                Text(
                    text = query,
                    color = palette.textSecondary,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 4.dp),
                )
            }
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failure != null -> item(key = "failure") {
                    MusicRetryRow(stringResource(R.string.yandex_search_sections_error), onRetry = { attempt += 1 })
                }
                count == 0 -> item(key = "empty") { MusicEmptyText(stringResource(R.string.yandex_search_empty)) }
                else -> when (type) {
                    YandexSearchType.TRACK -> itemsIndexed(tracks, key = { index, track -> "track-$index-${track.trackId}" }) { index, track ->
                        Box(Modifier.padding(horizontal = MusicScreenGutter)) {
                            ProviderTrackRow(
                                track = track,
                                onClick = if (track.isAvailable) {
                                    { ProviderArtwork.playTracks(context, tracks, index, CATEGORY_LAUNCH) }
                                } else null,
                            )
                        }
                    }
                    YandexSearchType.ARTIST -> musicGridRows("artist", artists.size, columns = 4) { idx ->
                        val artist = artists[idx]
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            CategoryArtistCell(artist) { onOpenCollection(YandexArtistRef.artist(artist.id)) }
                        }
                    }
                    YandexSearchType.ALBUM -> musicGridRows("album", albums.size, columns = 3) { idx ->
                        val album = albums[idx]
                        MusicCoverCard(
                            title = album.title,
                            subtitle = listOfNotNull(album.performer.takeIf { it.isNotBlank() }, album.year?.toString())
                                .joinToString(" · ").ifBlank { null },
                            onClick = { onOpenCollection(YandexCollectionRef.album(album.id)) },
                        ) { modifier -> CategoryCover(album.coverUrl, modifier) }
                    }
                    YandexSearchType.PLAYLIST -> musicGridRows("playlist", playlists.size, columns = 3) { idx ->
                        val playlist = playlists[idx]
                        MusicCoverCard(
                            title = playlist.title,
                            subtitle = playlist.ownerName
                                ?: playlist.trackCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.music_track_count, it, it) },
                            onClick = { onOpenCollection(YandexCollectionRef.playlist(playlist)) },
                        ) { modifier -> CategoryCover(playlist.coverUrl, modifier) }
                    }
                }
            }
            if (pageLoading) item(key = "page-loading") { MusicLoadingRow() }
            if (pageFailed) item(key = "page-failure") {
                MusicRetryRow(stringResource(R.string.yandex_search_sections_error), onRetry = { pageFailed = false })
            }
        }
    }
}

/** One artist in the category grid: a round photo when there is one, else the first letter, and the name under it. */
@Composable
private fun CategoryArtistCell(artist: YandexSearchArtist, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (artist.coverUrl != null) {
            TrackArtwork(
                artworkPath = rememberProviderCover(artist.coverUrl),
                audioPath = null,
                modifier = Modifier.size(72.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 28.dp,
                cornerRadius = 36.dp,
            )
        } else {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    artist.name.trim().take(1).uppercase(),
                    color = palette.accentInk,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            artist.name,
            color = palette.textPrimary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Square cover of an album or playlist card, with the same placeholder artwork as the other grids. */
@Composable
private fun CategoryCover(url: String?, modifier: Modifier) {
    val palette = beyGramPalette()
    TrackArtwork(
        artworkPath = rememberProviderCover(url),
        audioPath = null,
        modifier = modifier,
        background = palette.accentSoft,
        tint = palette.accentInk,
        symbolSize = 32.dp,
        cornerRadius = 14.dp,
    )
}