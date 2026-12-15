package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.ui.design.styledShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import com.beykus.beygram.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.StickerFileFormat
import com.beykus.beygram.domain.model.StickerItem
import com.beykus.beygram.domain.model.StickerSearchPage
import com.beykus.beygram.domain.model.StickerSetContent
import com.beykus.beygram.domain.model.StickerSetSummary
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.motion.rememberAutoplayEligible
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun StickerContent(
    view: StickerPanelView,
    recentState: PickerLoad<List<StickerItem>>,
    favoritesState: PickerLoad<List<StickerItem>>,
    packState: PickerLoad<StickerSetContent>,
    searchState: PickerLoad<StickerSearchPage>,
    searchLoadingMore: Boolean,
    searchMoreError: String?,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onRetryRecent: () -> Unit,
    onRetryFavorites: () -> Unit,
    onRetryPack: () -> Unit,
    onRetrySearch: () -> Unit,
    onLoadMoreSearch: () -> Unit,
    onSend: (StickerItem) -> Unit,
    onOptions: (StickerItem) -> Unit
) {
    val emptyRecent = stringResource(R.string.sticker_panel_empty_recent)
    val emptyFavorites = stringResource(R.string.sticker_panel_empty_favorites)
    val emptyPack = stringResource(R.string.sticker_panel_empty_pack)
    val emptySearch = stringResource(R.string.sticker_panel_empty_search)
    when {
        view.query.isNotBlank() -> PickerLoadContent(searchState, onRetrySearch) { page ->
            if (page.stickers.isEmpty()) PanelEmpty(emptySearch)
            else {
                val footer: (@Composable () -> Unit)? = when {
                    searchMoreError != null -> {
                        { PaginationError(searchMoreError, onLoadMoreSearch) }
                    }
                    page.nextOffset != null -> {
                        { PickerMore(searchLoadingMore, onLoadMoreSearch) }
                    }
                    else -> null
                }
                StickerGrid(
                    stickers = page.stickers,
                    observeFile = observeFile,
                    downloadFile = downloadFile,
                    onSend = onSend,
                    onOptions = onOptions,
                    footer = footer
                )
            }
        }
        view.section == StickerPanelSection.Favorites -> PickerLoadContent(favoritesState, onRetryFavorites) { stickers ->
            if (stickers.isEmpty()) PanelEmpty(emptyFavorites)
            else StickerGrid(stickers, observeFile, downloadFile, onSend, onOptions)
        }
        view.section == StickerPanelSection.Pack -> PickerLoadContent(packState, onRetryPack) { content ->
            if (content.stickers.isEmpty()) PanelEmpty(emptyPack)
            else StickerGrid(content.stickers, observeFile, downloadFile, onSend, onOptions)
        }
        else -> PickerLoadContent(recentState, onRetryRecent) { stickers ->
            val favorites = favoritesState.readyValue()
            val visible = remember(stickers, favorites) {
                val keys = favorites.orEmpty().mapTo(HashSet()) { it.key }
                stickers.filterNot { it.key in keys }
            }
            if (visible.isEmpty()) PanelEmpty(emptyRecent)
            else StickerGrid(visible, observeFile, downloadFile, onSend, onOptions)
        }
    }
}

