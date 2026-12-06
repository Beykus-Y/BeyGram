package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.updateChannelFor
import com.beykus.beygram.data.yandex.YandexLikeKind
import com.beykus.beygram.ui.components.BeyGramPopover
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.yandex.YandexArtistPage
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.shareYandexSubscriptionDiagnostics
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicAcousticStage
import com.beykus.beygram.ui.screens.music.MusicCardColumn
import com.beykus.beygram.ui.screens.music.MusicCollectionActions
import com.beykus.beygram.ui.screens.music.MusicCoverCard
import com.beykus.beygram.ui.screens.music.MusicEditorialSectionHeader
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.musicCard
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The `artist:<id>` reference of an artist page: a plain string the shared navigation keeps, as for collections. */
internal object YandexArtistRef {
    private const val PREFIX = "artist:"

    fun artist(id: String): String = PREFIX + id

    fun parseId(ref: String): String? =
        if (ref.startsWith(PREFIX)) ref.removePrefix(PREFIX).takeIf { it.isNotBlank() } else null
}

private const val ARTIST_LIMIT = 20
/** Where a track started from the artist page is reported from (`mobile-artist-track-default`). */
private val ARTIST_LAUNCH = PlaybackLaunchContext(page = "artist", card = "track")
private const val ALBUM_LIMIT = 200

/** The familiar tracks shown on the artist page. */
private const val FAMILIAR_LIMIT = 30

/** The popular tracks shown before «Show all». */
private const val POPULAR_PREVIEW = 5

