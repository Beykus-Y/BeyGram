package com.beykus.beygram.ui.screens.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.playback.ProviderPreview
import com.beykus.beygram.playback.ProviderPreviewState
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import java.util.Locale

/**
 * A compact strip above the mini player while a short preview sounds: what plays, how far it is, a stop button and a
 * one-tap way to hear the whole track. It is the visible answer to «did I just start the song?», separate from the
 * paused queue underneath.
 */
@Composable
internal fun PreviewNowBar(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state by ProviderPreview.state.collectAsStateWithLifecycle()
    val positionMs by ProviderPreview.positionMs.collectAsStateWithLifecycle()
    when (val preview = state) {
        is ProviderPreviewState.Playing -> PreviewNowBarContent(
            track = preview.track,
            positionMs = positionMs,
            durationMs = preview.durationMs,
            loading = false,
            onStop = { ProviderPreview.stopFromBar(preview.token) },
            onFull = {
                ProviderPreview.playFullFromBar(preview.token) { track ->
                    ProviderArtwork.playTracks(context, listOf(track), 0)
                }
            },
            modifier = modifier,
        )
        is ProviderPreviewState.Loading -> PreviewNowBarContent(
            track = preview.track,
            positionMs = 0L,
            durationMs = 0L,
            loading = true,
            onStop = { ProviderPreview.stopFromBar(preview.token) },
            onFull = null,
            modifier = modifier,
        )
        else -> Unit
    }
}

/** The bar without the player dependency, for screenshot tests and the production wrapper above. */
@Composable
internal fun PreviewNowBarContent(
    track: ProviderTrack,
    positionMs: Long,
    durationMs: Long,
    loading: Boolean,
    onStop: () -> Unit,
    onFull: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = styledShape(20.dp)
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = MusicScreenGutter)
            .padding(bottom = 6.dp)
            .clip(shape)
            .glassCard(design, palette.surface.copy(alpha = 0.94f), palette.textSecondary, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                artworkPath = rememberProviderCover(track.coverUrl),
                audioPath = null,
                modifier = Modifier.size(38.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 19.dp,
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (loading) R.string.music_provider_preview_loading else R.string.music_provider_preview_badge),
                        color = palette.accentInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                    )
                    if (!loading && durationMs > 0L) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${formatPreviewClock(positionMs)} / ${formatPreviewClock(durationMs)}",
                            color = palette.textSecondary,
                            fontSize = 10.sp,
                        )
                    }
                }
                Text(
                    track.title,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track.performer,
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!loading && onFull != null) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable(role = Role.Button, onClick = onFull),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.music_provider_preview_full_action),
                        tint = palette.onAccent,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            IconButton(onClick = onStop) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.music_provider_preview_stop),
                    tint = palette.textSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(palette.divider.copy(alpha = 0.55f))) {
            if (!loading && fraction > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(2.dp)
                        .background(palette.accent),
                )
            }
        }
    }
}

private fun formatPreviewClock(ms: Long): String {
    val total = (ms / 1_000L).coerceAtLeast(0L)
    val minutes = total / 60L
    val seconds = total % 60L
    return "%d:%02d".format(Locale.US, minutes, seconds)
}