@Composable
internal fun StickerUnifiedFeed(
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    favorites: List<StickerItem>,
    recent: List<StickerItem>,
    sets: List<StickerSetSummary>,
    setsState: PickerLoad<List<StickerSetSummary>>,
    packContents: Map<Long, PickerLoad<StickerSetContent>>,
    packOrder: List<Long>,
    /** Usage order is controlled by its own switch; the manual arrows would lie while it is on. */
    dynamicOrder: Boolean,
    reordering: Boolean,
    onReorder: (List<Long>) -> Unit,
    onLoadPack: (Long) -> Unit,
    onRetryPack: (Long) -> Unit,
    onRetrySets: () -> Unit,
    onClearRecent: () -> Unit,
    onPackMenu: (StickerSetSummary) -> Unit,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onSend: (StickerItem) -> Unit,
    onOptions: (StickerItem) -> Unit
) {
    val palette = beyGramPalette()
    if (favorites.isEmpty() && recent.isEmpty() && sets.isEmpty()) {
        when (setsState) {
            PickerLoad.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = palette.accent, strokeWidth = 2.dp)
            }
            is PickerLoad.Failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TextButton(onClick = onRetrySets) { Text(stringResource(R.string.common_retry)) }
            }
            is PickerLoad.Ready -> PanelEmpty(stringResource(R.string.sticker_panel_empty_recent))
        }
        return
    }
    val scrolling by remember(gridState) { derivedStateOf { gridState.isScrollInProgress } }
    val parentPolicy = LocalEmojiAnimationPolicy.current
    androidx.compose.runtime.CompositionLocalProvider(
        LocalEmojiAnimationPolicy provides parentPolicy.copy(
            paused = parentPolicy.paused || scrolling,
            priority = EmojiAnimationPolicy.PRIORITY_GRID
        )
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(StickerPickerMetrics.columnMin),
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(StickerPickerMetrics.contentPadding),
            horizontalArrangement = Arrangement.spacedBy(StickerPickerMetrics.gap),
            verticalArrangement = Arrangement.spacedBy(StickerPickerMetrics.gap)
        ) {
        if (favorites.isNotEmpty()) {
            item(key = "header-favorites", span = { GridItemSpan(maxLineSpan) }) {
                EmojiGroupHeader(stringResource(R.string.sticker_panel_favorites))
            }
            gridItems(favorites, key = { "fav-${it.key}" }) { item ->
                StickerPanelCell(item, observeFile, downloadFile, onSend = { onSend(item) }, onOptions = { onOptions(item) })
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "header-recent", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { EmojiGroupHeader(stringResource(R.string.sticker_panel_recent)) }
                    TextButton(onClick = onClearRecent) {
                        Text(stringResource(R.string.sticker_panel_clear_recent))
                    }
                }
            }
            gridItems(recent, key = { "rec-${it.key}" }) { item ->
                StickerPanelCell(item, observeFile, downloadFile, onSend = { onSend(item) }, onOptions = { onOptions(item) })
            }
        }
        for (summary in sets) {
            item(key = "header-pack-${summary.id}", span = { GridItemSpan(maxLineSpan) }) {
                LaunchedEffect(summary.id) { onLoadPack(summary.id) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).clickable { onPackMenu(summary) }
                    ) {
                        EmojiGroupHeader(summary.title)
                    }
                    if (!dynamicOrder) {
                            PickerPackOrderButtons(packOrder, summary.id, reordering, onReorder)
                        }
                }
            }
            when (val content = packContents[summary.id]) {
                is PickerLoad.Ready -> {
                    val stickers = content.value.stickers
                    if (stickers.isEmpty()) {
                        item(key = "pack-empty-${summary.id}", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                stringResource(R.string.sticker_panel_empty_pack),
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        gridItems(stickers, key = { "pack-${summary.id}-${it.key}" }) { item ->
                            StickerPanelCell(item, observeFile, downloadFile, onSend = { onSend(item) }, onOptions = { onOptions(item) })
                        }
                    }
                }
                is PickerLoad.Failed -> item(key = "pack-fail-${summary.id}", span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = { onRetryPack(summary.id) }) { Text(stringResource(R.string.common_retry)) }
                }
                else -> item(key = "pack-load-${summary.id}", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = palette.accent, strokeWidth = 2.dp)
                    }
                }
            }
        }
        }
    }
}

@Composable
internal fun StickerGrid(
    stickers: List<StickerItem>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onSend: (StickerItem) -> Unit,
    onOptions: (StickerItem) -> Unit,
    footer: (@Composable () -> Unit)? = null
) {
    val gridState = rememberLazyGridState()
    // Search pages and recents can repeat an item; a duplicate lazy key would crash the grid.
    val uniqueStickers = remember(stickers) { stickers.distinctBy { it.key } }
    val firstKey = uniqueStickers.firstOrNull()?.key
    var previousFirst by rememberSaveable { mutableStateOf(firstKey) }
    LaunchedEffect(firstKey) {
        if (firstKey != null && previousFirst != firstKey) {
            gridState.scrollToItem(0)
            previousFirst = firstKey
        }
    }
    val scrolling by remember(gridState) { derivedStateOf { gridState.isScrollInProgress } }
    val parentPolicy = LocalEmojiAnimationPolicy.current
    androidx.compose.runtime.CompositionLocalProvider(
        LocalEmojiAnimationPolicy provides parentPolicy.copy(
            paused = parentPolicy.paused || scrolling,
            priority = EmojiAnimationPolicy.PRIORITY_GRID
        )
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(StickerPickerMetrics.columnMin),
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(StickerPickerMetrics.contentPadding),
            horizontalArrangement = Arrangement.spacedBy(StickerPickerMetrics.gap),
            verticalArrangement = Arrangement.spacedBy(StickerPickerMetrics.gap)
        ) {
        gridItems(uniqueStickers, key = { it.key }) { item ->
            StickerPanelCell(item, observeFile, downloadFile, onSend = { onSend(item) }, onOptions = { onOptions(item) })
        }
        if (footer != null) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "footer") { footer() }
        }
        }
    }
}

