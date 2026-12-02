package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexHistoryContextKind
import com.beykus.beygram.data.yandex.YandexHistoryDay
import com.beykus.beygram.data.yandex.YandexHistoryGroup
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicCardColumn
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicGroupHeading
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Navigation reference for the DEV listening history screen. */
internal object YandexHistoryRef {
    const val MAIN = "history"
}

private val HISTORY_LAUNCH = PlaybackLaunchContext(page = "history", card = "track")

/**
 * Listening history (DEV): shows days and source contexts returned by `/music-history` with bounded tracks,
 * letting the user replay tracks or open the source album/playlist/artist/wave.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexHistoryScreen(
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var days by remember { mutableStateOf<List<YandexHistoryDay>>(emptyList()) }
    var failure by remember { mutableStateOf<MusicProviderFailure?>(null) }

    LaunchedEffect(provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null) {
            days = emptyList()
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        when (val result = withContext(Dispatchers.IO) { yandex.listeningHistory(force = attempt > 0) }) {
            is ProviderResult.Success -> days = result.value
            is ProviderResult.Failure -> {
                days = emptyList()
                failure = result.failure
            }
        }
        loading = false
    }

    val failed = failure
    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = { MusicCollectionTopBar(title = stringResource(R.string.yandex_history_title), onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed != null -> item(key = "failure") {
                    MusicRetryRow(
                        text = stringResource(R.string.yandex_history_error),
                        onRetry = { attempt += 1 },
                    )
                }
                days.isEmpty() -> item(key = "empty") {
                    MusicEmptyText(stringResource(R.string.yandex_history_empty))
                }
                else -> {
                    days.forEach { day ->
                        item(key = "day-${day.date}") {
                            MusicGroupHeading(formatHistoryDate(day.date))
                        }
                        items(
                            items = day.groups.withIndex().toList(),
                            key = { (idx, g) -> "group-${day.date}-$idx-${g.target}" },
                        ) { (_, group) ->
                            HistoryGroupCard(
                                group = group,
                                onOpenGroup = {
                                    val yandex = provider as? YandexMusicProvider ?: return@HistoryGroupCard
                                    when (group.kind) {
                                        YandexHistoryContextKind.ALBUM,
                                        YandexHistoryContextKind.PLAYLIST,
                                        YandexHistoryContextKind.ARTIST -> {
                                            if (group.target.isNotBlank()) onOpenCollection(group.target)
                                        }
                                        YandexHistoryContextKind.WAVE -> {
                                            if (group.target.isNotBlank()) {
                                                YandexWaveLauncher.start(
                                                    context = context,
                                                    provider = yandex,
                                                    seeds = listOf(group.target),
                                                    subtitle = group.title.ifBlank { context.getString(R.string.yandex_wave_source_personal) },
                                                    startTrack = null,
                                                    isCurrent = { true },
                                                    onDone = {},
                                                )
                                            }
                                        }
                                        YandexHistoryContextKind.OTHER -> Unit
                                    }
                                },
                                onPlayTrack = { index ->
                                    ProviderArtwork.playTracks(context, group.tracks, index, HISTORY_LAUNCH)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryGroupCard(
    group: YandexHistoryGroup,
    onOpenGroup: () -> Unit,
    onPlayTrack: (Int) -> Unit,
) {
    val palette = beyGramPalette()
    val cover = rememberProviderCover(group.coverUrl)
    val canOpen = group.target.isNotBlank() && group.kind != YandexHistoryContextKind.OTHER
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        val headerTitle = group.title.ifBlank { stringResource(R.string.yandex_history_source_other) }
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (canOpen) Modifier.clickable(onClick = onOpenGroup) else Modifier)
                .padding(horizontal = MusicScreenGutter, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                artworkPath = cover,
                audioPath = null,
                modifier = Modifier.size(40.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 20.dp,
                cornerRadius = 8.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    headerTitle,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!group.subtitle.isNullOrBlank()) {
                    Text(
                        group.subtitle,
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canOpen) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        MusicCardColumn {
            group.tracks.forEachIndexed { index, track ->
                ProviderTrackRow(
                    track = track,
                    onClick = if (track.isAvailable) ({ onPlayTrack(index) }) else null,
                )
            }
        }
    }
}

private fun formatHistoryDate(raw: String): String = try {
    java.time.LocalDate.parse(raw).format(
        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM),
    )
} catch (_: Exception) {
    raw
}
