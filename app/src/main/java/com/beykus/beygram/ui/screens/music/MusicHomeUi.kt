package com.beykus.beygram.ui.screens.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.ui.components.Button
import com.beykus.beygram.ui.components.LocalNavigationDock
import com.beykus.beygram.ui.components.LocalScreenChromeOnGlass
import com.beykus.beygram.ui.components.OutlinedButton
import com.beykus.beygram.ui.components.SearchField
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.groupSurfaceColor
import com.beykus.beygram.ui.components.topAppBarSurface
import com.beykus.beygram.ui.design.ChipSelectionTone
import com.beykus.beygram.ui.design.GlassEdge
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.corner
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.playback.NowPlayingBar
import com.beykus.beygram.ui.screens.playback.TrackArtwork

/*
 * Building blocks of the music screen, shared by every source tab: the same card, heading, tile, cover card and track
 * row as the settings, so each design style and theme reaches the screen without code of its own.
 */

/** Side margin of the music screen content. */
internal val MusicScreenGutter = 16.dp

/** Gap between tiles and cover cards. */
private val MusicGridGap = 10.dp

/** The group card of the current style: a glass card in Liquid Glass, the tonal or plain surface elsewhere. */
@Composable
internal fun Modifier.musicCard(): Modifier {
    val design = LocalDesignSystem.current
    return glassCard(design, groupSurfaceColor(), beyGramPalette().textSecondary, RoundedCornerShape(design.shapes.card))
}

/** A card that holds rows, such as the short track list. */
@Composable
internal fun MusicCardColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter).musicCard().padding(vertical = 4.dp),
        content = content
    )
}

/**
 * Heading of a group, in the style of the settings headings and announced as a heading. [actionLabel] adds a button on
 * the right, such as «Все».
 */
@Composable
internal fun MusicGroupHeading(title: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 22.dp, end = 10.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (design.mainScreen.sectionLabelUppercase) title.uppercase() else title,
            color = palette.textSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = design.mainScreen.sectionLabelTracking,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (actionLabel != null) TextButton(onClick = onAction) {
            Text(actionLabel, color = palette.accent)
        }
    }
}

/** Lays [count] cells out in rows of [columns] with the grid gap; [cell] draws the cell at an index. */
@Composable
internal fun MusicGrid(count: Int, columns: Int, cell: @Composable (Int) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter),
        verticalArrangement = Arrangement.spacedBy(MusicGridGap)
    ) {
        for (start in 0 until count step columns) {
            MusicGridRow(start = start, count = count, columns = columns, cell = cell)
        }
    }
}

/**
 * The same grid as [MusicGrid], one lazy item per row, for a grid that can grow long such as all playlists of the
 * library: only the rows on screen are composed and keep their covers.
 */
internal fun LazyListScope.musicGridRows(key: String, count: Int, columns: Int, cell: @Composable (Int) -> Unit) {
    val rows = (count + columns - 1) / columns
    items(rows, key = { row -> "$key-$row" }) { row ->
        Box(
            Modifier.fillMaxWidth()
                .padding(horizontal = MusicScreenGutter)
                .padding(top = if (row == 0) 0.dp else MusicGridGap)
        ) {
            MusicGridRow(start = row * columns, count = count, columns = columns, cell = cell)
        }
    }
}

@Composable
private fun MusicGridRow(start: Int, count: Int, columns: Int, cell: @Composable (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MusicGridGap)) {
        for (index in start until start + columns) {
            Box(Modifier.weight(1f)) { if (index < count) cell(index) }
        }
    }
}

/** Columns of cover cards for the available width: three on a phone, more on a wide screen. */
@Composable
internal fun MusicCoverGrid(count: Int, cell: @Composable (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = coverColumns(maxWidth)
        MusicGrid(count = count, columns = columns, cell = cell)
    }
}

/** Two tiles per row on a phone, up to four on a wide screen. */
@Composable
internal fun MusicTileGrid(count: Int, cell: @Composable (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / 200.dp).toInt().coerceIn(2, 4)
        MusicGrid(count = count, columns = columns, cell = cell)
    }
}

