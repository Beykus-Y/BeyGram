package com.beykus.beygram.ui.screens.music

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.ui.components.BeyGramPopoverItem
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.ui.components.beyGramPalette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderCovers
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderWaves
import com.beykus.beygram.playback.ProviderPreview
import com.beykus.beygram.playback.ProviderPreviewState
import com.beykus.beygram.playback.KaraokePlayback
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.playback.PlaybackEngine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The cached file of a source cover, or null while it downloads or when there is none. A cover this process already
 * downloaded is returned on the first frame of the request, so switching to a track whose cover is ready does not
 * render one frame without it.
 */
@Composable
internal fun rememberProviderCover(url: String?): String? {
    val context = LocalContext.current
    var path by remember(url) {
        mutableStateOf(url?.takeIf { it.isNotBlank() }?.let(ProviderCovers::cachedPath))
    }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            path = null
            return@LaunchedEffect
        }
        ProviderArtwork.watch(context)
        // The effect is cancelled when the row asks for another cover, so a slower answer cannot overwrite the newer one.
        path = ProviderCovers.file(context, url)?.absolutePath
    }
    return path
}

/** A track of an optional music source in the shared row: its cover (or [number] in an album), title, artists and length. */
@Composable
internal fun ProviderTrackRow(
    track: ProviderTrack,
    onClick: (() -> Unit)?,
    trailing: @Composable () -> Unit = {},
    number: Int? = null
) {
    val context = LocalContext.current
    val current = rememberIsCurrentItem(track.key)
    val preview by ProviderPreview.state.collectAsStateWithLifecycle()
    val previewing = when (val state = preview) {
        is ProviderPreviewState.Playing -> state.track.trackId == track.trackId
        is ProviderPreviewState.Loading -> state.track.trackId == track.trackId
        else -> false
    }
    val canPreview = number == null && track.isAvailable && !current &&
        ProviderSpecialAudio.SMART_PREVIEW in track.specialAudio
    MusicTrackRowLayout(
        title = track.title,
        subtitle = if (track.isAvailable) track.performer else stringResource(R.string.music_unavailable),
        durationSeconds = (track.durationMs / 1_000L).toInt(),
        coverPath = if (number == null) rememberProviderCover(track.coverUrl) else null,
        unavailable = !track.isAvailable,
        current = current,
        onClick = onClick,
        trailing = trailing,
        number = number,
        previewing = previewing,
        onPreview = if (canPreview) ({ ProviderPreview.toggle(context, track) }) else null,
    )
}

/** Opens the album screen of a source track by its album id, for the player menu. Null where no album can open. */
val LocalOpenProviderAlbum = compositionLocalOf<((String) -> Unit)?> { null }

/** Opens the artist page of a search result by its artist id. Null where no artist page can open. */
val LocalOpenProviderArtist = compositionLocalOf<((String) -> Unit)?> { null }

/** Opens a source playlist's screen from a search result. Null where no playlist screen can open. */
val LocalOpenProviderPlaylist = compositionLocalOf<((ProviderPlaylist) -> Unit)?> { null }

/**
 * Menu entries for one source track, shared by the collection screens and the player: play next, like or unlike,
 * open its album and share its link. The link is the only way a source track leaves the app; the file never does.
 * [onDismiss] closes the menu before the action runs. [showPlayNext] is off in the player, whose track already plays.
 */
