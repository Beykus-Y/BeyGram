package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderArtwork
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexCollectionItem
import com.beykus.beygram.data.yandex.YandexLandingBlock
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.YandexWaveLauncher
import com.beykus.beygram.playback.PlaybackLaunchContext
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.musicCard
import com.beykus.beygram.ui.screens.music.rememberProviderCover
import com.beykus.beygram.ui.screens.playback.TrackArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext

private const val COLLECTION_PAGE_SIZE = 50
private const val COLLECTION_MAX_ITEMS = 250
private const val COLLECTION_PREFETCH = 10
private val COLLECTION_LAUNCH = PlaybackLaunchContext(page = "landing", card = "track")

/**
 * The source address of a block's items, or null when the block has none the collection reader can use. The skeleton
 * gives it as `source.uri`; only landing addresses are read, never the tab captions address.
 */
internal fun YandexLandingBlock.collectionSource(): String? =
    sourceUri?.takeIf { it.startsWith("/landing") && !it.contains("/tabs") }

/** A printable row for one collection item, or null for an item this build does not show (an unknown type). */
internal data class YandexCollectionRowText(val title: String, val subtitle: String?, val coverUrl: String? = null)

internal fun collectionRowText(item: YandexCollectionItem): YandexCollectionRowText? = when (item) {
    is YandexCollectionItem.Album -> YandexCollectionRowText(
        title = item.album.title,
        subtitle = item.album.artists.takeIf { it.isNotEmpty() }?.joinToString(", "),
        coverUrl = item.album.coverUrl,
    )
    is YandexCollectionItem.Playlist -> YandexCollectionRowText(
        title = item.playlist.title,
        subtitle = item.playlist.ownerName,
        coverUrl = item.playlist.coverUrl,
    )
    is YandexCollectionItem.PersonalPlaylist -> YandexCollectionRowText(
        title = item.playlist.title,
        subtitle = null,
        coverUrl = item.playlist.coverUrl,
    )
    is YandexCollectionItem.Artist -> YandexCollectionRowText(
        title = item.name,
        subtitle = null,
        coverUrl = item.coverUrl,
    )
    is YandexCollectionItem.Mix -> YandexCollectionRowText(
        title = item.title,
        subtitle = null,
        coverUrl = item.coverUrl,
    )
    is YandexCollectionItem.ChartTrack -> YandexCollectionRowText(
        title = item.position?.let { "$it. ${item.track.title}" } ?: item.track.title,
        subtitle = item.track.artists.joinToString(", ").takeIf { it.isNotBlank() },
        coverUrl = item.track.coverUrl,
    )
    is YandexCollectionItem.Wave -> YandexCollectionRowText(
        title = item.title,
        subtitle = item.header,
        coverUrl = item.coverUrl,
    )
    is YandexCollectionItem.Unknown -> null
}