internal fun coverColumns(width: Dp): Int = (width / 124.dp).toInt().coerceIn(3, 8)

/** A quick-access tile: icon, name and how many tracks it holds. [count] null hides the count while it is looked up. */
@Composable
internal fun MusicQuickTile(icon: ImageVector, title: String, count: String?, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 72.dp)
            .musicCard()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = palette.accentInk, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null) Text(
                count,
                color = palette.textSecondary,
                fontSize = 13.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * A playlist or album in the grid: a square cover, the name and one line under it. [cover] draws the square; it gets a
 * modifier that fills the cell.
 */
@Composable
internal fun MusicCoverCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    cover: @Composable (Modifier) -> Unit
) {
    val palette = beyGramPalette()
    Column(
        Modifier.fillMaxWidth()
            .clip(styledShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(bottom = 6.dp)
    ) {
        cover(Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            color = palette.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        if (subtitle != null) Text(
            subtitle,
            color = palette.textSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

/** Gray stand-ins for tiles and rows while a library is read, so the screen keeps its shape. */
@Composable
internal fun MusicLoadingSkeleton() {
    val palette = beyGramPalette()
    val block = palette.textSecondary.copy(alpha = 0.12f)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        MusicTileGrid(count = 4) {
            Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(LocalDesignSystem.current.shapes.card)).background(block))
        }
        Spacer(Modifier.height(20.dp))
        MusicCardColumn {
            repeat(3) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(44.dp).clip(styledShape(12.dp)).background(block))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(CircleShape).background(block))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(CircleShape).background(block))
                    }
                }
            }
        }
    }
}

/**
 * Head of a collection screen, the same for a stored playlist and a source playlist or album: cover, title, a subtitle
 * (description, owner, or artist and year) and the summary of count and length. [cover] fills the given modifier.
 */
@Composable
internal fun MusicCollectionHeader(
    title: String,
    subtitle: String,
    summary: String,
    cover: @Composable (Modifier) -> Unit
) {
    val palette = beyGramPalette()
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.accentSoft.copy(alpha = 0.28f),
                        Color.Transparent,
                    )
                )
            )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.shadow(8.dp, styledShape(20.dp))) {
                cover(Modifier.size(124.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                if (subtitle.isNotBlank()) Text(
                    subtitle,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 5.dp)
                )
                if (summary.isNotBlank()) Text(
                    summary,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

/**
 * The cover of a collection screen, filling [modifier]: its picture, or the generated placeholder. A liked or favorites
 * list without a picture of its own shows a heart on the accent tile instead of the note.
 */
@Composable
internal fun MusicPlaylistCoverFill(coverPath: String?, modifier: Modifier, liked: Boolean = false) {
    val palette = beyGramPalette()
    val cornerRadius = LocalDesignSystem.current.shapes.corner(20.dp)
    if (liked && coverPath == null) {
        Box(
            modifier.clip(RoundedCornerShape(cornerRadius)).background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Favorite, null, tint = palette.accentInk, modifier = Modifier.size(44.dp))
        }
    } else {
        TrackArtwork(
            artworkPath = coverPath,
            audioPath = null,
            modifier = modifier,
            background = palette.accentSoft,
            tint = palette.accentInk,
            symbolSize = 40.dp,
            cornerRadius = cornerRadius
        )
    }
}

/**
 * The top bar of every collection screen, the same for a stored playlist, a smart collection and a source playlist or
 * album: back, the title on one line, then the actions of the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicCollectionTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val palette = beyGramPalette()
    TopAppBar(
        modifier = Modifier.topAppBarSurface(),
        title = {
            Text(
                title,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    stringResource(R.string.common_back),
                    tint = palette.textPrimary
                )
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.surface)
    )
}

/** Play and shuffle under the header of a collection screen. Both are off while the list has nothing to play. */
@Composable
internal fun MusicCollectionActions(enabled: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = onPlay,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
        ) {
            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(stringResource(R.string.music_play), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = onShuffle,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
        ) {
            Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(stringResource(R.string.player_shuffle), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A list that failed to load: what went wrong, then the retry button. The rows above it, if any, stay on screen. */
@Composable
internal fun MusicRetryRow(text: String, onRetry: () -> Unit) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 16.dp)) {
        Text(text, color = palette.textSecondary, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.yandex_library_retry))
        }
    }
}

