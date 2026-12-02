package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexCollectionItem
import com.beykus.beygram.data.yandex.YandexLandingBlock
import com.beykus.beygram.data.yandex.YandexLandingSkeleton
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.data.yandex.shareYandexSubscriptionDiagnostics
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicAcousticStage
import com.beykus.beygram.ui.screens.music.MusicChoiceChip
import com.beykus.beygram.ui.screens.music.MusicEditorialSectionHeader
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.MusicShelfCoverCard
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
import com.beykus.beygram.ui.screens.music.compactAlbumColumns
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The `landing:<id>` reference of a landing page, a plain string the shared navigation keeps, as for artists. */
internal object YandexLandingRef {
    private const val PREFIX = "landing:"

    /** The root landing page of the service. */
    const val MAIN = "main"

    fun landing(id: String): String = PREFIX + id

    fun parseId(ref: String): String? =
        if (ref.startsWith(PREFIX)) ref.removePrefix(PREFIX).takeIf { it.isNotBlank() } else null
}

private const val LANDING_LIMIT = 100
private const val LANDING_INLINE_SHELVES = 3
private const val LANDING_PREVIEW_PAGE_SIZE = 8
private val LANDING_LAUNCH = PlaybackLaunchContext(page = "landing", card = "track")

private val BentoAccents = listOf(
    Color(0xFF7C4DFF),
    Color(0xFF0EA5E9),
    Color(0xFFEC4899),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFF6366F1),
)

/**
 * A landing page (DEV): an expressive Editorial Recommendation Showcase with inline cover shelves for top blocks
 * and a 2–4 column Bento category grid for the rest.
 */
@Composable
internal fun YandexLandingScreen(
    landingId: String,
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember(landingId) { mutableStateOf(0) }
    var loading by remember(landingId) { mutableStateOf(true) }
    var skeleton by remember(landingId) { mutableStateOf<YandexLandingSkeleton?>(null) }
    var failure by remember(landingId) { mutableStateOf<MusicProviderFailure?>(null) }
    var diagnosticsError by remember(landingId) { mutableStateOf<String?>(null) }
    val selectedTabs = remember(landingId) { mutableStateMapOf<String, Int>() }
    val blockPreviews = remember(landingId) { mutableStateMapOf<String, List<YandexCollectionItem>>() }
    var openBlock by remember(landingId) { mutableStateOf<YandexLandingBlock?>(null) }

    LaunchedEffect(landingId, provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null) {
            skeleton = null
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        diagnosticsError = null
        when (val result = withContext(Dispatchers.IO) { yandex.landingSkeleton(landingId, LANDING_LIMIT) }) {
            is ProviderResult.Success -> skeleton = result.value
            is ProviderResult.Failure -> {
                skeleton = null
                failure = result.failure
            }
        }
        loading = false
    }

    // Lazily prefetch the first few clickable blocks so the showcase renders real cover shelves inline.
    LaunchedEffect(skeleton, provider) {
        val yandex = provider as? YandexMusicProvider ?: return@LaunchedEffect
        val blocks = skeleton?.blocks.orEmpty()
        val targets = blocks.filter { it.collectionSource() != null && it.id !in blockPreviews }
            .take(LANDING_INLINE_SHELVES)
        for (block in targets) {
            val source = block.collectionSource() ?: continue
            val res = withContext(Dispatchers.IO) {
                yandex.collectionEntities(source, page = 0, pageSize = LANDING_PREVIEW_PAGE_SIZE)
            }
            if (res is ProviderResult.Success && res.value.items.isNotEmpty()) {
                blockPreviews[block.id] = res.value.items
            }
        }
    }

    openBlock?.let { block ->
        YandexCollectionBlockScreen(
            block = block,
            provider = provider,
            onBack = { openBlock = null },
            onOpenCollection = onOpenCollection,
        )
        return
    }

    val current = skeleton
    val rows = current?.let {
        landingRows(
            it.blocks,
            selectedTabs,
            context.getString(R.string.yandex_landing_block_untitled),
        ) { n -> context.getString(R.string.yandex_landing_tab_fallback, n) }
    }.orEmpty()
    val failed = failure
    val summary = "Landing page: failure ${failed?.name ?: "none"}, blocks ${current?.blocks?.size ?: 0}"

    YandexLandingContent(
        title = current?.title ?: stringResource(R.string.yandex_landing_entry),
        loading = loading,
        failed = failed != null,
        hasContent = current != null,
        rows = rows,
        previews = blockPreviews,
        diagnosticsError = diagnosticsError,
        onRetry = { attempt += 1 },
        onDiagnostics = {
            scope.launch { diagnosticsError = shareYandexSubscriptionDiagnostics(context, summary) }
        },
        onOpenBlock = { block -> openBlock = block },
        onSelectTab = { blockId, index -> selectedTabs[blockId] = index },
        onOpenPreviewItem = { item ->
            val yandex = provider as? YandexMusicProvider
            when (item) {
                is YandexCollectionItem.Album -> onOpenCollection(YandexCollectionRef.album(item.album.id))
                is YandexCollectionItem.Playlist -> onOpenCollection(YandexCollectionRef.playlist(item.playlist))
                is YandexCollectionItem.PersonalPlaylist -> onOpenCollection(YandexCollectionRef.playlist(item.playlist))
                is YandexCollectionItem.Artist -> onOpenCollection(YandexArtistRef.artist(item.id))
                is YandexCollectionItem.Mix -> Unit
                is YandexCollectionItem.ChartTrack -> if (item.track.isAvailable) {
                    ProviderArtwork.playTracks(context, listOf(item.track), 0, LANDING_LAUNCH)
                }
                is YandexCollectionItem.Wave -> if (yandex != null && item.stationId.isNotBlank()) {
                    YandexWaveLauncher.start(
                        context = context,
                        provider = yandex,
                        seeds = listOf(item.stationId),
                        subtitle = item.title,
                        startTrack = null,
                        isCurrent = { true },
                        onDone = {},
                    )
                }
                is YandexCollectionItem.Unknown -> Unit
            }
        },
        onBack = onBack,
    )
}