@Composable
private fun StickerPanelCell(
    item: StickerItem,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onSend: () -> Unit,
    onOptions: () -> Unit
) {
    val palette = beyGramPalette()
    val label = stringResource(R.string.sticker_panel_sticker_label)
    val emoji = item.emoji.ifBlank { label }
    val baseDescription = stringResource(R.string.sticker_panel_item_description, emoji)
    val description = if (item.premium) {
        "$baseDescription, ${stringResource(R.string.sticker_panel_premium_badge)}"
    } else baseDescription
    Box(
        Modifier.size(StickerPickerMetrics.cell).clip(styledShape(12.dp))
            .combinedClickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.common_send),
                onLongClickLabel = stringResource(R.string.sticker_panel_preview),
                onClick = onSend,
                onLongClick = onOptions
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        StickerPanelArtwork(item, Modifier.fillMaxSize().padding(3.dp), observeFile, downloadFile)
        if (item.premium) {
            Icon(
                Icons.Rounded.Star,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(13.dp)
            )
        }
    }
}

/** Draws one sticker and downloads only its preview; the caller owns the 48dp clickable surface. */
@Composable
internal fun StickerPanelArtwork(
    item: StickerItem,
    modifier: Modifier,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    maxDimension: Int = 256,
    thumbnailOnly: Boolean = false
) {
    val palette = beyGramPalette()
    val animPolicy = LocalEmojiAnimationPolicy.current
    val canAnimate = !thumbnailOnly && !animPolicy.paused && item.format != StickerFileFormat.Webm
    // Animated stickers play only after they have been on screen for the autoplay dwell time.
    val autoplay = rememberAutoplayEligible(enabled = canAnimate)
    val playing = canAnimate && autoplay.eligible.value
    val effectivePriority = if (thumbnailOnly) EmojiAnimationPolicy.PRIORITY_COVER else animPolicy.priority
    val file by remember(item.fileId) { observeFile(item.fileId) }.collectAsStateWithLifecycle()
    val thumbnail = rememberPanelFile(item.thumbnailFileId, observeFile)
    LaunchedEffect(item.fileId, item.thumbnailFileId, item.format, thumbnailOnly) {
        item.thumbnailFileId?.let(downloadFile)
        // WebM stickers and strip covers cannot be drawn by the picker; their still thumbnail is enough.
        if (!thumbnailOnly && item.format != StickerFileFormat.Webm) downloadFile(item.fileId)
    }
    val emoji = item.emoji.ifBlank { "\uD83D\uDE42" }
    val thumbnailPath = thumbnail.localPath.takeIf { item.thumbnailIsStatic }
    val fullPath = file.localPath
    Box(modifier.clipToBounds().then(autoplay.modifier), contentAlignment = Alignment.Center) {
        val fallback: @Composable () -> Unit = {
            if (thumbnailPath != null) LocalMediaImage(thumbnailPath, Modifier.fillMaxSize(), fit = true, maxDimension = maxDimension)
            else Text(emoji, fontSize = 24.sp, textAlign = TextAlign.Center)
        }
        when {
            fullPath != null && item.format == StickerFileFormat.Tgs ->
                SharedTgsMedia(
                    path = fullPath,
                    sizePx = maxDimension.coerceIn(64, 256),
                    playing = playing,
                    priority = effectivePriority,
                    modifier = Modifier.fillMaxSize(),
                    fallback = if (thumbnailPath != null) fallback else fallback
                )
            fullPath != null && item.format != StickerFileFormat.Webm ->
                LocalMediaImage(fullPath, Modifier.fillMaxSize(), fit = true, maxDimension = maxDimension, animate = playing)
            thumbnailPath != null ->
                LocalMediaImage(thumbnailPath, Modifier.fillMaxSize(), fit = true, maxDimension = maxDimension)
            file.isDownloading || thumbnail.isDownloading ->
                CircularProgressIndicator(Modifier.size(18.dp), color = palette.accent, strokeWidth = 2.dp)
            else -> Text(emoji, fontSize = 24.sp, textAlign = TextAlign.Center)
        }
    }
}