/**
 * One choice of a row of single-choice chips, drawn with the selection the style asks for ([ChipSelectionTone]): a filled
 * accent, a tonal glass, an underline, the outlined filter chip with a check, or the ink of Signature. The touch target
 * is at least 48 dp around the chip.
 */
@Composable
internal fun MusicChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val tone = design.mainScreen.chipSelection
    val shape = RoundedCornerShape(design.shapes.corner(design.mainScreen.chipRadius))
    val container: Modifier = when (tone) {
        ChipSelectionTone.Filled -> Modifier.background(if (selected) palette.accent else palette.surface2, shape)
        ChipSelectionTone.Tonal ->
            if (selected) Modifier.background(palette.accentSoft, shape)
            else Modifier.glassCard(design, palette.surface2, palette.textSecondary, shape)
        ChipSelectionTone.Underlined -> Modifier
        ChipSelectionTone.Filter ->
            if (selected) Modifier.background(palette.accentSoft, shape)
            else Modifier.border(1.dp, palette.divider, shape)
        ChipSelectionTone.Ink -> if (selected) Modifier.background(palette.textPrimary, shape) else Modifier
    }
    val labelColor = when (tone) {
        ChipSelectionTone.Filled -> if (selected) palette.onAccent else palette.textPrimary
        ChipSelectionTone.Tonal, ChipSelectionTone.Underlined -> if (selected) palette.accentInk else palette.textPrimary
        ChipSelectionTone.Filter -> if (selected) palette.accentInk else palette.textSecondary
        ChipSelectionTone.Ink -> if (selected) palette.screen else palette.textSecondary
    }
    Box(
        Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .then(container)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected && tone == ChipSelectionTone.Filter) {
                Icon(Icons.Rounded.Check, null, tint = labelColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                label,
                color = labelColor,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected && tone == ChipSelectionTone.Underlined) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(palette.accent))
        }
    }
}

// ===================================================================================================================
// Music 2.0 — Radical Redesign Primitives ("Acoustic Stage & Vinyl Editorial")
// ===================================================================================================================

@Immutable
internal data class MusicScaffoldInsets(
    val top: Dp = 0.dp,
    val bottom: Dp = 0.dp,
) {
    companion object {
        val None = MusicScaffoldInsets()
    }
}

/**
 * Full-bleed scaffold for Music 2.0 screens.
 * Records the scrolling body into a single [GlassBackdrop] when Liquid Glass is active, and hosts both the floating
 * [topBar] and the floating [bottomBar] (e.g. [NowPlayingBar]) as siblings above the backdrop so glass panels refract
 * real scrolling covers and the acoustic stage beneath them.
 */
@Composable
internal fun MusicGlassScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable (onGlass: Boolean) -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.(insets: MusicScaffoldInsets) -> Unit,
) {
    val design = LocalDesignSystem.current
    val navigationDock = LocalNavigationDock.current
    val palette = beyGramPalette()
    val records = design.recordsGlassBackdrop
    val density = LocalDensity.current
    var topHeightPx by remember { mutableIntStateOf(0) }
    var bottomHeightPx by remember { mutableIntStateOf(0) }
    val insets = MusicScaffoldInsets(
        top = with(density) { topHeightPx.toDp() },
        bottom = with(density) { bottomHeightPx.toDp() },
    )

    if (!records) {
        Box(modifier.fillMaxSize()) {
            content(insets)
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topHeightPx = it.height }
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            ) {
                topBar(false)
            }
            if (bottomBar != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = navigationDock.contentInset)
                        .onSizeChanged { bottomHeightPx = it.height }
                ) {
                    bottomBar()
                }
            }
        }
        return
    }

    val backdrop = rememberGlassBackdrop()
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop)
        ) {
            CompositionLocalProvider(
                LocalGlassBackdrop provides null,
                LocalScreenChromeOnGlass provides false,
            ) {
                content(insets)
            }
        }
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topHeightPx = it.height }
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            ) {
                topBar(true)
            }
            if (bottomBar != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = navigationDock.contentInset)
                        .onSizeChanged { bottomHeightPx = it.height }
                ) {
                    bottomBar()
                }
            }
        }
    }
}

