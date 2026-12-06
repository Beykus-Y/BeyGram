package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexTrackDetails
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.musicCard
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The similar tracks shown under a track's credits; a tap plays the similar list from that track. */
private const val SIMILAR_LIMIT = 20
private val SIMILAR_LAUNCH = PlaybackLaunchContext(page = "track-info", card = "similar")

/**
 * Catalog-only extended track metadata sheet (credits and editorial/release description).
 * Does not touch the player UI or BG Lyrics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexTrackInfoSheet(
    track: ProviderTrack,
    provider: YandexMusicProvider,
    onDismiss: () -> Unit,
) {
    val palette = beyGramPalette()
    val context = LocalContext.current
    var attempt by remember(track.trackId) { mutableStateOf(0) }
    var loading by remember(track.trackId) { mutableStateOf(true) }
    var details by remember(track.trackId) { mutableStateOf<YandexTrackDetails?>(null) }
    var failure by remember(track.trackId) { mutableStateOf<MusicProviderFailure?>(null) }
    var similar by remember(track.trackId) { mutableStateOf<List<ProviderTrack>>(emptyList()) }

    LaunchedEffect(track.trackId, provider, attempt) {
        loading = true
        failure = null
        when (val res = withContext(Dispatchers.IO) { provider.trackDetails(track.trackId) }) {
            is ProviderResult.Success -> details = res.value
            is ProviderResult.Failure -> failure = res.failure
        }
        loading = false
    }

    // Similar tracks are supplementary: a refusal just leaves the section out, it does not fail the sheet.
    LaunchedEffect(track.trackId, provider) {
        similar = (withContext(Dispatchers.IO) { provider.similarTracks(track.trackId, SIMILAR_LIMIT) } as? ProviderResult.Success)?.value.orEmpty()
    }

    BeyGramSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TrackArtwork(
                    artworkPath = rememberProviderCover(track.coverUrl),
                    audioPath = null,
                    modifier = Modifier.size(48.dp),
                    background = palette.accentSoft,
                    tint = palette.accentInk,
                    symbolSize = 22.dp,
                    cornerRadius = 10.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (track.artists.isNotEmpty()) {
                        Text(
                            track.artists.joinToString(", "),
                            color = palette.textSecondary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            when {
                loading -> MusicLoadingRow()
                failure != null -> MusicRetryRow(
                    text = stringResource(R.string.yandex_track_info_error),
                    onRetry = { attempt += 1 },
                )
                details == null || (details!!.credits.isEmpty() && details!!.description == null) -> {
                    MusicEmptyText(stringResource(R.string.yandex_track_info_empty))
                }
                else -> {
                    val d = details!!
                    if (d.credits.isNotEmpty()) {
                        Text(
                            stringResource(R.string.yandex_track_info_credits),
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .musicCard()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            d.credits.forEachIndexed { index, credit ->
                                if (index > 0) {
                                    HorizontalDivider(color = palette.divider)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(credit.role, color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
                                    Text(credit.name, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(0.55f))
                                }
                            }
                        }
                    }
                    d.description?.let { desc ->
                        Text(
                            stringResource(R.string.yandex_track_info_about),
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            desc,
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .musicCard()
                                .padding(14.dp),
                        )
                    }
                }
            }
            if (similar.isNotEmpty()) {
                Text(
                    stringResource(R.string.yandex_track_info_similar),
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .musicCard()
                        .padding(vertical = 4.dp),
                ) {
                    similar.forEachIndexed { index, similarTrack ->
                        ProviderTrackRow(
                            track = similarTrack,
                            onClick = if (similarTrack.isAvailable) {
                                { ProviderArtwork.playTracks(context, similar, index, SIMILAR_LAUNCH) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}
