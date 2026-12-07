package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import com.beykus.beygram.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.StickerSetSummary
import com.beykus.beygram.ui.components.beyGramPalette
import kotlinx.coroutines.flow.StateFlow

/** Search replaces the header, so return focus to the restored entry after its new node attaches. */
@Composable
internal fun StickerPanelNavigationHeader(
    view: StickerPanelView,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
    onSelectTab: (StickerPanelTab) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val searchField = remember { FocusRequester() }
    val searchButton = remember { FocusRequester() }
    var wasSearching by remember { mutableStateOf(false) }
    val searchActive = view.searchActive
    if (searchActive) {
        StickerPanelSearchHeader(view.query, placeholder, searchField, onQueryChange, onBack, onClose)
    } else {
        StickerPanelHeader(
            selectedTab = view.tab,
            canGoBack = view.canGoBack,
            showSearch = true,
            onBack = onBack,
            onSearch = onSearch,
            onClose = onClose,
            onSelectTab = onSelectTab,
            searchModifier = Modifier.focusRequester(searchButton),
        )
    }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            searchField.requestFocus()
        } else {
            keyboard?.hide()
            if (wasSearching) searchButton.requestFocus()
        }
        wasSearching = searchActive
    }
}

@Composable
internal fun StickerPanelHeader(
    selectedTab: StickerPanelTab,
    canGoBack: Boolean,
    showSearch: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
    onSelectTab: (StickerPanelTab) -> Unit,
    searchModifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (canGoBack) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), tint = palette.textSecondary)
            }
        }
        StickerPanelTabs(selectedTab, onSelectTab, Modifier.weight(1f))
        if (showSearch) {
            IconButton(onClick = onSearch, modifier = searchModifier.size(48.dp)) {
                Icon(Icons.Rounded.Search, stringResource(R.string.sticker_panel_search), tint = palette.textSecondary)
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, stringResource(R.string.sticker_panel_close), tint = palette.textSecondary)
        }
    }
}

@Composable
internal fun StickerPanelSearchHeader(
    query: String,
    placeholder: String,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit
) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(start = 4.dp, end = 4.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), tint = palette.textSecondary)
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            placeholder = { Text(placeholder, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            stringResource(R.string.sticker_panel_clear_search),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else null,
            singleLine = true,
            shape = styledShape(14.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.divider,
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                cursorColor = palette.accent,
                focusedContainerColor = palette.surface2,
                unfocusedContainerColor = palette.surface2
            )
        )
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, stringResource(R.string.sticker_panel_close), tint = palette.textSecondary)
        }
    }
}

@Composable
private fun StickerPanelTabs(selected: StickerPanelTab, onSelect: (StickerPanelTab) -> Unit, modifier: Modifier) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    // The segmented control is a control, not a pane: in Liquid Glass it is a translucent wash so the material behind
    // it stays visible, and the selected tab keeps the accent. Other styles keep the opaque tonal strip.
    val track = if (design.usesGlassPanels) palette.surface2.copy(alpha = 0.42f) else palette.surface2
    Row(
        modifier.padding(vertical = 2.dp)
            .clip(styledShape(14.dp))
            .background(track)
            .padding(2.dp)
    ) {
        PanelTab(
            label = stringResource(R.string.sticker_panel_tab_emoji),
            selected = selected == StickerPanelTab.Emoji,
            onClick = { onSelect(StickerPanelTab.Emoji) },
            modifier = Modifier.weight(1f)
        )
        PanelTab(
            label = stringResource(R.string.sticker_panel_tab_stickers),
            selected = selected == StickerPanelTab.Stickers,
            onClick = { onSelect(StickerPanelTab.Stickers) },
            modifier = Modifier.weight(1f)
        )
        PanelTab(
            label = stringResource(R.string.sticker_panel_tab_gifs),
            selected = selected == StickerPanelTab.Gifs,
            onClick = { onSelect(StickerPanelTab.Gifs) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PanelTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val palette = beyGramPalette()
    Box(
        modifier.heightIn(min = 48.dp).clip(styledShape(12.dp))
            .background(if (selected) palette.accent else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) palette.onAccent else palette.textPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun StickerSectionStrip(
    view: StickerPanelView,
    setsState: PickerLoad<List<StickerSetSummary>>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onRecent: () -> Unit,
    onFavorites: () -> Unit,
    onPack: (StickerSetSummary) -> Unit,
    onPackMenu: (StickerSetSummary) -> Unit,
    onRetrySets: () -> Unit
) {
    val palette = beyGramPalette()
    LazyRow(
        Modifier.fillMaxWidth().heightIn(min = 54.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item(key = "recent") {
            SectionPill(
                label = stringResource(R.string.sticker_panel_recent),
                icon = Icons.Rounded.History,
                selected = view.section == StickerPanelSection.Recent,
                onClick = onRecent,
                iconOnly = true
            )
        }
        item(key = "favorites") {
            SectionPill(
                label = stringResource(R.string.sticker_panel_favorites),
                icon = Icons.Rounded.Star,
                selected = view.section == StickerPanelSection.Favorites,
                onClick = onFavorites,
                iconOnly = true
            )
        }
        when (setsState) {
            PickerLoad.Loading -> item(key = "sets_loading") {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = palette.accent, strokeWidth = 2.dp)
                }
            }
            is PickerLoad.Failed -> item(key = "sets_retry") {
                TextButton(onClick = onRetrySets, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.common_retry))
                }
            }
            else -> {
                val sets = setsState.readyValue().orEmpty()
                rowItems(sets, key = { "pack-${it.id}" }) { summary ->
                    PackChip(
                        summary = summary,
                        selected = view.section == StickerPanelSection.Pack && view.selectedSetId == summary.id,
                        observeFile = observeFile,
                        downloadFile = downloadFile,
                        onOpen = { onPack(summary) },
                        onLongPress = { onPackMenu(summary) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    iconOnly: Boolean = false
) {
    val palette = beyGramPalette()
    Row(
        Modifier.heightIn(min = 48.dp)
            .then(if (iconOnly) Modifier.width(48.dp) else Modifier)
            .clip(RoundedCornerShape(50))
            .background(if (selected) palette.accentSoft else palette.surface2)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .then(if (iconOnly) Modifier.semantics { contentDescription = label } else Modifier.padding(horizontal = 14.dp)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) palette.accent else palette.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        if (!iconOnly) {
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                color = if (selected) palette.accentInk else palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PackChip(
    summary: StickerSetSummary,
    selected: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onOpen: () -> Unit,
    onLongPress: () -> Unit
) {
    val palette = beyGramPalette()
    val description = stringResource(R.string.sticker_panel_pack_description, summary.title, summary.size)
    Box(
        Modifier.size(48.dp)
            .clip(styledShape(14.dp))
            .background(if (selected) palette.accentSoft else palette.surface2)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.sticker_panel_open_pack),
                onLongClickLabel = stringResource(R.string.sticker_panel_pack_menu),
                onClick = onOpen,
                onLongClick = onLongPress
            )
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        val cover = summary.cover
        if (cover != null) {
            // Covers are downloaded by the chip itself only while the strip is visible.
            StickerPanelArtwork(
                item = cover,
                modifier = Modifier.size(36.dp).clip(styledShape(10.dp)),
                observeFile = observeFile,
                downloadFile = downloadFile,
                maxDimension = 128,
                thumbnailOnly = true
            )
        } else {
            Box(
                Modifier.size(36.dp).clip(styledShape(10.dp)).background(palette.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(summary.title.take(1), color = palette.accentInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }

    }
}