/**
 * Unified Music 2.0 floating top chrome:
 * - Left: Back orb
 * - Center: Compact source picker, or a title with the picker below it when three labels need more room
 * - Right: Unified Search & Settings orbs (eliminating duplicate search bars)
 *
 * Transitions smoothly from transparent over the full-bleed hero ([scrolledFraction] = 0) to a frosted glass or
 * tonal bar as the list scrolls underneath.
 */
@Composable
internal fun MusicFloatingChromeBar(
    title: String,
    scrolledFraction: Float,
    showSourceSwitch: Boolean,
    selectedSource: MusicHomeSource,
    providerLabel: String,
    onSelectSource: (MusicHomeSource) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onGlass: Boolean,
    soundCloudLabel: String = "",
    showSoundCloud: Boolean = false,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val backdrop = LocalGlassBackdrop.current
    val settledScroll = scrolledFraction.coerceIn(0f, 1f)
    val barAlpha by animateFloatAsState(
        targetValue = if (settledScroll > 0.06f) 1f else 0f,
        label = "musicChromeFade"
    )

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sourcePickerBelow = showSourceSwitch && showSoundCloud &&
            (maxWidth < 420.dp || LocalDensity.current.fontScale >= 1.5f)
        if (barAlpha > 0.01f) {
            if (onGlass && backdrop != null && design.usesGlassPanels) {
                GlassPanel(
                    design = design,
                    tint = palette.surface.copy(alpha = (palette.surface.alpha * barAlpha).coerceIn(0.62f, 0.94f)),
                    rim = palette.textSecondary,
                    backdropBase = palette.screen,
                    shape = RoundedCornerShape(0.dp),
                    edge = GlassEdge.BottomHairline,
                    lensOnFreeEdge = true,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(barAlpha),
                ) {}
            } else {
                Box(
                    Modifier
                        .matchParentSize()
                        .alpha(barAlpha)
                        .background(palette.surface.copy(alpha = 0.94f))
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .alpha(barAlpha)
                        .background(palette.divider)
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicChromeOrbButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onBack,
                )

                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (showSourceSwitch && !sourcePickerBelow) {
                        MusicCompactSourcePill(
                            selected = selectedSource,
                            providerLabel = providerLabel,
                            onSelect = onSelectSource,
                            soundCloudLabel = soundCloudLabel,
                            showSoundCloud = showSoundCloud,
                        )
                    } else {
                        Text(
                            text = title,
                            color = palette.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                MusicChromeOrbButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.music_search_action),
                    onClick = onSearch,
                )
                MusicChromeOrbButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.music_settings_title),
                    onClick = onSettings,
                )
            }
            if (sourcePickerBelow) {
                MusicSourceSwitch(
                    selected = selectedSource,
                    providerLabel = providerLabel,
                    onSelect = onSelectSource,
                    soundCloudLabel = soundCloudLabel,
                    showSoundCloud = showSoundCloud,
                )
            }
        }
    }
}

