package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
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
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.yandex.YandexLandingSkeleton
import com.beykus.beygram.data.yandex.YandexLandingBlock
import com.beykus.beygram.data.yandex.YandexMusicProvider
import com.beykus.beygram.data.yandex.shareYandexSubscriptionDiagnostics
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.screens.music.MusicChoiceChip
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicEmptyText
import com.beykus.beygram.ui.screens.music.MusicLoadingRow
import com.beykus.beygram.ui.screens.music.MusicRetryRow
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.musicCard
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

/**
 * A landing page (DEV): its title and the titles of its blocks, in the server's order. A block with a landing source
 * address opens its first page of items; a failed load shows a neutral message, retry and a diagnostics share with counts
 * and the failure name only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YandexLandingScreen(
    landingId: String,
    provider: MusicProvider?,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit = {},
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember(landingId) { mutableStateOf(0) }
    var loading by remember(landingId) { mutableStateOf(true) }
    var skeleton by remember(landingId) { mutableStateOf<YandexLandingSkeleton?>(null) }
    var failure by remember(landingId) { mutableStateOf<MusicProviderFailure?>(null) }
    var diagnosticsError by remember(landingId) { mutableStateOf<String?>(null) }
    val selectedTabs = remember(landingId) { mutableStateMapOf<String, Int>() }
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
    val rows = skeleton?.let { landingRows(it.blocks, selectedTabs, context.getString(R.string.yandex_landing_block_untitled)) { n -> context.getString(R.string.yandex_landing_tab_fallback, n) } }.orEmpty()
    val failed = failure
    // Counts and the failure name only: no ids, tokens or account data reach the share.
    val summary = "Landing page: failure ${failed?.name ?: "none"}, blocks ${current?.blocks?.size ?: 0}"

    Scaffold(
        modifier = Modifier.glassScreenBackground(design, palette.screen),
        containerColor = Color.Transparent,
        topBar = {
            MusicCollectionTopBar(
                title = current?.title ?: stringResource(R.string.yandex_landing_entry),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        ) {
            when {
                loading -> item(key = "loading") { MusicLoadingRow() }
                failed != null -> {
                    item(key = "failure") {
                        MusicRetryRow(
                            text = stringResource(R.string.yandex_landing_error),
                            onRetry = { attempt += 1 },
                        )
                    }
                    item(key = "diagnostics") {
                        TextButton(onClick = {
                            scope.launch { diagnosticsError = shareYandexSubscriptionDiagnostics(context, summary) }
                        }) {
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
                current != null && current.blocks.isEmpty() -> {
                    item(key = "empty") { MusicEmptyText(stringResource(R.string.yandex_landing_empty)) }
                }
                current != null -> {
                    items(rows, key = { row -> row.key }) { row ->
                        when (row) {
                            is LandingRow.Title -> LandingBlockTitle(
                                title = row.title,
                                onClick = row.block.collectionSource()?.let { { openBlock = row.block } },
                            )
                            is LandingRow.Tabs -> LandingTabStrip(
                                titles = row.titles,
                                selected = row.selected,
                                onSelect = { selectedTabs[row.blockId] = it },
                            )
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun LandingBlockTitle(title: String, onClick: (() -> Unit)?) {
    val palette = beyGramPalette()
    Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 5.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .musicCard()
                .let { if (onClick != null) it.clickable(onClick = onClick) else it }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onClick != null) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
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

/** One row of the landing list: a block title, or the tab strip of a TABS block. */
private sealed interface LandingRow {
    val key: String

    data class Title(override val key: String, val title: String, val block: YandexLandingBlock) : LandingRow

    data class Tabs(
        override val key: String,
        val blockId: String,
        val titles: List<String>,
        val selected: Int,
    ) : LandingRow
}

/**
 * The rows of a landing page: each plain block is a title row; a TABS block is a tab strip followed by the blocks of its
 * selected tab. [selectedTabs] holds the tab the person picked per block; without a pick the server's index is used.
 */
private fun landingRows(
    blocks: List<YandexLandingBlock>,
    selectedTabs: Map<String, Int>,
    untitled: String,
    tabFallback: (Int) -> String,
): List<LandingRow> = buildList {
    blocks.forEachIndexed { index, block ->
        val tabs = block.tabs
        if (tabs == null) {
            add(LandingRow.Title("$index-${block.id}", block.title ?: untitled, block))
        } else {
            val selected = selectedTabs[block.id] ?: tabs.selectedIndex
            add(
                LandingRow.Tabs(
                    key = "$index-${block.id}-tabs",
                    blockId = block.id,
                    titles = tabs.tabs.mapIndexed { i, tab -> tab.title ?: tabFallback(i + 1) },
                    selected = selected,
                ),
            )
            tabs.tabs.getOrNull(selected)?.blocks.orEmpty().forEachIndexed { blockIndex, inner ->
                add(LandingRow.Title("$index-$selected-$blockIndex-${inner.id}", inner.title ?: untitled, inner))
            }
        }
    }
}
