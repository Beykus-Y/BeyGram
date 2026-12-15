package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicAcousticStage
import com.beykus.beygram.ui.screens.music.MusicCardColumn
import com.beykus.beygram.ui.screens.music.MusicEditorialSectionHeader
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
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
 * Listening history (DEV): an editorial chronological timeline of days and source contexts returned by
 * `/music-history`, letting the user replay tracks or open the source album/playlist/artist/wave.
 */
@Composable
internal fun YandexHistoryScreen(
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
) {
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

    YandexHistoryContent(
        loading = loading,
        failed = failure != null,
        days = days,
        onRetry = { attempt += 1 },
        onOpenGroup = { group ->
            val yandex = provider as? YandexMusicProvider ?: return@YandexHistoryContent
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
        onPlayTrack = { group, index ->
            ProviderArtwork.playTracks(context, group.tracks, index, HISTORY_LAUNCH)
        },
        onBack = onBack,
    )
}

@Composable
internal fun YandexHistoryContent(
    loading: Boolean,
    failed: Boolean,
    days: List<YandexHistoryDay>,
    onRetry: () -> Unit,
    onOpenGroup: (YandexHistoryGroup) -> Unit,
    onPlayTrack: (YandexHistoryGroup, Int) -> Unit,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    coverForUrl: @Composable (String?) -> String? = { rememberProviderCover(it) },
    bottomBar: (@Composable () -> Unit)? = null,
    deterministicTimeSec: Float? = null,
) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f
    val totalTracks = remember(days) { days.sumOf { d -> d.groups.sumOf { it.tracks.size } } }

    MusicSubscreenScaffold(
        title = stringResource(R.string.yandex_history_title),
        onBack = onBack,
        listState = listState,
        bottomBar = bottomBar,
    ) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            item(key = "history-hero") {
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
                        deterministicTimeSec = deterministicTimeSec ?: 1.1f,
                        modifier = Modifier.matchParentSize(),
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = insets.top + 14.dp, start = MusicScreenGutter, end = MusicScreenGutter, bottom = 14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.music_wave_badge_idle),
                            color = palette.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.yandex_history_title),
                            color = palette.textPrimary,
                            fontSize = 28.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (totalTracks > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = pluralStringResource(R.plurals.music_track_count, totalTracks, totalTracks),
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed -> item(key = "failure") {
                    MusicRetryRow(
                        text = stringResource(R.string.yandex_history_error),
                        onRetry = onRetry,
                    )
                }
                days.isEmpty() -> item(key = "empty") {
                    MusicEmptyText(stringResource(R.string.yandex_history_empty))
                }
                else -> {
                    days.forEach { day ->
                        val dayTracks = day.groups.sumOf { it.tracks.size }
                        item(key = "day-${day.date}") {
                            MusicEditorialSectionHeader(
                                title = formatHistoryDate(day.date),
                                count = dayTracks.takeIf { it > 0 },
                            )
                        }
                        itemsIndexed(
                            items = day.groups,
                            key = { idx, g -> "group-${day.date}-$idx-${g.target}" },
                        ) { idx, group ->
                            HistoryTimelineGroup(
                                group = group,
                                isLastInDay = idx == day.groups.lastIndex,
                                coverPath = coverForUrl(group.coverUrl),
                                onOpenGroup = { onOpenGroup(group) },
                                onPlayTrack = { trackIndex -> onPlayTrack(group, trackIndex) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTimelineGroup(
    group: YandexHistoryGroup,
    isLastInDay: Boolean,
    coverPath: String?,
    onOpenGroup: () -> Unit,
    onPlayTrack: (Int) -> Unit,
) {
    val palette = beyGramPalette()
    val canOpen = group.target.isNotBlank() && group.kind != YandexHistoryContextKind.OTHER
    val headerTitle = group.title.ifBlank { stringResource(R.string.yandex_history_source_other) }
    val kindLabel = historyKindLabel(group.kind)

    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(start = MusicScreenGutter),
    ) {
        // Left chronological timeline spine + node
        Column(
            Modifier.width(20.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
                    .border(2.dp, palette.accentSoft, CircleShape)
            )
            if (!isLastInDay) {
                Box(
                    Modifier
                        .width(1.5.dp)
                        .weight(1f)
                        .padding(top = 4.dp)
                        .background(palette.divider.copy(alpha = 0.7f))
                )
            }
        }

        Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (canOpen) Modifier.clickable(onClick = onOpenGroup) else Modifier)
                    .padding(start = 6.dp, end = MusicScreenGutter, top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (group.kind == YandexHistoryContextKind.WAVE && coverPath == null) {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(palette.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Waves, null, tint = palette.accentInk, modifier = Modifier.size(20.dp))
                    }
                } else {
                    TrackArtwork(
                        artworkPath = coverPath,
                        audioPath = null,
                        modifier = Modifier.size(42.dp),
                        background = palette.accentSoft,
                        tint = palette.accentInk,
                        symbolSize = 20.dp,
                        cornerRadius = if (group.kind == YandexHistoryContextKind.ARTIST) 21.dp else 10.dp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    if (kindLabel != null) {
                        Box(
                            Modifier
                                .clip(styledShape(6.dp))
                                .background(palette.accentSoft.copy(alpha = 0.75f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = kindLabel,
                                color = palette.accentInk,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        text = headerTitle,
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!group.subtitle.isNullOrBlank()) {
                        Text(
                            text = group.subtitle,
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (canOpen) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            // MusicCardColumn already has horizontal gutter padding; offset start by 6dp so it aligns under the header.
            Box(Modifier.padding(start = 6.dp)) {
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
    }
}

@Composable
private fun historyKindLabel(kind: YandexHistoryContextKind): String? = when (kind) {
    YandexHistoryContextKind.ALBUM -> stringResource(R.string.music_history_kind_album)
    YandexHistoryContextKind.PLAYLIST -> stringResource(R.string.music_history_kind_playlist)
    YandexHistoryContextKind.ARTIST -> stringResource(R.string.music_history_kind_artist)
    YandexHistoryContextKind.WAVE -> stringResource(R.string.music_history_kind_wave)
    YandexHistoryContextKind.OTHER -> null
}

private fun formatHistoryDate(raw: String): String = try {
    java.time.LocalDate.parse(raw).format(
        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM),
    )
} catch (_: Exception) {
    raw
}
