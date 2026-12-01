package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexCollectionBlock
import com.beykus.beygram.data.yandex.YandexCollectionItem
import com.beykus.beygram.data.yandex.YandexLandingBlock
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COLLECTION_PAGE_SIZE = 50

/**
 * The source address of a block's items, or null when the block has none the collection reader can use. The skeleton
 * gives it as `source.uri`; only landing addresses are read, never the tab captions address.
 */
internal fun YandexLandingBlock.collectionSource(): String? =
    sourceUri?.takeIf { it.startsWith("/landing") && !it.contains("/tabs") }

/** A printable row for one collection item, or null for an item this build does not show (an unknown type). */
internal data class YandexCollectionRowText(val title: String, val subtitle: String?)

internal fun collectionRowText(item: YandexCollectionItem): YandexCollectionRowText? = when (item) {
    is YandexCollectionItem.Album -> YandexCollectionRowText(
        title = item.album.title,
        subtitle = item.album.artists.takeIf { it.isNotEmpty() }?.joinToString(", "),
    )
    is YandexCollectionItem.Playlist -> YandexCollectionRowText(
        title = item.playlist.title,
        subtitle = item.playlist.ownerName,
    )
    is YandexCollectionItem.PersonalPlaylist -> YandexCollectionRowText(
        title = item.playlist.title,
        subtitle = null,
    )
    is YandexCollectionItem.Artist -> YandexCollectionRowText(title = item.name, subtitle = null)
    is YandexCollectionItem.Mix -> YandexCollectionRowText(title = item.title, subtitle = null)
    is YandexCollectionItem.Unknown -> null
}

/**
 * One collection block (DEV): the first page of its items as text rows, from the block's own source address. Rows are
 * not tappable yet, and later pages are not loaded. A failed load shows a neutral message and a retry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexCollectionBlockScreen(
    block: YandexLandingBlock,
    provider: MusicProvider?,
    onBack: () -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    var attempt by remember(block.id) { mutableStateOf(0) }
    var loading by remember(block.id) { mutableStateOf(true) }
    var collection by remember(block.id) { mutableStateOf<YandexCollectionBlock?>(null) }
    var failure by remember(block.id) { mutableStateOf<MusicProviderFailure?>(null) }
    val source = block.collectionSource()

    LaunchedEffect(block.id, provider, attempt) {
        val yandex = provider as? YandexMusicProvider
        if (yandex == null || source == null) {
            collection = null
            failure = MusicProviderFailure.Unavailable
            loading = false
            return@LaunchedEffect
        }
        loading = true
        failure = null
        when (val result = withContext(Dispatchers.IO) {
            yandex.collectionEntities(source, page = 0, pageSize = COLLECTION_PAGE_SIZE)
        }) {
            is ProviderResult.Success -> collection = result.value
            is ProviderResult.Failure -> {
                collection = null
                failure = result.failure
            }
        }
        loading = false
    }

    val rows = collection?.items?.mapNotNull { collectionRowText(it) }.orEmpty()
    val failed = failure

    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = {
            MusicCollectionTopBar(
                title = block.title ?: collection?.title ?: stringResource(R.string.yandex_landing_block_untitled),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(Modifier.fillMaxSize().padding(innerPadding)) {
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
                else -> items(rows.indices.toList(), key = { index -> "row-$index" }) { index ->
                    CollectionRow(rows[index])
                }
            }
        }
    }
}

@Composable
private fun CollectionRow(row: YandexCollectionRowText) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(row.title, color = palette.textPrimary, fontSize = 15.sp)
        row.subtitle?.let { Text(it, color = palette.textSecondary, fontSize = 13.sp) }
    }
}
