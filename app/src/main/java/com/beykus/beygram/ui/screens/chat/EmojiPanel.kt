package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.background
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionInstant
import com.beykus.beygram.ui.motion.scrollToItemRespectingMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.ui.components.SystemEmojiFont
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.emojiPresentation
import kotlinx.coroutines.launch

/**
 * Emoji tab of the unified panel: standard emoji in a grid under group headers, a strip that jumps to a group and a delete
 * key. Tapping an emoji only reports it; the caller inserts it into the draft and keeps the panel open.
 */
@Composable
internal fun EmojiPanel(
    recents: List<String>,
    onEmoji: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    customEmoji: DockCustomEmoji? = null,
    onClearRecent: (() -> Unit)? = null,
    onRestoreRecent: (() -> Unit)? = null,
    restoringRecent: Boolean = false
) {
    val hasRecentOptions = onRestoreRecent != null
    val groups = remember(recents, hasRecentOptions) { EmojiCatalog.withRecent(recents, showEmpty = hasRecentOptions) }
    val headerIndexes = remember(groups) { groupHeaderIndexes(groups) }
    val packRows = customEmoji?.rows.orEmpty()
    val recentCustom = customEmoji?.recentIds.orEmpty()
    val recentIndex = groups.sumOf { 1 + it.emoji.size }
    val packsStart = recentIndex + if (recentCustom.isEmpty()) 0 else 1 + recentCustom.size
    val packIndexes = remember(packRows, packsStart) {
        packRows.mapIndexedNotNull { index, row ->
            (row as? PremiumEmojiRow.Header)?.let { it.setId to packsStart + index }
        }.toMap()
    }
    val gridState = rememberLazyGridState()
    val listMotionInstant = rememberMotionInstant(MotionToken.ListReorder)
    val scope = rememberCoroutineScope()
    // The strip highlights the last group whose header has scrolled to the top of the grid.
    val activeId by remember(groups, recentIndex) {
        derivedStateOf {
            val top = gridState.firstVisibleItemIndex
            if (top < recentIndex) groups.lastOrNull { (headerIndexes[it.id] ?: 0) <= top }?.id else null
        }
    }
    val activePackId by remember(customEmoji?.packs, packIndexes) {
        derivedStateOf {
            val packs = customEmoji?.packs ?: return@derivedStateOf null
            val top = gridState.firstVisibleItemIndex
            packs.lastOrNull { (packIndexes[it.id] ?: Int.MAX_VALUE) <= top }?.id
        }
    }
    val recentCustomSelected by remember(recentCustom, recentIndex, activePackId) {
        derivedStateOf {
            recentCustom.isNotEmpty() && activePackId == null && gridState.firstVisibleItemIndex >= recentIndex
        }
    }
    val scrolling by remember(gridState) { derivedStateOf { gridState.isScrollInProgress } }
    val parentPolicy = LocalEmojiAnimationPolicy.current
    Column(modifier) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalEmojiAnimationPolicy provides parentPolicy.copy(
                paused = parentPolicy.paused || scrolling,
                priority = EmojiAnimationPolicy.PRIORITY_GRID
            )
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(48.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
            groups.forEach { group ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "header-${group.id}") {
                    if (group.id == RECENT_EMOJI_GROUP_ID && onRestoreRecent != null) {
                        RecentEmojiHeader(
                            onRestore = onRestoreRecent,
                            onClear = onClearRecent?.takeIf { recents.isNotEmpty() || recentCustom.isNotEmpty() },
                            restoring = restoringRecent
                        )
                    } else if (group.id == RECENT_EMOJI_GROUP_ID && onClearRecent != null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { EmojiGroupHeader(stringResource(group.titleRes)) }
                            TextButton(onClick = onClearRecent) { Text(stringResource(R.string.emoji_clear_recent_short)) }
                        }
                    } else {
                        EmojiGroupHeader(stringResource(group.titleRes))
                    }
                }
                gridItems(group.emoji, key = { "${group.id}-$it" }) { emoji ->
                    EmojiCell(emoji = emoji, onClick = { onEmoji(emoji) })
                }
            }
            if (customEmoji != null) {
                val firstRecommended = customEmoji.packs.firstOrNull { it.id !in customEmoji.installedIds }?.id
                if (recentCustom.isNotEmpty()) {
                    item(key = "custom-recent-header", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { EmojiGroupHeader(stringResource(R.string.emoji_custom_recent)) }
                            if (onClearRecent != null && !hasRecentOptions) {
                                TextButton(onClick = onClearRecent) {
                                    Text(stringResource(R.string.emoji_clear_recent_short))
                                }
                            }
                        }
                    }
                    gridItems(recentCustom, key = { "custom-recent-$it" }) { id ->
                        DockCustomEmojiCell(id, customEmoji)
                    }
                }
                gridItems(
                    packRows,
                    key = { it.key },
                    span = { GridItemSpan(if (it is PremiumEmojiRow.Header) maxLineSpan else 1) }
                ) { row ->
                    when (row) {
                        is PremiumEmojiRow.Header -> {
                            LaunchedEffect(row.setId) { customEmoji.loadPack(row.setId) }
                            Column {
                                if (row.setId == firstRecommended) {
                                    EmojiGroupHeader(stringResource(R.string.emoji_recommended_sets))
                                }
                                DockEmojiPackHeader(row.setId, row.title, customEmoji)
                            }
                        }
                        is PremiumEmojiRow.Emoji -> DockCustomEmojiCell(row.customEmojiId, customEmoji)
                    }
                }
                if (customEmoji.failed) {
                    item(key = "custom-packs-retry", span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(onClick = customEmoji.retry) {
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                }
            }
            }
        }
        EmojiGroupStrip(
            groups = groups,
            activeId = activeId,
            onSelect = { group ->
                scope.launch { gridState.scrollToItemRespectingMotion(headerIndexes[group.id] ?: 0, motionInstant = listMotionInstant) }
            },
            onBackspace = onBackspace,
            customEmoji = customEmoji,
            recentCustomIndex = recentIndex.takeIf { recentCustom.isNotEmpty() },
            packIndexes = packIndexes,
            activePackId = activePackId,
            recentCustomSelected = recentCustomSelected,
            onSelectCustom = { index ->
                scope.launch { gridState.scrollToItemRespectingMotion(index, motionInstant = listMotionInstant) }
            }
        )
    }
}