@Composable
private fun MusicChromeOrbButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    if (design.usesGlassPanels) palette.surface.copy(alpha = 0.56f)
                    else palette.surface2.copy(alpha = 0.72f)
                )
                .border(0.75.dp, palette.divider.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, tint = palette.textPrimary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun MusicCompactSourcePill(
    selected: MusicHomeSource,
    providerLabel: String,
    onSelect: (MusicHomeSource) -> Unit,
    soundCloudLabel: String = "",
    showSoundCloud: Boolean = false,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val pillShape = CircleShape
    Row(
        Modifier
            .clip(pillShape)
            .background(
                if (design.usesGlassPanels) palette.surface.copy(alpha = 0.62f)
                else palette.surface2.copy(alpha = 0.88f)
            )
            .border(0.75.dp, palette.divider.copy(alpha = 0.6f), pillShape)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MusicCompactSourceSegment(
            label = stringResource(R.string.music_source_telegram),
            selected = selected == MusicHomeSource.Telegram,
            onClick = { onSelect(MusicHomeSource.Telegram) },
        )
        MusicCompactSourceSegment(
            label = providerLabel,
            selected = selected == MusicHomeSource.Provider,
            onClick = { onSelect(MusicHomeSource.Provider) },
        )
        if (showSoundCloud) MusicCompactSourceSegment(
            label = soundCloudLabel,
            selected = selected == MusicHomeSource.SoundCloud,
            onClick = { onSelect(MusicHomeSource.SoundCloud) },
        )
    }
}

@Composable
private fun MusicCompactSourceSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.TabSelect)
    val fill by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else Color.Transparent,
        animationSpec = motion.animationSpec(),
        label = "compactSourceFill",
    )
    val fontScale = LocalDensity.current.fontScale
    val cappedSize = if (fontScale > 1.35f) (13f * 1.35f / fontScale).sp else 13.sp
    Box(
        Modifier
            .heightIn(min = 32.dp)
            .clip(CircleShape)
            .background(fill)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) palette.accentInk else palette.textSecondary,
            fontSize = cappedSize,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Editorial section header with bold tight-tracked title, optional tabular count pill, optional inline filter
 * toggle button, and optional trailing action.
 */
@Composable
internal fun MusicEditorialSectionHeader(
    title: String,
    count: Int? = null,
    filterActive: Boolean = false,
    onToggleFilter: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val palette = beyGramPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = MusicScreenGutter, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val scale = LocalDensity.current.fontScale
            val headerSize = if (scale > 1.45f) (19f * 1.45f / scale).sp else 19.sp
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = headerSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            if (count != null && count > 0) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(palette.surface2)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = count.toString(),
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                    )
                }
            }
        }
        if (onToggleFilter != null) {
            IconButton(onClick = onToggleFilter, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (filterActive) Icons.Rounded.Close else Icons.Rounded.FilterList,
                    contentDescription = stringResource(R.string.music_filter_toggle),
                    tint = if (filterActive) palette.accent else palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = palette.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

/** Expandable inline collection filter bar, shown only when toggled from [MusicEditorialSectionHeader]. */
@Composable
internal fun MusicInlineFilterBar(
    visible: Boolean,
    query: String,
    onChange: (String) -> Unit,
    placeholder: String,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = MusicScreenGutter, vertical = 6.dp)) {
            SearchField(
                query = query,
                onChange = onChange,
                placeholder = placeholder,
            )
        }
    }
}

/**
 * Horizontal strip of compact metric pills (Favorites, Recent, Downloaded, Smart Collections), replacing the bulky
 * 2x2 tile grid with scannable high-density access.
 */
@Composable
internal fun MusicVaultStrip(
    count: Int,
    item: @Composable (index: Int) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = MusicScreenGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(count) { index -> item(index) }
    }
}

@Composable
internal fun MusicVaultPill(
    icon: ImageVector,
    title: String,
    count: Int?,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = CircleShape
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .glassCard(design, groupSurfaceColor(), palette.textSecondary, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = palette.accentInk, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = count.toString(),
                color = palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
    }
}

/**
 * Featured "Мне нравится" hero card in the horizontal playlist shelf: layered gradient, luminous heart emblem,
 * tabular track count, and instant play orb.
 */