@Composable
internal fun YandexLandingContent(
    title: String,
    loading: Boolean,
    failed: Boolean,
    hasContent: Boolean,
    rows: List<LandingRow>,
    previews: Map<String, List<YandexCollectionItem>>,
    diagnosticsError: String?,
    onRetry: () -> Unit,
    onDiagnostics: () -> Unit,
    onOpenBlock: (YandexLandingBlock) -> Unit,
    onSelectTab: (String, Int) -> Unit,
    onOpenPreviewItem: (YandexCollectionItem) -> Unit,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    coverForUrl: @Composable (String?) -> String? = { rememberProviderCover(it) },
    bottomBar: (@Composable () -> Unit)? = null,
    deterministicTimeSec: Float? = null,
) {
    val palette = beyGramPalette()
    val darkTheme = palette.screen.luminance() < 0.5f

    // Partition rows into inline shelves (with loaded previews), tab strips, and bento category blocks.
    val titleRows = remember(rows) { rows.filterIsInstance<LandingRow.Title>() }
    val shelfRows = remember(titleRows, previews) {
        titleRows.filter { !previews[it.block.id].isNullOrEmpty() }
    }
    val bentoRows = remember(titleRows, previews) {
        titleRows.filter { previews[it.block.id].isNullOrEmpty() }
    }
    val tabRows = remember(rows) { rows.filterIsInstance<LandingRow.Tabs>() }

    MusicSubscreenScaffold(
        title = title,
        onBack = onBack,
        listState = listState,
        bottomBar = bottomBar,
    ) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
        ) {
            item(key = "landing-hero") {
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
                        deterministicTimeSec = deterministicTimeSec ?: 1.2f,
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
                            text = title,
                            color = palette.textPrimary,
                            fontSize = 28.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (titleRows.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${stringResource(R.string.music_landing_collections)} · ${titleRows.size}",
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed -> {
                    item(key = "failure") {
                        MusicRetryRow(
                            text = stringResource(R.string.yandex_landing_error),
                            onRetry = onRetry,
                        )
                    }
                    item(key = "diagnostics") {
                        TextButton(onClick = onDiagnostics) {
                            Text(stringResource(R.string.yandex_landing_diagnostics), color = palette.textSecondary)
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
                hasContent && rows.isEmpty() -> {
                    item(key = "empty") { MusicEmptyText(stringResource(R.string.yandex_landing_empty)) }
                }
                hasContent -> {
                    tabRows.forEach { tabRow ->
                        item(key = tabRow.key) {
                            LandingTabStrip(
                                titles = tabRow.titles,
                                selected = tabRow.selected,
                                onSelect = { onSelectTab(tabRow.blockId, it) },
                            )
                        }
                    }

                    shelfRows.forEach { shelfRow ->
                        val previewItems = previews[shelfRow.block.id].orEmpty()
                        item(key = "shelf-${shelfRow.key}") {
                            val clickable = shelfRow.block.collectionSource() != null
                            MusicEditorialSectionHeader(
                                title = shelfRow.title,
                                count = previewItems.size,
                                actionLabel = if (clickable) stringResource(R.string.music_show_all) else null,
                                onAction = { if (clickable) onOpenBlock(shelfRow.block) },
                            )
                            Spacer(Modifier.height(6.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = MusicScreenGutter),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(previewItems) { item ->
                                    val rowText = collectionRowText(item) ?: return@items
                                    val coverPath = coverForUrl(rowText.coverUrl)
                                    val isArtist = item is YandexCollectionItem.Artist
                                    MusicShelfCoverCard(
                                        title = rowText.title,
                                        subtitle = rowText.subtitle,
                                        onClick = { onOpenPreviewItem(item) },
                                    ) { mod ->
                                        TrackArtwork(
                                            artworkPath = coverPath,
                                            audioPath = null,
                                            modifier = mod,
                                            background = palette.accentSoft,
                                            tint = palette.accentInk,
                                            symbolSize = 32.dp,
                                            cornerRadius = if (isArtist) 70.dp else 16.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (bentoRows.isNotEmpty()) {
                        if (shelfRows.isNotEmpty()) {
                            item(key = "bento-heading") {
                                MusicEditorialSectionHeader(
                                    title = stringResource(R.string.music_landing_collections),
                                    count = bentoRows.size,
                                )
                            }
                        }
                        item(key = "bento-grid") {
                            BoxWithConstraints(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = MusicScreenGutter, vertical = 6.dp)
                            ) {
                                val cols = compactAlbumColumns(maxWidth)
                                val gridRows = (bentoRows.size + cols - 1) / cols
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    for (r in 0 until gridRows) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            for (c in 0 until cols) {
                                                val idx = r * cols + c
                                                Box(Modifier.weight(1f)) {
                                                    if (idx < bentoRows.size) {
                                                        val entry = bentoRows[idx]
                                                        val accent = BentoAccents[idx % BentoAccents.size]
                                                        LandingBentoCard(
                                                            title = entry.title,
                                                            icon = landingIconFor(entry.block.type, idx),
                                                            accent = accent,
                                                            onClick = entry.block.collectionSource()?.let { { onOpenBlock(entry.block) } },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun LandingBentoCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: (() -> Unit)?,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = styledShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .clip(shape)
            .glassCard(design, palette.surface.copy(alpha = 0.86f), palette.textSecondary, shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(accent.copy(alpha = 0.16f), Color.Transparent)
                )
            )
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(12.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(17.dp))
                }
                if (onClick != null) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun landingIconFor(type: String, index: Int): ImageVector = when {
    type.contains("CHART", ignoreCase = true) -> Icons.Rounded.LocalFireDepartment
    type.contains("NEW", ignoreCase = true) -> Icons.Rounded.NewReleases
    type.contains("WAVE", ignoreCase = true) -> Icons.Rounded.Waves
    type.contains("MIX", ignoreCase = true) -> Icons.Rounded.AutoAwesome
    type.contains("PLAYLIST", ignoreCase = true) -> Icons.Rounded.QueueMusic
    else -> when (index % 4) {
        0 -> Icons.Rounded.AutoAwesome
        1 -> Icons.Rounded.LocalFireDepartment
        2 -> Icons.Rounded.Explore
        else -> Icons.Rounded.QueueMusic
    }
}

/** The tab titles of a TABS block as a horizontal chip strip; tapping a chip selects its tab. */
@Composable
private fun LandingTabStrip(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MusicScreenGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        titles.forEachIndexed { index, title ->
            MusicChoiceChip(
                label = title,
                selected = index == selected,
                onClick = { onSelect(index) },
            )
        }
    }
}

/** One row in the landing list: either a section title or a strip of tab pills. */
internal sealed interface LandingRow {
    val key: String

    data class Title(override val key: String, val title: String, val block: YandexLandingBlock) : LandingRow

    data class Tabs(override val key: String, val blockId: String, val titles: List<String>, val selected: Int) : LandingRow
}

/**
 * Turns [blocks] into display rows, keeping server order. A `TABS` block emits its tab strip when it has tabs;
 * every other block emits its title (using [untitled] when null or blank).
 */
internal fun landingRows(
    blocks: List<YandexLandingBlock>,
    selectedTabs: Map<String, Int>,
    untitled: String,
    tabFallback: (Int) -> String = { n -> "Tab $n" },
): List<LandingRow> = buildList {
    blocks.forEachIndexed { index, block ->
        val tabs = block.tabs?.tabs.orEmpty()
        if (block.type == "TABS" && tabs.isNotEmpty()) {
            val selected = (selectedTabs[block.id] ?: block.tabs?.selectedIndex ?: 0).coerceIn(0, tabs.lastIndex)
            add(
                LandingRow.Tabs(
                    key = "tabs-$index-${block.id}",
                    blockId = block.id,
                    titles = tabs.mapIndexed { tabIndex, tab -> tab.title?.takeIf { it.isNotBlank() } ?: tabFallback(tabIndex + 1) },
                    selected = selected,
                )
            )
        } else {
            add(
                LandingRow.Title(
                    key = "title-$index-${block.id}",
                    title = block.title?.takeIf { it.isNotBlank() } ?: untitled,
                    block = block,
                )
            )
        }
    }
}
