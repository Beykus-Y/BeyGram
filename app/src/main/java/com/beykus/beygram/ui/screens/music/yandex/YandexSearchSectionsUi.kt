package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.yandex.YandexSearchArtist
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.music.MusicCoverCard
import com.beykus.beygram.ui.screens.music.MusicGroupHeading
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork

/** Artists of a search as a horizontal carousel of round avatars (DEV). Tapping one opens its page when [onOpenArtist] is set. */
@Composable
internal fun YandexSearchArtistsRow(
    artists: List<YandexSearchArtist>,
    onOpenArtist: ((String) -> Unit)?,
    onShowAll: (() -> Unit)? = null,
) {
    if (artists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicGroupHeading(
            title = stringResource(R.string.yandex_search_section_artists),
            actionLabel = if (onShowAll != null) stringResource(R.string.music_show_all) else null,
            onAction = { onShowAll?.invoke() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = MusicScreenGutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(artists.distinctBy { it.id }, key = { "search-artist-${it.id}" }) { artist ->
                SearchArtistAvatar(
                    artist = artist,
                    onClick = onOpenArtist?.let { open -> { open(artist.id) } }
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Albums of a search as a horizontal carousel of cover cards (DEV). Tapping one opens the album. */
@Composable
internal fun YandexSearchAlbumsRow(
    albums: List<ProviderAlbum>,
    onOpenAlbum: ((String) -> Unit)?,
    onShowAll: (() -> Unit)? = null,
) {
    if (albums.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicGroupHeading(
            title = stringResource(R.string.yandex_search_section_albums),
            actionLabel = if (onShowAll != null) stringResource(R.string.music_show_all) else null,
            onAction = { onShowAll?.invoke() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = MusicScreenGutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(albums.distinctBy { it.id }, key = { "search-album-${it.id}" }) { album ->
                Box(Modifier.width(132.dp)) {
                    MusicCoverCard(
                        title = album.title,
                        subtitle = listOfNotNull(album.performer.takeIf { it.isNotBlank() }, album.year?.toString())
                            .joinToString(" · ")
                            .ifBlank { null },
                        onClick = { onOpenAlbum?.invoke(album.id) }
                    ) { modifier -> SearchCover(album.coverUrl, modifier) }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Playlists of a search as a horizontal carousel of cover cards (DEV). Tapping one opens the playlist. */
@Composable
internal fun YandexSearchPlaylistsRow(
    playlists: List<ProviderPlaylist>,
    onOpenPlaylist: ((ProviderPlaylist) -> Unit)?,
    onShowAll: (() -> Unit)? = null,
) {
    if (playlists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicGroupHeading(
            title = stringResource(R.string.yandex_search_section_playlists),
            actionLabel = if (onShowAll != null) stringResource(R.string.music_show_all) else null,
            onAction = { onShowAll?.invoke() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = MusicScreenGutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(playlists.distinctBy { "${it.ownerUid}-${it.kind}" }, key = { "search-playlist-${it.ownerUid}-${it.kind}" }) { playlist ->
                Box(Modifier.width(132.dp)) {
                    MusicCoverCard(
                        title = playlist.title,
                        subtitle = playlist.ownerName
                            ?: playlist.trackCount.takeIf { it > 0 }?.let {
                                pluralStringResource(R.plurals.music_track_count, it, it)
                            },
                        onClick = { onOpenPlaylist?.invoke(playlist) }
                    ) { modifier -> SearchCover(playlist.coverUrl, modifier) }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Round avatar of an artist: the cover when there is one, else the first letter of the name. */
@Composable
private fun SearchArtistAvatar(artist: YandexSearchArtist, onClick: (() -> Unit)?) {
    val palette = beyGramPalette()
    Column(
        Modifier
            .width(88.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (artist.coverUrl != null) {
            TrackArtwork(
                artworkPath = rememberProviderCover(artist.coverUrl),
                audioPath = null,
                modifier = Modifier.size(72.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 28.dp,
                cornerRadius = 36.dp
            )
        } else {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(palette.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    artist.name.trim().take(1).uppercase(),
                    color = palette.accentInk,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold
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
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Square cover of an album or playlist card, with the same placeholder artwork as the library grids. */
@Composable
private fun SearchCover(url: String?, modifier: Modifier) {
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