@Composable
internal fun ProviderTrackMenuItems(
    track: ProviderTrack,
    onDismiss: () -> Unit,
    showPlayNext: Boolean,
    onOpenAlbum: ((String) -> Unit)?,
    showLike: Boolean = true,
    showShare: Boolean = true,
    /** Hand off a snapshot to a screen-level share host before the popover is dismissed. */
    onShare: ((ProviderTrack) -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = beyGramPalette()
    val likes by ProviderTracks.liked.collectAsStateWithLifecycle()
    val listKnown by ProviderTracks.likedListKnown.collectAsStateWithLifecycle()
    // Unknown until the liked list of the account was read: no toggle is offered that could do the opposite.
    val liked = likes[track.trackId] ?: track.liked ?: false.takeIf { listKnown }
    val failed = stringResource(R.string.music_provider_like_failed)
    val chooser = stringResource(R.string.music_provider_share_link)
    val soundCloud = track.source == ProviderSource.SoundCloud
    val owner = LocalPlaybackAccountId.current
    fun soundCloudQueueGeneration() = PlaybackEngine.queueGeneration.takeIf {
        PlaybackEngine.canQueueSoundCloudNextFromUi(track.key, owner)
    }
    val menuGeneration = if (showPlayNext && track.isAvailable && soundCloud) {
        val availability = remember(track.key, owner) {
            PlaybackEngine.state.map { soundCloudQueueGeneration() }.distinctUntilChanged()
        }
        val generation by availability.collectAsStateWithLifecycle(initialValue = soundCloudQueueGeneration())
        generation
    } else null
    if (showPlayNext && track.isAvailable && (!soundCloud || menuGeneration != null)) BeyGramPopoverItem(
        text = stringResource(R.string.queue_play_next),
        leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, tint = palette.textSecondary) },
        onClick = {
            onDismiss()
            if (!soundCloud) {
                ProviderTracks.playNext(context, track)
            } else if (menuGeneration != null && PlaybackEngine.queueSoundCloudNextFromUi(track, owner, menuGeneration)) {
                ProviderArtwork.watch(context)
            } else {
                // A stale menu callback never starts playback or edits a replacement queue.
                Toast.makeText(context, R.string.music_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    )
    if (showLike && liked != null && track.source == com.beykus.beygram.data.music.provider.ProviderSource.Yandex) BeyGramPopoverItem(
        text = stringResource(if (liked) R.string.music_provider_unlike else R.string.music_provider_like),
        leadingIcon = {
            Icon(
                if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                null,
                tint = if (liked) palette.accent else palette.textSecondary
            )
        },
        onClick = {
            onDismiss()
            // Runs outside the menu, which leaves the composition at once; a failure still rolls back and is shown.
            ProviderTracks.setLikedInBackground(context, track, !liked) {
                Toast.makeText(context.applicationContext, failed, Toast.LENGTH_SHORT).show()
            }
        }
    )
    val isYandexTrack = track.source == com.beykus.beygram.data.music.provider.ProviderSource.Yandex
    val startWave = ProviderWaves.fromTrack
    if (isYandexTrack && startWave != null && track.isAvailable) BeyGramPopoverItem(
        text = stringResource(R.string.music_provider_wave_track),
        leadingIcon = { Icon(Icons.Rounded.Radio, null, tint = palette.textSecondary) },
        onClick = {
            onDismiss()
            startWave(context, track)
        }
    )
    if (track.isAvailable && ProviderSpecialAudio.SMART_PREVIEW in track.specialAudio) {
        val preview by ProviderPreview.state.collectAsStateWithLifecycle()
        val previewing = when (val current = preview) {
            is ProviderPreviewState.Playing -> current.track.trackId == track.trackId
            is ProviderPreviewState.Loading -> current.track.trackId == track.trackId
            else -> false
        }
        BeyGramPopoverItem(
            text = stringResource(
                if (previewing) R.string.music_provider_preview_stop else R.string.music_provider_preview_play
            ),
            leadingIcon = {
                Icon(
                    if (previewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    null,
                    tint = palette.textSecondary
                )
            },
            onClick = {
                onDismiss()
                ProviderPreview.toggle(context, track)
            }
        )
    }
    val startArtistWave = ProviderWaves.fromArtist
    if (isYandexTrack && startArtistWave != null && track.isAvailable) track.artistRefs.forEach { ref ->
        val label = if (track.artistRefs.size == 1) {
            stringResource(R.string.music_provider_wave_artist)
        } else {
            stringResource(R.string.music_provider_wave_artist_named, ref.name)
        }
        BeyGramPopoverItem(
            text = label,
            leadingIcon = { Icon(Icons.Rounded.Person, null, tint = palette.textSecondary) },
            onClick = {
                onDismiss()
                startArtistWave(context, track, ref)
            }
        )
    }
    val albumId = track.albumId
    if (onOpenAlbum != null && !albumId.isNullOrBlank()) BeyGramPopoverItem(
        text = stringResource(R.string.music_provider_open_album),
        leadingIcon = { Icon(Icons.Rounded.Album, null, tint = palette.textSecondary) },
        onClick = {
            onDismiss()
            onOpenAlbum(albumId)
        }
    )
    if (showShare) BeyGramPopoverItem(
        text = stringResource(R.string.music_provider_share_link),
        leadingIcon = { Icon(Icons.Rounded.Share, null, tint = palette.textSecondary) },
        onClick = {
            onDismiss()
            if (onShare != null) onShare(track)
            else ProviderTracks.shareLink(context, track, chooser)
        }
    )
}

/**
 * The menu entries of the source track the player holds, or nothing for a Telegram track. [onLeavePlayer] closes the
 * full player before the album screen opens under it.
 */
@Composable
internal fun PlayerProviderTrackMenuItems(key: String, onDismiss: () -> Unit, onLeavePlayer: () -> Unit) {
    if (!ProviderTracks.isProviderKey(key)) return
    val track = ProviderTracks.byKey(key) ?: return
    val context = LocalContext.current
    val karaoke by KaraokePlayback.state.collectAsStateWithLifecycle()
    if (ProviderSpecialAudio.KARAOKE in track.specialAudio) {
        val here = karaoke.trackKey == track.key
        val enabled = here && karaoke.enabled
        val loading = here && karaoke.loading
        BeyGramPopoverItem(
            text = stringResource(
                when {
                    loading -> R.string.music_provider_karaoke_loading
                    enabled -> R.string.music_provider_karaoke_on
                    else -> R.string.music_provider_karaoke_off
                }
            ),
            enabled = !loading,
            leadingIcon = {
                Icon(
                    if (enabled) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    null,
                    tint = beyGramPalette().textSecondary
                )
            },
            onClick = {
                onDismiss()
                KaraokePlayback.setInstrumental(context, track.key, instrumental = !enabled) {
                    Toast.makeText(context, R.string.music_provider_karaoke_failed, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    val openAlbum = LocalOpenProviderAlbum.current
    ProviderTrackMenuItems(
        track = track,
        onDismiss = onDismiss,
        showPlayNext = false,
        onOpenAlbum = openAlbum?.let { open -> { albumId -> onLeavePlayer(); open(albumId) } },
        showLike = false,
        showShare = false
    )
}
