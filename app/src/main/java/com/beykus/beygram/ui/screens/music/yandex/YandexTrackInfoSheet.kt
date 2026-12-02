package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexTrackDetails
import com.beykus.beygram.ui.components.BeyGramSheet
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    var attempt by remember(track.trackId) { mutableStateOf(0) }
    var loading by remember(track.trackId) { mutableStateOf(true) }
    var details by remember(track.trackId) { mutableStateOf<YandexTrackDetails?>(null) }
    var failure by remember(track.trackId) { mutableStateOf<MusicProviderFailure?>(null) }

    LaunchedEffect(track.trackId, provider, attempt) {
        loading = true
        failure = null
        when (val res = withContext(Dispatchers.IO) { provider.trackDetails(track.trackId) }) {
            is ProviderResult.Success -> details = res.value
            is ProviderResult.Failure -> failure = res.failure
        }
        loading = false
    }

    BeyGramSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(track.title, color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (track.artists.isNotEmpty()) {
                Text(track.artists.joinToString(", "), color = palette.textSecondary, fontSize = 14.sp)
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
                        d.credits.forEach { credit ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(credit.role, color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
                                Text(credit.name, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(0.55f))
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
                        Text(desc, color = palette.textSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}