/**
 * The artist page (DEV): popular tracks, albums and similar artists. An album opens its collection screen, a similar
 * artist opens this page again. A failed load shows a neutral message and a redacted diagnostics share. A tap on an
 * available popular track plays the popular list from that track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexArtistScreen(
    artistId: String,
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember(artistId) { mutableStateOf(0) }
    var loading by remember(artistId) { mutableStateOf(true) }
    var page by remember(artistId) { mutableStateOf<YandexArtistPage?>(null) }
    var failure by remember(artistId) { mutableStateOf<MusicProviderFailure?>(null) }
    var diagnosticsError by remember(artistId) { mutableStateOf<String?>(null) }
    // The full discography (studio + compilations), once it loads; the page's popular slices stay when it does not.
    var discography by remember(artistId) { mutableStateOf<List<ProviderAlbum>?>(null) }
    // Tracks of this artist the account already knows; empty when the service reports none.
    var familiar by remember(artistId) { mutableStateOf<List<ProviderTrack>>(emptyList()) }
    var showAllPopular by remember(artistId) { mutableStateOf(false) }
    var bioExpanded by remember(artistId) { mutableStateOf(false) }

    LaunchedEffect(artistId, provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null) {
            page = null
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        diagnosticsError = null
        discography = null
        familiar = emptyList()
        when (val result = withContext(Dispatchers.IO) { yandex.artistPage(artistId, ARTIST_LIMIT) }) {
            is ProviderResult.Success -> {
                page = result.value
                // Both discography lists are read so singles and compilations can be told apart by their release type.
                val direct = (withContext(Dispatchers.IO) { yandex.artistAlbums(artistId, ALBUM_LIMIT, "direct-albums") } as? ProviderResult.Success)?.value.orEmpty()
                val also = (withContext(Dispatchers.IO) { yandex.artistAlbums(artistId, ALBUM_LIMIT, "also-albums") } as? ProviderResult.Success)?.value.orEmpty()
                discography = (direct + also).distinctBy { it.id }.takeIf { it.isNotEmpty() }
                familiar = (withContext(Dispatchers.IO) { yandex.artistFamiliar(artistId, FAMILIAR_LIMIT) } as? ProviderResult.Success)?.value.orEmpty()
            }
            is ProviderResult.Failure -> {
                page = null
                failure = result.failure
            }
        }
        loading = false
    }

    val current = page
    val failed = failure
    // The whole discography when it loaded, else the page's popular slices. Grouped by the release type the service reports.
    val allAlbums = discography
        ?: ((current?.albums.orEmpty()) + (current?.alsoAlbums.orEmpty())).distinctBy { it.id }
    val singles = allAlbums.filter { it.type == "single" }
    val compilations = allAlbums.filter { it.type == "compilation" }
    val albums = allAlbums.filter { it.type != "single" && it.type != "compilation" }
    val devWrites = updateChannelFor(BuildConfig.APPLICATION_ID) == UpdateChannel.DevBeta
    var artistLikedHere by remember(artistId) { mutableStateOf(false) }
    var artistDislikedHere by remember(artistId) { mutableStateOf(false) }
    var artistMenuOpen by remember(artistId) { mutableStateOf(false) }
    // Counts and the failure name only: no ids, tokens or account data reach the share.
    val summary = "Artist page: failure ${failed?.name ?: "none"}, " +
        "popular tracks ${current?.popularTracks?.size ?: 0}, albums ${albums.size}, " +
        "similar artists ${current?.similarArtists?.size ?: 0}"

    val artistListState = rememberLazyListState()
    MusicSubscreenScaffold(
        title = current?.name ?: stringResource(R.string.yandex_artist_title),
        onBack = onBack,
        listState = artistListState,
        actions = {
            val yandex = provider as? YandexMusicProvider
            if (devWrites && yandex != null && current != null) {
                Box {
                    IconButton(onClick = { artistMenuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.feature_more_actions), tint = palette.textPrimary)
                    }
                    BeyGramPopover(expanded = artistMenuOpen, onDismissRequest = { artistMenuOpen = false }) {
                        BeyGramPopoverItem(
                            text = stringResource(
                                if (artistLikedHere) R.string.yandex_artist_unlike
                                else R.string.yandex_artist_like,
                            ),
                            onClick = {
                                artistMenuOpen = false
                                val target = !artistLikedHere
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        yandex.setCollectionLiked(YandexLikeKind.ARTIST, artistId, target)
                                    }
                                    if (res is ProviderResult.Success) artistLikedHere = target
                                }
                            },
                        )
                        BeyGramPopoverItem(
                            text = stringResource(
                                if (artistDislikedHere) R.string.yandex_artist_undislike
                                else R.string.yandex_artist_dislike,
                            ),
                            onClick = {
                                artistMenuOpen = false
                                val target = !artistDislikedHere
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        yandex.setArtistDisliked(artistId, target)
                                    }
                                    if (res is ProviderResult.Success) artistDislikedHere = target
                                }
                            },
                        )
                    }
                }
            }
        },
    ) { insets ->
        LazyColumn(
            state = artistListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            when {
                loading -> item(key = "loading") {
                    Spacer(Modifier.height(insets.top + 8.dp))
                    ArtistPageSkeleton()
                }
                failed != null -> {
                    item(key = "failure") {
                        Spacer(Modifier.height(insets.top + 8.dp))
                        MusicRetryRow(
                            text = stringResource(R.string.yandex_artist_error),
                            onRetry = { attempt += 1 },
                        )
                    }
                    item(key = "diagnostics") {
                        TextButton(onClick = {
                            scope.launch { diagnosticsError = shareYandexSubscriptionDiagnostics(context, summary) }
                        }) {
                            Text(stringResource(R.string.yandex_artist_diagnostics), color = palette.textSecondary)
                        }
                    }
                    diagnosticsError?.let { message ->
                        item(key = "diagnostics-error") {
                            Text(
                                message,
                                color = palette.danger,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                current != null -> {
                    item(key = "header") {
                        YandexArtistHeroHeader(
                            topInset = insets.top,
                            name = current.name,
                            listeners = current.listeners,
                            coverPath = rememberProviderCover(current.coverUrl),
                        )
                    }
                    if (current.popularTracks.isNotEmpty()) {
                        item(key = "actions") {
                            MusicCollectionActions(
                                enabled = current.popularTracks.any { it.isAvailable },
                                onPlay = {
                                    val start = current.popularTracks.indexOfFirst { it.isAvailable }
                                    if (start >= 0) ProviderArtwork.playTracks(context, current.popularTracks, start, ARTIST_LAUNCH)
                                },
                                onShuffle = {
                                    val playable = current.popularTracks.filter { it.isAvailable }
                                    if (playable.isNotEmpty()) ProviderArtwork.playTracks(context, playable.shuffled(), 0, ARTIST_LAUNCH)
                                },
                            )
                        }
                        val visiblePopular = if (showAllPopular) {
                            current.popularTracks
                        } else {
                            current.popularTracks.take(POPULAR_PREVIEW)
                        }
                        item(key = "popular-heading") {
                            MusicEditorialSectionHeader(
                                title = stringResource(R.string.yandex_artist_popular),
                                count = current.popularTracks.size,
                                actionLabel = if (current.popularTracks.size > POPULAR_PREVIEW) {
                                    stringResource(if (showAllPopular) R.string.yandex_artist_show_less else R.string.music_show_all)
                                } else {
                                    null
                                },
                                onAction = { showAllPopular = !showAllPopular },
                            )
                        }
                        item(key = "popular") {
                            MusicCardColumn {
                                visiblePopular.forEachIndexed { index, track ->
                                    // A tap plays the popular list from that track, as a collection does; unavailable rows do not play.
                                    // The visible list is a prefix of the full one, so the index is the same in both.
                                    ProviderTrackRow(
                                        track = track,
                                        onClick = if (track.isAvailable) {
                                            { ProviderArtwork.playTracks(context, current.popularTracks, index, ARTIST_LAUNCH) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (familiar.isNotEmpty()) {
                        item(key = "familiar-heading") {
                            MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_familiar), count = familiar.size)
                        }
                        item(key = "familiar") {
                            MusicCardColumn {
                                familiar.forEachIndexed { index, track ->
                                    ProviderTrackRow(
                                        track = track,
                                        onClick = if (track.isAvailable) {
                                            { ProviderArtwork.playTracks(context, familiar, index, ARTIST_LAUNCH) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                    val bio = current.bio
                    if (bio != null) {
                        item(key = "about") {
                            Column(Modifier.fillMaxWidth()) {
                                MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_about))
                                Text(
                                    bio,
                                    color = palette.textSecondary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                        .padding(horizontal = MusicScreenGutter)
                                        .musicCard()
                                        .clickable(onClick = { bioExpanded = !bioExpanded })
                                        .padding(14.dp),
                                )
                            }
                        }
                    }
                    if (albums.isNotEmpty()) {
                        item(key = "albums-heading") {
                            MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_albums), count = albums.size)
                        }
                        item(key = "albums") { ArtistAlbumCarousel(albums, onOpenCollection) }
                    }
                    if (singles.isNotEmpty()) {
                        item(key = "singles-heading") {
                            MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_singles), count = singles.size)
                        }
                        item(key = "singles") { ArtistAlbumCarousel(singles, onOpenCollection) }
                    }
                    if (compilations.isNotEmpty()) {
                        item(key = "compilations-heading") {
                            MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_compilations), count = compilations.size)
                        }
                        item(key = "compilations") { ArtistAlbumCarousel(compilations, onOpenCollection) }
                    }
                    if (current.playlists.isNotEmpty()) {
                        item(key = "playlists-heading") {
                            MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_playlists), count = current.playlists.size)
                        }
                        item(key = "playlists") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = MusicScreenGutter),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(current.playlists.distinctBy { "${it.ownerUid}:${it.kind}" }, key = { "pl-${it.ownerUid}:${it.kind}" }) { playlist ->
                                    Box(Modifier.width(144.dp)) {
                                        MusicCoverCard(
                                            title = playlist.title,
                                            subtitle = playlist.ownerName,
                                            onClick = { onOpenCollection(YandexCollectionRef.playlist(playlist)) },
                                        ) { modifier ->
                                            ArtistCover(playlist.coverUrl, modifier)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (current.similarArtists.isNotEmpty()) {
                        item(key = "similar-heading") {
                            MusicEditorialSectionHeader(title = stringResource(R.string.yandex_artist_similar), count = current.similarArtists.size)
                        }
                        item(key = "similar") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = MusicScreenGutter),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(current.similarArtists.distinctBy { it.id }, key = { "artist-${it.id}" }) { similar ->
                                    SimilarArtistChip(
                                        name = similar.name,
                                        coverUrl = similar.coverUrl,
                                        onClick = { onOpenCollection(YandexArtistRef.artist(similar.id)) },
                                    )
                                }
                            }
                        }
                    }
                    if (current.popularTracks.isEmpty() && familiar.isEmpty() && albums.isEmpty() &&
                        singles.isEmpty() && compilations.isEmpty() && current.similarArtists.isEmpty() &&
                        current.listeners == null && current.bio == null
                    ) {
                        item(key = "empty") { MusicEmptyText(stringResource(R.string.yandex_artist_empty)) }
                    }
                    item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
                }
                else -> Unit
            }
        }
    }
}

/** An album cover in the album row, with the same placeholder as the other covers. */
@Composable
private fun ArtistCover(url: String?, modifier: Modifier) {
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

/** A similar artist: a round photo when the service gives one, else an initial on the accent tile, and the name under it. */
@Composable
private fun SimilarArtistChip(name: String, coverUrl: String?, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Column(
        Modifier.width(88.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (coverUrl != null) {
            TrackArtwork(
                artworkPath = rememberProviderCover(coverUrl),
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
                    name.trim().take(1).uppercase(),
                    color = palette.accentInk,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            color = palette.textPrimary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One discography carousel (albums, singles or compilations): cover cards that open the album screen. */
@Composable
internal fun ArtistAlbumCarousel(albums: List<ProviderAlbum>, onOpenCollection: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = MusicScreenGutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums.distinctBy { it.id }, key = { "album-${it.id}" }) { album ->
            Box(Modifier.width(144.dp)) {
                val trackLine = album.trackCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.music_track_count, it, it) }
                MusicCoverCard(
                    title = album.title,
                    subtitle = album.year?.toString() ?: trackLine,
                    onClick = { onOpenCollection(YandexCollectionRef.album(album.id)) },
                ) { modifier ->
                    ArtistCover(album.coverUrl, modifier)
                }
            }
        }
    }
}

/** Gray stand-ins for the header, the actions and the rows while the artist page is read. */
@Composable
private fun ArtistPageSkeleton() {
    val palette = beyGramPalette()
    val block = palette.textSecondary.copy(alpha = 0.12f)
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(144.dp).clip(CircleShape).background(block))
        Spacer(Modifier.height(14.dp))
        Box(Modifier.width(160.dp).height(20.dp).clip(CircleShape).background(block))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.width(110.dp).height(12.dp).clip(CircleShape).background(block))
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(block))
            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(block))
        }
        Spacer(Modifier.height(20.dp))
        MusicCardColumn {
            repeat(4) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(block))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(CircleShape).background(block))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(CircleShape).background(block))
                    }
                }
            }
        }
    }
}

@Composable
internal fun YandexArtistHeroHeader(
    topInset: Dp,
    name: String,
    listeners: Long?,
    coverPath: String?,
    deterministicTimeSec: Float? = null,
) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f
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
            deterministicTimeSec = deterministicTimeSec ?: 1.5f,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = topInset + 14.dp, start = MusicScreenGutter, end = MusicScreenGutter, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(128.dp)
                    .shadow(12.dp, CircleShape, ambientColor = palette.accent)
                    .clip(CircleShape)
                    .border(2.dp, palette.accent.copy(alpha = 0.55f), CircleShape),
            ) {
                TrackArtwork(
                    artworkPath = coverPath,
                    audioPath = null,
                    modifier = Modifier.fillMaxSize(),
                    background = palette.accentSoft,
                    tint = palette.accentInk,
                    symbolSize = 48.dp,
                    cornerRadius = 64.dp,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = name,
                color = palette.textPrimary,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            listeners?.let { count ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.yandex_artist_listeners, NumberFormat.getInstance().format(count)),
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