@Composable
internal fun MusicFeaturedLikedCard(
    title: String,
    subtitle: String,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
) {
    val palette = beyGramPalette()
    val shape = styledShape(18.dp)
    Box(
        Modifier
            .width(148.dp)
            .height(188.dp)
            .shadow(4.dp, shape, ambientColor = palette.accent.copy(alpha = 0.25f))
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.accent,
                        palette.accent.copy(alpha = 0.78f),
                        palette.accentSoft,
                    )
                )
            )
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(14.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.TopStart)
                .size(38.dp)
                .clip(CircleShape)
                .background(palette.onAccent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Favorite, null, tint = palette.onAccent, modifier = Modifier.size(20.dp))
        }
        if (onPlay != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.onAccent)
                    .clickable(role = Role.Button, onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = palette.accent, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(
                text = title,
                color = palette.onAccent,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = palette.onAccent.copy(alpha = 0.85f),
                fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Rich shelf card for horizontal playlist browsing (`148.dp` cover + crisp editorial caption).
 */
@Composable
internal fun MusicShelfCoverCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    cover: @Composable (Modifier) -> Unit,
) {
    val palette = beyGramPalette()
    Column(
        Modifier
            .width(140.dp)
            .clip(styledShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        cover(Modifier.size(140.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            color = palette.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/**
 * High-density compact horizontal album card (`52.dp` cover + bold title + artist/year), allowing 2 columns on phones
 * and 3-4 on wide screens.
 */
@Composable
internal fun MusicCompactAlbumCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    cover: @Composable (Modifier) -> Unit,
) {
    val palette = beyGramPalette()
    val shape = styledShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .musicCard()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover(Modifier.size(48.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun compactAlbumColumns(width: Dp): Int = (width / 172.dp).toInt().coerceIn(2, 4)

/**
 * Shared Music 2.0 scaffold for secondary/sub-screens (Wave Wheel, Landing Showcase, Listening History, Artist,
 * Collection Block): full-bleed scrolling body recorded into [GlassBackdrop], transparent-to-glass floating top bar,
 * and floating [NowPlayingBar] at the bottom.
 */
@Composable
internal fun MusicSubscreenScaffold(
    title: String,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    alwaysShowTitle: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.(insets: MusicScaffoldInsets) -> Unit,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val scrolledFraction by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 110f).coerceIn(0f, 1f)
        }
    }
    val resolvedBottomBar: @Composable () -> Unit = bottomBar ?: {
        Column(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
            PreviewNowBar()
            NowPlayingBar(bottomInset = true, floatingDock = design.usesGlassPanels)
        }
    }
    MusicGlassScaffold(
        modifier = Modifier.fillMaxSize().background(palette.screen),
        topBar = { onGlass ->
            MusicSubscreenFloatingBar(
                title = title,
                scrolledFraction = scrolledFraction,
                alwaysShowTitle = alwaysShowTitle,
                onBack = onBack,
                onGlass = onGlass,
                actions = actions,
            )
        },
        bottomBar = resolvedBottomBar,
        content = content,
    )
}

@Composable
internal fun MusicSubscreenFloatingBar(
    title: String,
    scrolledFraction: Float,
    alwaysShowTitle: Boolean,
    onBack: () -> Unit,
    onGlass: Boolean,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val backdrop = LocalGlassBackdrop.current
    val settledScroll = scrolledFraction.coerceIn(0f, 1f)
    val barAlpha by animateFloatAsState(
        targetValue = if (settledScroll > 0.06f) 1f else 0f,
        label = "subscreenChromeFade",
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (alwaysShowTitle || settledScroll > 0.35f) 1f else 0f,
        label = "subscreenTitleFade",
    )

    Box(Modifier.fillMaxWidth()) {
        if (barAlpha > 0.01f) {
            if (onGlass && backdrop != null && design.usesGlassPanels) {
                GlassPanel(
                    design = design,
                    tint = palette.surface.copy(alpha = (palette.surface.alpha * barAlpha).coerceIn(0.62f, 0.94f)),
                    rim = palette.textSecondary,
                    backdropBase = palette.screen,
                    shape = RoundedCornerShape(0.dp),
                    edge = GlassEdge.BottomHairline,
                    lensOnFreeEdge = true,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(barAlpha),
                ) {}
            } else {
                Box(
                    Modifier
                        .matchParentSize()
                        .alpha(barAlpha)
                        .background(palette.surface.copy(alpha = 0.94f))
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .alpha(barAlpha)
                        .background(palette.divider)
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicChromeOrbButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                onClick = onBack,
            )
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .alpha(titleAlpha),
            )
            actions()
        }
    }
}