/**
 * One collection block (DEV): paginated, interactive items with cover thumbnails from the block's own source address.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexCollectionBlockScreen(
    block: YandexLandingBlock,
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit = {},
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    var attempt by remember(block.id) { mutableStateOf(0) }
    var loading by remember(block.id) { mutableStateOf(true) }
    var blockTitle by remember(block.id) { mutableStateOf<String?>(null) }
    var items by remember(block.id) { mutableStateOf<List<YandexCollectionItem>>(emptyList()) }
    var failure by remember(block.id) { mutableStateOf<MusicProviderFailure?>(null) }
    var nextPage by remember(block.id) { mutableStateOf(0) }
    var pageLoading by remember(block.id) { mutableStateOf(false) }
    var pageFailed by remember(block.id) { mutableStateOf(false) }
    var pagesDone by remember(block.id) { mutableStateOf(false) }
    val source = block.collectionSource()

    LaunchedEffect(block.id, provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null || source == null) {
            items = emptyList()
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        pageFailed = false
        pagesDone = false
        when (val result = withContext(Dispatchers.IO) {
            yandex.collectionEntities(source, page = 0, pageSize = COLLECTION_PAGE_SIZE)
        }) {
            is ProviderResult.Success -> {
                blockTitle = result.value.title
                items = result.value.items.take(COLLECTION_MAX_ITEMS)
                nextPage = 1
                pagesDone = result.value.items.size < COLLECTION_PAGE_SIZE || items.size >= COLLECTION_MAX_ITEMS
            }
            is ProviderResult.Failure -> {
                items = emptyList()
                failure = result.failure
            }
        }
        loading = false
    }

    val listState = rememberLazyListState()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - COLLECTION_PREFETCH
        }
    }

    LaunchedEffect(block.id, provider) {
        val yandex = provider as? YandexMusicProvider ?: return@LaunchedEffect
        if (source == null) return@LaunchedEffect
        snapshotFlow {
            nearEnd && !loading && !pageLoading && !pageFailed && !pagesDone && failure == null && items.size < COLLECTION_MAX_ITEMS
        }.distinctUntilChanged().filter { it }.collect {
            pageLoading = true
            when (val result = withContext(Dispatchers.IO) {
                yandex.collectionEntities(source, page = nextPage, pageSize = COLLECTION_PAGE_SIZE)
            }) {
                is ProviderResult.Success -> {
                    val pageItems = result.value.items
                    if (pageItems.isEmpty()) {
                        pagesDone = true
                    } else {
                        items = (items + pageItems).take(COLLECTION_MAX_ITEMS)
                        nextPage += 1
                        if (pageItems.size < COLLECTION_PAGE_SIZE || items.size >= COLLECTION_MAX_ITEMS) {
                            pagesDone = true
                        }
                    }
                }
                is ProviderResult.Failure -> pageFailed = true
            }
            pageLoading = false
        }
    }

    val rows = remember(items) {
        items.mapNotNull { item -> collectionRowText(item)?.let { row -> item to row } }
    }
    val chartTracks = remember(items) {
        items.filterIsInstance<YandexCollectionItem.ChartTrack>().map { it.track }
    }
    val failed = failure

    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = {
            MusicCollectionTopBar(
                title = block.title ?: blockTitle ?: stringResource(R.string.yandex_landing_block_untitled),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(innerPadding),
            state = listState,
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        ) {
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed != null -> item(key = "failure") {
                    MusicRetryRow(
                        text = stringResource(R.string.yandex_collection_error),
                        onRetry = { attempt += 1 },
                    )
                }
                rows.isEmpty() -> item(key = "empty") {
                    MusicEmptyText(stringResource(R.string.yandex_collection_empty))
                }
                else -> {
                    itemsIndexed(rows, key = { index, _ -> "row-$index" }) { _, (item, row) ->
                        val trailingIcon = when (item) {
                            is YandexCollectionItem.ChartTrack -> Icons.Rounded.PlayArrow
                            is YandexCollectionItem.Wave -> Icons.Rounded.Waves
                            is YandexCollectionItem.Album,
                            is YandexCollectionItem.Playlist,
                            is YandexCollectionItem.PersonalPlaylist,
                            is YandexCollectionItem.Artist -> Icons.AutoMirrored.Rounded.KeyboardArrowRight
                            else -> null
                        }
                        CollectionRow(
                            row = row,
                            circular = item is YandexCollectionItem.Artist,
                            trailingIcon = trailingIcon,
                            onClick = when (item) {
                                is YandexCollectionItem.Album -> ({ onOpenCollection(YandexCollectionRef.album(item.album.id)) })
                                is YandexCollectionItem.Playlist -> ({ onOpenCollection(YandexCollectionRef.playlist(item.playlist)) })
                                is YandexCollectionItem.PersonalPlaylist -> ({ onOpenCollection(YandexCollectionRef.playlist(item.playlist)) })
                                is YandexCollectionItem.Artist -> ({ onOpenCollection(YandexArtistRef.artist(item.id)) })
                                is YandexCollectionItem.ChartTrack -> if (item.track.isAvailable) ({
                                    val idx = chartTracks.indexOf(item.track).coerceAtLeast(0)
                                    ProviderArtwork.playTracks(context, chartTracks, idx, COLLECTION_LAUNCH)
                                }) else null
                                is YandexCollectionItem.Wave -> (provider as? YandexMusicProvider)?.let { yandex ->
                                    {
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
                                }
                                is YandexCollectionItem.Mix, is YandexCollectionItem.Unknown -> null
                            },
                        )
                    }
                    if (pageLoading) item(key = "page-loading") { MusicLoadingRow() }
                    if (pageFailed) item(key = "page-failure") {
                        MusicRetryRow(
                            text = stringResource(R.string.yandex_collection_error),
                            onRetry = { pageFailed = false },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionRow(
    row: YandexCollectionRowText,
    circular: Boolean = false,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val palette = beyGramPalette()
    Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .musicCard()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                artworkPath = rememberProviderCover(row.coverUrl),
                audioPath = null,
                modifier = Modifier.size(48.dp),
                background = palette.accentSoft,
                tint = palette.accentInk,
                symbolSize = 22.dp,
                cornerRadius = if (circular) 24.dp else 10.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    row.title,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                row.subtitle?.let {
                    Text(
                        it,
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailingIcon != null && onClick != null) {
                Spacer(Modifier.width(8.dp))
                Icon(trailingIcon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}