@Composable
private fun RecentEmojiHeader(onRestore: () -> Unit, onClear: (() -> Unit)?, restoring: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { EmojiGroupHeader(stringResource(R.string.emoji_category_recent)) }
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.emoji_recent_options),
                    tint = beyGramPalette().textSecondary
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.emoji_restore_recent)) },
                    enabled = !restoring,
                    onClick = {
                        expanded = false
                        onRestore()
                    }
                )
                if (onClear != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.emoji_clear_recent)) },
                        onClick = {
                            expanded = false
                            onClear()
                        }
                    )
                }
            }
        }
    }
}

/** Grid item index of every group header. A group is one header item followed by one item per emoji. */
private fun groupHeaderIndexes(groups: List<EmojiGroup>): Map<String, Int> {
    val indexes = LinkedHashMap<String, Int>()
    var next = 0
    groups.forEach { group ->
        indexes[group.id] = next
        next += 1 + group.emoji.size
    }
    return indexes
}

@Composable
internal fun EmojiGroupHeader(title: String) {
    Text(
        title,
        color = beyGramPalette().textSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 4.dp).semantics { heading() }
    )
}

/** One emoji on a 48dp touch target; the glyph is 28sp so it reads well in the grid. */
@Composable
internal fun EmojiCell(emoji: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp)
            .clip(styledShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            emojiPresentation(emoji),
            fontSize = 28.sp,
            lineHeight = 28.sp,
            fontFamily = SystemEmojiFont,
            maxLines = 1
        )
    }
}

@Composable
private fun EmojiGroupStrip(
    groups: List<EmojiGroup>,
    activeId: String?,
    onSelect: (EmojiGroup) -> Unit,
    onBackspace: () -> Unit,
    customEmoji: DockCustomEmoji?,
    recentCustomIndex: Int?,
    packIndexes: Map<Long, Int>,
    activePackId: Long?,
    recentCustomSelected: Boolean,
    onSelectCustom: (Int) -> Unit
) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "standard-categories") {
                val track = if (LocalDesignSystem.current.usesGlassPanels) {
                    palette.surface2.copy(alpha = 0.42f)
                } else {
                    palette.surface2
                }
                Row(Modifier.clip(styledShape(24.dp)).background(track)) {
                    groups.forEach { group ->
                        EmojiGroupButton(
                            group = group,
                            selected = group.id == activeId,
                            onClick = { onSelect(group) }
                        )
                    }
                }
            }
            if (customEmoji != null) {
                if (recentCustomIndex != null || customEmoji.packs.isNotEmpty()) {
                    item(key = "custom-separator") {
                        Spacer(
                            Modifier.padding(horizontal = 6.dp)
                                .width(1.dp).height(24.dp).background(palette.divider)
                        )
                    }
                }
                if (recentCustomIndex != null) {
                    item(key = "custom-recents") {
                        CustomDockShortcut(
                            label = stringResource(R.string.emoji_custom_recent),
                            selected = recentCustomSelected,
                            onClick = { onSelectCustom(recentCustomIndex) }
                        ) {
                            Icon(Icons.Rounded.History, null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                rowItems(customEmoji.packs, key = { "custom-pack-${it.id}" }) { pack ->
                    CustomDockShortcut(
                        label = pack.title,
                        selected = activePackId == pack.id,
                        onClick = { packIndexes[pack.id]?.let(onSelectCustom) }
                    ) {
                        val cover = pack.covers.firstOrNull()
                        if (cover != null) DockCustomEmojiCell(cover, customEmoji, animated = false, onClick = null)
                        else Text(pack.title.take(1), fontSize = 16.sp)
                    }
                }
            }
        }
        if (customEmoji != null) {
            IconButton(onClick = customEmoji.onPackOrder, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Tune, stringResource(R.string.pack_order_settings), tint = palette.textSecondary)
            }
        }
        IconButton(onClick = onBackspace, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Backspace, stringResource(R.string.emoji_backspace), tint = palette.textSecondary)
        }
    }
}

@Composable
private fun EmojiGroupButton(group: EmojiGroup, selected: Boolean, onClick: () -> Unit) {
    val palette = beyGramPalette()
    val label = stringResource(group.titleRes)
    Box(
        Modifier.size(48.dp)
            .clip(CircleShape)
            .background(if (selected) palette.accentSoft else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            group.icon,
            contentDescription = null,
            tint = if (selected) palette.accent else palette.textSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun CustomDockShortcut(label: String, selected: Boolean, onClick: () -> Unit, body: @Composable () -> Unit) {
    val palette = beyGramPalette()
    Box(
        Modifier.size(48.dp)
            .clip(CircleShape)
            .background(if (selected) palette.accentSoft else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { body() }
}
