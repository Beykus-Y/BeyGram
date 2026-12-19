package com.beykus.beygram.ui.screens.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlinx.coroutines.launch

/**
 * Only the advanced SoundCloud-enabled top bar uses this rail. A full label is never shortened or
 * font-capped; use the same one-line rail as a small horizontal viewport when text no longer fits.
 */
@Composable
internal fun AdvancedMusicSourcePill(
    selected: MusicHomeSource,
    yandexLabel: String,
    soundCloudLabel: String,
    onSelect: (MusicHomeSource) -> Unit,
) {
    val telegram = stringResource(R.string.music_source_telegram)
    val options = buildList {
        add(MusicHomeSource.Telegram to telegram)
        if (yandexLabel.isNotBlank()) add(MusicHomeSource.Provider to yandexLabel)
        if (soundCloudLabel.isNotBlank()) add(MusicHomeSource.SoundCloud to soundCloudLabel)
    }
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
    val cellPadding = 3.dp
    val gap = 2.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(CircleShape)
            .background(if (design.usesGlassPanels) palette.surface.copy(alpha = 0.62f) else palette.surface2.copy(alpha = 0.88f))
            .border(0.75.dp, palette.divider.copy(alpha = 0.6f), CircleShape)
            .padding(3.dp),
    ) {
        val cellWidths = options.map { (_, label) ->
            val textPx = textMeasurer.measure(
                AnnotatedString(label), style = labelStyle, softWrap = false, maxLines = 1,
            ).size.width
            maxOf(48.dp, with(density) { (textPx + 2).toDp() } + cellPadding * 2)
        }
        val naturalWidth = cellWidths.fold(0.dp) { total, width -> total + width } + gap * (options.size - 1)
        val scrollable = naturalWidth > maxWidth
        val extra = if (scrollable) 0.dp else (maxWidth - naturalWidth) / options.size
        val scroll = rememberScrollState()
        // Keep the finite measured extent in the effect key: a narrower viewport can clip the
        // selected tail even while both sizes have a scrollable rail.
        val scrollExtent = scroll.maxValue.takeIf { scrollable && it in 1 until Int.MAX_VALUE }
        val viewportWidth = maxWidth
        val viewportPx = with(density) { viewportWidth.roundToPx() }
        val gapPx = with(density) { gap.roundToPx() }
        Row(
            Modifier.testTag("advanced_music_sources").selectableGroup()
                .then(if (scrollable) Modifier.horizontalScroll(scroll) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            var startPx = 0
            options.forEachIndexed { index, (source, label) ->
                val naturalCellWidth = cellWidths[index]
                val width = if (scrollable) naturalCellWidth.coerceAtMost(maxOf(48.dp, viewportWidth))
                    else naturalCellWidth + extra
                val endPx = startPx + with(density) { width.roundToPx() }
                val viewport = if (scrollable) AdvancedMusicTabViewport(scroll, startPx, endPx, viewportPx) else null
                startPx = endPx + gapPx
                AdvancedMusicSourceTab(
                    label = label,
                    source = source,
                    selected = source == selected,
                    labelStyle = labelStyle,
                    width = width,
                    padding = cellPadding,
                    wrapLabel = width < naturalCellWidth,
                    viewport = viewport,
                    scrollExtent = scrollExtent,
                    onClick = { onSelect(source) },
                )
            }
        }
    }
}

private data class AdvancedMusicTabViewport(
    val scroll: ScrollState,
    val startPx: Int,
    val endPx: Int,
    val widthPx: Int,
) {
    // Row spacing and ScrollState offsets are relative to the leading edge in LTR and RTL.
    fun containsWholeTab(): Boolean {
        val visibleStart = scroll.value
        return startPx >= visibleStart && endPx - visibleStart <= widthPx
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AdvancedMusicSourceTab(
    label: String,
    source: MusicHomeSource,
    selected: Boolean,
    labelStyle: TextStyle,
    width: Dp,
    padding: Dp,
    wrapLabel: Boolean,
    viewport: AdvancedMusicTabViewport?,
    scrollExtent: Int?,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    val motion = rememberMotionSpec(MotionToken.TabSelect)
    val fill by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else Color.Transparent,
        animationSpec = motion.animationSpec(),
        label = "advancedMusicSource",
    )
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(selected, scrollExtent) {
        if (selected && scrollExtent != null) requester.bringIntoView()
    }
    val wholeTabVisible by remember(viewport) { derivedStateOf { viewport?.containsWholeTab() ?: true } }
    // The drawing clip alone does not clip Android's accessibility touch wrapper. Keep the
    // visual hint and keyboard bring-into-view, but don't export or invoke a clipped action.
    val exposedSemantics = if (wholeTabVisible) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() }
    Box(
        Modifier.width(width).heightIn(min = 48.dp).clip(CircleShape).background(fill)
            .bringIntoViewRequester(requester)
            .onFocusChanged { if (it.isFocused && scrollExtent != null) scope.launch { requester.bringIntoView() } }
            .then(exposedSemantics)
            .testTag("advanced_music_source_${source.storageKey}")
            .selectable(selected = selected, role = Role.Tab) {
                if (wholeTabVisible) onClick()
            }
            .padding(horizontal = padding, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) palette.accentInk else palette.textSecondary,
            style = labelStyle,
            softWrap = wrapLabel,
            maxLines = if (wrapLabel) Int.MAX_VALUE else 1,
        )
    }
}
