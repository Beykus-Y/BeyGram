package com.beykus.beygram.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.DesignSystem
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.glassHighlight
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.NavigationVariant
import com.beykus.beygram.ui.motion.MotionSpec
import com.beykus.beygram.ui.motion.NavigationMove
import com.beykus.beygram.ui.motion.rememberRouteTransitionSpec
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.playback.NowPlayingBar

private val TabPillWidth = 56.dp
private val TabPillHeight = 32.dp
internal const val MainTabSelectionIndicatorTag = "MainTabSelectionIndicator"
internal const val MainTabDockTag = "MainTabDock"

/** One tag per root page while the shared host animates two of them, used by navigation motion tests. */
internal const val MainTabPageTagPrefix = "MainTabPage"

/**
 * Where a bottom bar's selection indicator is, in dp. The shared main-tab host retains the same bar and
 * indicator across root navigation, so a fast switch retargets the current animation instead of resetting it.
 */
internal class MainTabIndicator(startX: Float? = null) {
    val x = Animatable(startX ?: 0f)
    var placed by mutableStateOf(startX != null)
}

internal val LocalMainTabIndicator = staticCompositionLocalOf<MainTabIndicator?> { null }

/**
 * The tab a tab switch comes from while the new root slides in, null otherwise and with motion off. A bar or item that
 * is composed by the switch starts its selection on this tab and travels to its own tab on the same curve as the slide,
 * instead of appearing already selected. Only the first composition reads it.
 */
internal val LocalMainTabTransitionOrigin = staticCompositionLocalOf<MainTab?> { null }

/** Подпись раздела в навигации: нижнем меню телефона или рейке широкого экрана. */
internal val MainTab.title: String
    @Composable get() = when (this) {
        MainTab.Chats -> stringResource(R.string.tabs_chats)
        MainTab.Calls -> stringResource(R.string.tabs_calls)
        MainTab.Contacts -> stringResource(R.string.tabs_contacts)
        MainTab.Settings -> stringResource(R.string.settings_title)
        MainTab.Music -> stringResource(R.string.settings_music_title)
    }

/** Иконка раздела в навигации: нижнем меню телефона или рейке широкого экрана. */
internal val MainTab.icon: ImageVector
    get() = when (this) {
        MainTab.Chats -> Icons.Rounded.ChatBubble
        MainTab.Calls -> Icons.Rounded.Call
        MainTab.Contacts -> Icons.Rounded.Contacts
        MainTab.Settings -> Icons.Rounded.Settings
        MainTab.Music -> Icons.Rounded.MusicNote
    }

/**
 * The measurements and the structure the selected design style gives the main navigation. Default reproduces the
 * original BeyGram bar exactly: a 56x32 pill, 12sp labels, a flat surface and no shadow.
 *
 * The spec joins the two axes: the style decides the contents of the bar ([pillWidth] and the rest) while the
 * placement decides where that bar is drawn ([floating]). Nothing here is style-specific layout logic, so a style
 * cannot grow its own second navigation.
 */
internal data class NavigationSpec(
    val pillWidth: Dp,
    val pillHeight: Dp,
    val pillRadius: Dp,
    val showSelectionPill: Boolean,
    val showLabels: Boolean,
    val labelSize: TextUnit,
    val labelWeight: FontWeight,
    val iconSize: Dp,
    val barTopPadding: Dp,
    val barBottomPadding: Dp,
    /** Shadow of the bar in the ordinary bottom slot. 0 keeps the flat Default bar exactly as it was. */
    val pinnedElevation: Dp,
    /** Shadow of the floating capsule, which has to read as a separate layer above the content. */
    val floatingElevation: Dp,
    val divider: Boolean,
    /** Side margin of the floating capsule. Glass and Signature do not borrow one value from each other. */
    val horizontalMargin: Dp,
    /** Gap the floating capsule keeps from the bottom edge, above the system navigation inset. */
    val bottomMargin: Dp,
    /** Outer radius of the floating capsule. A pinned bar ignores it and stays square at the window edges. */
    val dockRadius: Dp,
    /** Opacity multiplier of the selection pill: a quieter dock leaves the content as the loudest thing on screen. */
    val indicatorAlpha: Float,
    /** The resolved placement, read by both the bar and the scaffold; it is not the style's own stance. */
    val floating: Boolean,
    /** Weight of the selected label. Material 3 keeps the label weight and marks the selection with the indicator. */
    val selectedLabelWeight: FontWeight = FontWeight.SemiBold,
    /**
     * Colour role of the selected label. Material 3 draws it in the on-surface role while the icon takes the
     * on-indicator role; the other styles keep the accent ink for both.
     */
    val selectedLabelOnSurface: Boolean = false,
    /**
     * The selection is a short ink mark above the icon instead of a pill behind it ([markWidth] x [markHeight]); the
     * same shared indicator glides between tabs. Used by BeyGram Signature.
     */
    val indicatorMark: Boolean = false,
    val markWidth: Dp = 20.dp,
    val markHeight: Dp = 3.dp,
    /** The selected icon and label are drawn in the ink (text colour) rather than the accent. */
    val selectedInk: Boolean = false,
    /**
     * One hairline separates the bar from the content: on top of a pinned bar, around a floating capsule. The bar then
     * sits on the canvas colour when pinned, so the chrome reads as part of the screen and not as a second surface.
     */
    val hairline: Boolean = false,
    /**
     * Air between a tab label and the edges of its cell. Liquid Glass keeps some, so a long label does not run into the
     * curve of the capsule; the other styles keep their labels exactly as they were.
     */
    val labelSidePadding: Dp = 0.dp
) {
    /** The elevation that applies to the current placement. */
    val elevation: Dp get() = if (floating) floatingElevation else pinnedElevation
}

internal fun navigationSpecFor(design: DesignSystem): NavigationSpec = when (design.components.navigation) {
    // Default: the exact bar BeyGram has always drawn.
    NavigationVariant.PillTabs -> NavigationSpec(
        pillWidth = TabPillWidth, pillHeight = TabPillHeight, pillRadius = 16.dp,
        showSelectionPill = true, showLabels = true, labelSize = 12.sp,
        labelWeight = FontWeight.Normal, iconSize = 24.dp,
        barTopPadding = 10.dp, barBottomPadding = 8.dp, pinnedElevation = 0.dp, floatingElevation = 8.dp,
        divider = false,
        horizontalMargin = 12.dp, bottomMargin = 8.dp, dockRadius = 16.dp, indicatorAlpha = 1f,
        floating = design.navigationFloating
    )
    // Material 2: flat bar with a divider, coloured icon and label, no pill behind the selection.
    NavigationVariant.ClassicTabs -> NavigationSpec(
        pillWidth = TabPillWidth, pillHeight = TabPillHeight, pillRadius = 2.dp,
        showSelectionPill = false, showLabels = true, labelSize = 12.sp,
        labelWeight = FontWeight.Medium, iconSize = 24.dp,
        barTopPadding = 8.dp, barBottomPadding = 8.dp, pinnedElevation = 8.dp, floatingElevation = 8.dp,
        divider = true,
        horizontalMargin = 12.dp, bottomMargin = 8.dp, dockRadius = 2.dp, indicatorAlpha = 1f,
        floating = design.navigationFloating
    )
    // Material 3 navigation bar: an 80dp surface-container bar, a 64x32 full-radius indicator 12dp from the top,
    // a 4dp gap to a Medium 12sp label and 16dp below it. The label keeps its weight when selected and reads in the
    // on-surface role; the icon takes the on-indicator role.
    NavigationVariant.NavigationBar -> NavigationSpec(
        pillWidth = 64.dp, pillHeight = 32.dp, pillRadius = 16.dp,
        showSelectionPill = true, showLabels = true, labelSize = 12.sp,
        labelWeight = FontWeight.Medium, iconSize = 24.dp,
        barTopPadding = 12.dp, barBottomPadding = 16.dp, pinnedElevation = 0.dp, floatingElevation = 6.dp,
        divider = false,
        horizontalMargin = 12.dp, bottomMargin = 8.dp, dockRadius = 20.dp, indicatorAlpha = 1f,
        floating = design.navigationFloating,
        selectedLabelWeight = FontWeight.Medium,
        selectedLabelOnSurface = true
    )
    // Liquid Glass: the widest air around the capsule, a soft lens-radius and a lighter selection wash, so the panel
    // reads as a layer of material rather than a second full-width bar.
    NavigationVariant.FloatingGlass -> NavigationSpec(
        pillWidth = 58.dp, pillHeight = 30.dp, pillRadius = 20.dp,
        showSelectionPill = true, showLabels = true, labelSize = 11.sp,
        labelWeight = FontWeight.Medium, iconSize = 22.dp,
        barTopPadding = 9.dp, barBottomPadding = 9.dp,
        pinnedElevation = 0.dp,
        floatingElevation = design.surfaces.glass?.shadowElevation ?: 12.dp,
        divider = false,
        horizontalMargin = 16.dp, bottomMargin = 10.dp, dockRadius = 24.dp, indicatorAlpha = 0.82f,
        floating = design.navigationFloating,
        labelSidePadding = 4.dp
    )
    // Signature: no pill. The selected tab is drawn in ink with a short mark above it; pinned, the bar sits on the
    // canvas behind one hairline, floating, the same tabs sit in a calm capsule with a hairline rim and little shadow.
    NavigationVariant.SignatureMark -> NavigationSpec(
        pillWidth = 56.dp, pillHeight = 28.dp, pillRadius = 2.dp,
        showSelectionPill = true, showLabels = true, labelSize = 11.sp,
        labelWeight = FontWeight.Medium, iconSize = 22.dp,
        barTopPadding = 10.dp, barBottomPadding = 9.dp, pinnedElevation = 0.dp, floatingElevation = 3.dp,
        divider = false,
        horizontalMargin = 14.dp, bottomMargin = 9.dp, dockRadius = 20.dp, indicatorAlpha = 1f,
        floating = design.navigationFloating,
        selectedLabelWeight = FontWeight.Bold,
        indicatorMark = true,
        selectedInk = true,
        hairline = true
    )
}

/**
 * Один раздел нижнего меню: пилюля с иконкой и подпись под ней. Выбранный раздел подсвечен акцентом.
 * Нажатие показывает короткую акцентную капсулу той же формы вместо стандартного прямоугольного ripple;
 * [interactive] = false оставляет только отрисовку для превью в настройках. [selectionPill] = false отдаёт
 * фон выбранного раздела общему индикатору нижнего меню, который уезжает между разделами.
 */
@Composable
internal fun MainTabItem(
    tab: MainTab,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    pillHeight: Dp = TabPillHeight,
    iconSize: Dp = 24.dp,
    interactive: Boolean = true,
    selectionPill: Boolean = true,
    /** The slim rail of a short window shows icons only; the TalkBack name stays the tab title. */
    showLabel: Boolean = true,
    /** Overrides the style's pill width where the container is narrower than the bar's pill (slim rail). */
    pillWidthOverride: Dp? = null,
    /** The rail stands the Signature mark upright at the leading edge (3 x 20 dp) so it never touches the icon. */
    verticalMark: Boolean = false
) {
    val design = LocalDesignSystem.current
    val spec = remember(design) { navigationSpecFor(design) }
    val palette = beyGramPalette()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressSpec = rememberMotionSpec(MotionToken.MicroFeedback)
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = pressSpec.animationSpec(),
        label = "mainTabPress"
    )
    // On glass the inactive ink is the primary colour at reduced alpha: it stays readable over bright backdrops.
    val inactiveTint = if (design.style == DesignStyle.LiquidGlass) palette.textPrimary.copy(alpha = 0.72f) else palette.textSecondary
    val activeTint = if (spec.selectedInk) palette.textPrimary else palette.accentInk
    val activeLabelTint = if (spec.selectedLabelOnSurface) palette.textPrimary else activeTint
    // Selection runs 0 -> 1 on the TabSelect curve, the same one as the shared indicator, so the icon and label change
    // together with the pill. A bar that a tab switch has just composed starts from the tab it came from, so its colours
    // travel with the screen. Selection semantics stay immediate (see `selectable`).
    val handoffOrigin = LocalMainTabTransitionOrigin.current
    val selection = remember {
        Animatable(
            if (handoffOrigin != null) {
                if (tab == handoffOrigin) 1f else 0f
            } else {
                if (selected) 1f else 0f
            }
        )
    }
    val selectionSpec = rememberMotionSpec(MotionToken.TabSelect)
    LaunchedEffect(selected, selectionSpec) {
        selection.animateTo(if (selected) 1f else 0f, selectionSpec.animationSpec())
    }
    val tint = lerp(inactiveTint, activeTint, selection.value)
    val labelTint = lerp(inactiveTint, activeLabelTint, selection.value)
    val itemModifier = if (interactive) {
        modifier.selectable(
            selected = selected,
            interactionSource = interactionSource,
            indication = null,
            role = Role.Tab,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onSelect()
            }
        )
    } else {
        // Превью не нажимается, поэтому не должно обещать действие ни ripple, ни семантикой клика.
        modifier.semantics(mergeDescendants = true) {
            role = Role.Tab
            this.selected = selected
        }
    }
    val tabTitle = tab.title
    val resolvedIconSize = if (iconSize == 24.dp) spec.iconSize else iconSize
    val resolvedPillHeight = if (pillHeight == TabPillHeight) spec.pillHeight else pillHeight
    val indicatorShape = RoundedCornerShape(spec.pillRadius)
    Column(
        modifier = itemModifier
            .then(if (showLabel) Modifier else Modifier.semantics { contentDescription = tabTitle })
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(pillWidthOverride ?: spec.pillWidth)
                .height(resolvedPillHeight)
                .graphicsLayer {
                    val scale = tabPressScale(pressProgress)
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(indicatorShape)
                    .background(
                        if (selectionPill && spec.showSelectionPill && !spec.indicatorMark) {
                            palette.accentSoft.copy(alpha = palette.accentSoft.alpha * spec.indicatorAlpha * selection.value)
                        } else {
                            Color.Transparent
                        }
                    )
            )
            if (pressProgress > 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(indicatorShape)
                        .background(tabPressCapsuleColor(palette.accent, selected, pressProgress))
                        .testTag(MainTabPressCapsuleTag)
                )
            }
            Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(resolvedIconSize))
            if (selectionPill && spec.indicatorMark && (selected || selection.value > 0f)) {
                // A standalone item (the settings preview, the rail) has no shared indicator and no bar padding above
                // it, so it draws its own mark inside the icon box, where no parent can clip it.
                val markColor = palette.textPrimary.copy(alpha = selection.value)
                if (verticalMark) {
                    Box(
                        Modifier.align(Alignment.CenterStart)
                            .size(width = spec.markHeight, height = spec.markWidth)
                            .clip(RoundedCornerShape(spec.markHeight / 2))
                            .background(markColor)
                    )
                } else {
                    SelectionMark(spec, markColor, Modifier.align(Alignment.TopCenter))
                }
            }
        }
        if (spec.showLabels && showLabel) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = tab.title,
                modifier = Modifier.padding(horizontal = spec.labelSidePadding),
                color = labelTint,
                fontSize = tabLabelSize(spec.labelSize, LocalDensity.current.fontScale),
                fontWeight = if (selected) spec.selectedLabelWeight else spec.labelWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Largest font scale a tab label follows. Four labels share a phone-wide bar, so beyond this a word like "Contacts" no
 * longer fits its tab; the icon and the TalkBack name carry the tab at larger sizes. Up to 1.5x nothing changes.
 */
internal const val MaxTabLabelFontScale = 1.5f

/** The label size in sp that renders no larger than [MaxTabLabelFontScale] times its nominal size. */
internal fun tabLabelSize(nominal: TextUnit, fontScale: Float): TextUnit =
    if (fontScale > MaxTabLabelFontScale) nominal * (MaxTabLabelFontScale / fontScale) else nominal

/** How far above the icon box the Signature mark sits, so it reads as a tab marker near the top edge of the bar. */
private fun markLift(spec: NavigationSpec): Dp =
    // In a floating capsule the mark would sit 3-4px from the outline and merge with it, so it stays 3dp lower there.
    (spec.barTopPadding - 4.dp - if (spec.floating) 3.dp else 0.dp).coerceAtLeast(0.dp)

/** The Signature selection mark: a short rounded ink bar. */
@Composable
private fun SelectionMark(spec: NavigationSpec, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.size(width = spec.markWidth, height = spec.markHeight)
            .clip(RoundedCornerShape(spec.markHeight / 2))
            .background(color)
    )
}

/**
 * Background of the bar itself: the plain surface for Default, a tonal container for Material 3, a capsule for the
 * floating styles. A pinned Signature bar sits on the canvas, so the content and the chrome share one plane.
 */
@Composable
internal fun navigationBarColor(design: DesignSystem, fallback: Color, canvas: Color): Color = when (design.components.navigation) {
    NavigationVariant.NavigationBar -> MaterialTheme.colorScheme.surfaceContainer
    NavigationVariant.SignatureMark -> if (design.navigationFloating) fallback else canvas
    else -> fallback
}

/**
 * Нижнее меню телефона: только видимые разделы, выше навигационной панели системы.
 *
 * Здесь живут оба размещения одного и того же бара: закреплённое на всю ширину в обычном нижнем слоте и плавающая
 * капсула поверх содержимого. Вкладки, обработчики и состояние выбора общие — меняется только адаптер поверхности.
 */
@Composable
internal fun MainTabBar(
    tabs: List<MainTab>,
    selected: MainTab?,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    /** Reports the measured height of the panel itself, without the floating margins around it. */
    onPanelHeightChange: ((Dp) -> Unit)? = null
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val spec = remember(design) { navigationSpecFor(design) }
    val glass = design.surfaces.glass
    val barColor = navigationBarColor(design, palette.surface, palette.screen)
    val floating = spec.floating
    val density = LocalDensity.current
    // Only the floating capsule is rounded: a pinned bar must keep square window edges even in Glass or Signature,
    // so no floating corner is left at the bottom of the screen.
    val barShape = RoundedCornerShape(if (floating) spec.dockRadius else 0.dp)
    // A floating glass capsule keeps the system navigation inset outside its surface: the inset is air under the
    // capsule, not extra height inside it. Other floating styles and a pinned bar keep the inset inside, as before.
    val insetOutside = floating && glass != null
    val outer = modifier.testTag(MainTabDockTag).fillMaxWidth().then(
        if (floating) {
            Modifier.then(if (insetOutside) Modifier.navigationBarsPadding() else Modifier).padding(
                start = spec.horizontalMargin,
                end = spec.horizontalMargin,
                bottom = spec.bottomMargin
            )
        } else {
            Modifier
        }
    )
    val measurement = if (onPanelHeightChange != null) {
        // Placed before the insets and the paddings, so the reported size is the whole panel: font scale and a
        // three-button navigation bar change it, and the content gap must follow the real value, not a token.
        Modifier.onSizeChanged { onPanelHeightChange(with(density) { it.height.toDp() }) }
    } else {
        Modifier
    }
    val contentModifier = Modifier.fillMaxWidth().then(measurement)
        .then(if (insetOutside) Modifier else Modifier.navigationBarsPadding())
        .padding(start = 8.dp, top = spec.barTopPadding, end = 8.dp, bottom = spec.barBottomPadding)
    val content: @Composable () -> Unit = {
        NavigationBarContent(
            modifier = contentModifier,
            spec = spec,
            tabs = tabs,
            selected = selected,
            onSelect = onSelect
        )
    }
    when {
        floating && glass != null -> GlassPanel(
            design = design,
            tint = barColor,
            rim = palette.textSecondary,
            // Gaps in the sampled content show the screen colour, never the sharp content under the dock.
            backdropBase = palette.screen,
            shape = barShape,
            modifier = outer.shadow(glass.shadowElevation, barShape)
        ) {
            content()
        }
        floating -> Box(
            outer.shadow(spec.elevation, barShape).clip(barShape).background(barColor)
                .then(if (spec.hairline) Modifier.border(1.dp, palette.divider, barShape) else Modifier)
        ) {
            content()
        }
        else -> Box(
            outer.then(
                if (spec.elevation > 0.dp) Modifier.shadow(spec.elevation, barShape) else Modifier
            ).background(barColor)
        ) {
            // A pinned glass bar keeps the material within the ordinary full-width bar: the same specular wash as the
            // dock under the tabs and the light edge as one hairline on top, instead of turning into a floating
            // capsule. Nothing is faked as blur: the surface under a pinned bar is the window, not the content.
            if (glass != null && glass.highlightAlpha > 0f) {
                Box(Modifier.matchParentSize().glassHighlight(glass.highlightAlpha * 0.6f))
            }
            content()
            if (spec.hairline || spec.divider) {
                // One full-width line on the very edge of the bar; inside the padded content it came up short of the
                // screen edges and hung below the bar's shadow.
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
            }
            if (glass != null) {
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(palette.textSecondary.copy(alpha = glass.rimAlpha * 0.6f))
                )
            }
        }
    }
}

@Composable
private fun NavigationBarContent(
    spec: NavigationSpec,
    tabs: List<MainTab>,
    selected: MainTab?,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = beyGramPalette()
    val indicatorSpec = rememberMotionSpec(MotionToken.TabSelect)
    BoxWithConstraints(modifier) {
        val availableWidth = maxWidth
        val tabWidth = availableWidth / tabs.size.coerceAtLeast(1)
        val selectedIndex = tabs.indexOf(selected)
        val targetX = tabWidth * selectedIndex.coerceAtLeast(0) + (tabWidth - spec.pillWidth) / 2
        // A tab switch hands over the tab it came from: this bar's pill starts there and rides to its own tab with the
        // screen, instead of appearing on the new tab at once.
        val originIndex = LocalMainTabTransitionOrigin.current?.let { tabs.indexOf(it) } ?: -1
        val originX = if (originIndex >= 0 && selectedIndex >= 0 && originIndex != selectedIndex) {
            (tabWidth * originIndex + (tabWidth - spec.pillWidth) / 2).value
        } else {
            null
        }
        // Each bar keeps its own indicator unless a host explicitly scopes one for in-place tab changes.
        val indicator = LocalMainTabIndicator.current ?: remember { MainTabIndicator(originX) }
        LaunchedEffect(selectedIndex, targetX.value, spec.showSelectionPill, indicatorSpec) {
            if (selectedIndex < 0) return@LaunchedEffect
            if (!spec.showSelectionPill) return@LaunchedEffect
            if (indicator.placed) {
                // A reversal starts at the current position, without carrying momentum toward the old tab.
                indicator.x.animateTo(targetX.value, indicatorSpec.animationSpec(), initialVelocity = 0f)
            } else {
                indicator.x.snapTo(targetX.value)
                indicator.placed = true
            }
        }
        val indicatorX = if (indicator.placed) indicator.x.value.dp else targetX
        Column {
            // The indicator and the row share one Box, so the indicator sits behind the icons and never adds height.
            Box(Modifier.fillMaxWidth()) {
                if (selectedIndex >= 0 && spec.showSelectionPill && spec.indicatorMark) {
                    // The mark rides the same indicator as the pill, centred on the tab and lifted towards the top edge.
                    SelectionMark(
                        spec,
                        palette.textPrimary,
                        Modifier.offset(
                            x = indicatorX + (spec.pillWidth - spec.markWidth) / 2,
                            y = -markLift(spec)
                        ).testTag(MainTabSelectionIndicatorTag)
                    )
                } else if (selectedIndex >= 0 && spec.showSelectionPill) {
                    Box(
                        Modifier
                            .offset(x = indicatorX)
                            .size(width = spec.pillWidth, height = spec.pillHeight)
                            .clip(RoundedCornerShape(spec.pillRadius))
                            .background(palette.accentSoft.copy(alpha = palette.accentSoft.alpha * spec.indicatorAlpha))
                            .testTag(MainTabSelectionIndicatorTag)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Тот же набор взаимоисключающих вкладок, что и в рейке широкого экрана.
                        .selectableGroup()
                ) {
                    tabs.forEach { tab ->
                        key(tab) {
                            MainTabItem(
                                tab = tab,
                                selected = tab == selected,
                                onSelect = { onSelect(tab) },
                                modifier = Modifier.weight(1f),
                                selectionPill = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Calls, Contacts and Settings are lists of rows: stretched over a tablet window they become lines a metre long. The column
 * is held to [MaxSectionContentWidth] and centred; a phone is narrower than the cap and sees no change.
 */
internal val MaxSectionContentWidth = 640.dp

@Composable
private fun ContentWidthCap(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxHeight().widthIn(max = MaxSectionContentWidth).fillMaxWidth()) { content() }
    }
}

/**
 * Раздел с навигацией: содержимое занимает место над нижним меню на телефоне или справа от
 * вертикальной рейки на широком экране. [key] сохраняет состояние экрана при переключении
 * разделов, поэтому список чатов возвращается на прежнюю позицию.
 */
@Composable
internal fun MainTabsScaffold(
    key: String,
    selected: MainTab?,
    visibility: TabVisibility,
    onSelect: (MainTab) -> Unit,
    stateHolder: SaveableStateHolder,
    /**
     * The screen draws its scrolling content under a floating dock and pads it by [NavigationDockGeometry.contentInset]
     * itself, so the glass samples real rows instead of an empty reserved strip. Screens that do not opt in keep their
     * content above the dock.
     */
    contentUnderDock: Boolean = false,
    player: @Composable (Boolean, Boolean) -> Unit = { floatingDock, railCover ->
        NowPlayingBar(hideWhenImeVisible = true, floatingDock = floatingDock, railCover = railCover)
    },
    content: @Composable () -> Unit
) {
    MainTabsChrome(selected, visibility, onSelect, contentUnderDock, player) {
        ContentWidthCap(selected != MainTab.Chats) {
            stateHolder.SaveableStateProvider(key) { content() }
        }
    }
}

/**
 * Root Music outside the shared phone host: the wide rail and a hidden tab keep their standalone route. The page keeps
 * its mini-player inside [content] and draws the content beneath the floating dock.
 */
@Composable
internal fun MusicRootTabsScaffold(
    key: String,
    visibility: TabVisibility,
    onSelect: (MainTab) -> Unit,
    stateHolder: SaveableStateHolder,
    content: @Composable () -> Unit,
) {
    MainTabsScaffold(
        key = key,
        selected = MainTab.Music,
        visibility = visibility,
        onSelect = onSelect,
        stateHolder = stateHolder,
        contentUnderDock = true,
        // Music renders its player in MusicGlassScaffold so it shares the same viewport clearance.
        player = { _, _ -> },
        content = content,
    )
}

/** Persistent chrome with one animated viewport. Per-page state is scoped inside the viewport, not the dock. */
@Composable
internal fun MainTabsHost(
    accountId: String,
    selected: MainTab,
    visibility: TabVisibility,
    onSelect: (MainTab) -> Unit,
    stateHolder: SaveableStateHolder,
    tabMotion: MotionSpec,
    tabDirection: Int,
    player: @Composable (Boolean, Boolean) -> Unit = { floatingDock, railCover ->
        // Root Music draws its mini-player inside MusicGlassScaffold, where it shares the measured dock
        // clearance. The chrome must not add a second bar above the same dock.
        if (selected != MainTab.Music) {
            NowPlayingBar(hideWhenImeVisible = true, floatingDock = floatingDock, railCover = railCover)
        }
    },
    content: @Composable (MainTab) -> Unit
) {
    val transitionSpec = rememberRouteTransitionSpec<MainTab>(
        move = NavigationMove.Tab,
        push = tabMotion,
        pop = tabMotion,
        tab = tabMotion,
        tabDirection = tabDirection
    )
    // The persistent bar already has a live selection; the old incoming-bar handoff is only for separate slots.
    CompositionLocalProvider(LocalMainTabTransitionOrigin provides null) {
        // Only this route host owns the opaque screen background. The legacy list-pane scaffold
        // must remain transparent (its rows and parent choose their own surfaces).
        Box(Modifier.fillMaxSize().background(beyGramPalette().screen)) {
        MainTabsChrome(selected, visibility, onSelect, contentUnderDock = true, player = player) {
            AnimatedContent(
                targetState = selected,
                modifier = Modifier.fillMaxSize().clipToBounds(),
                transitionSpec = transitionSpec,
                label = "mainTabPageTransition"
            ) { page ->
                Box(
                    Modifier.fillMaxSize()
                        .background(beyGramPalette().screen)
                        .testTag("$MainTabPageTagPrefix-${page.name}")
                ) {
                    ContentWidthCap(page != MainTab.Chats) {
                        stateHolder.SaveableStateProvider("$accountId:${page.route.name}") { content(page) }
                    }
                }
            }
        }
        }
    }
}

/** Layout shared by the persistent tab host and individual wide/list-pane scaffolds. */
@Composable
private fun MainTabsChrome(
    selected: MainTab?,
    visibility: TabVisibility,
    onSelect: (MainTab) -> Unit,
    contentUnderDock: Boolean,
    player: @Composable (Boolean, Boolean) -> Unit = { floatingDock, railCover ->
        NowPlayingBar(hideWhenImeVisible = true, floatingDock = floatingDock, railCover = railCover)
    },
    content: @Composable () -> Unit
) {
    val tabs = MainTab.entries.filter { visibility.isVisible(it) }
    val design = LocalDesignSystem.current
    val spec = remember(design) { navigationSpecFor(design) }
    val floating = design.navigationFloating
    // The floating capsule is laid over the content, so the scaffold reserves its measured height instead of a fixed
    // token: a larger label, a bigger font scale or a taller system inset then moves the last row instead of hiding it.
    // Reset with the design: a bar measured in another placement or style must not reserve space for the old one.
    var measuredBarHeight by remember(design) { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    // The keyboard covers the dock, and screens with a field (Contacts search) pad themselves by the keyboard height.
    // Drawing the dock anyway shows it for a frame above the keyboard while it opens and doubles the bottom space, so
    // the dock and the reserve for it step aside while the keyboard is up.
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The class is read from this scaffold's own box: inside the list pane of a split layout it is a phone-width
        // box (bottom bar), and across a whole short window it is the slim rail.
        val windowLayout = WindowLayout(maxWidth.value, maxHeight.value)
        val isRail = windowLayout.usesRail
        val slimRail = windowLayout.navigation == WindowNavigation.SlimRail
        // One description of the navigation for every screen below, so the create button and the mini-player can line up
        // with the dock instead of repeating its numbers.
        val dock = NavigationDockGeometry(
            floating = floating && !isRail,
            height = measuredBarHeight,
            horizontalMargin = if (floating && !isRail) spec.horizontalMargin else 0.dp,
            bottomMargin = if (floating && !isRail) spec.bottomMargin else 0.dp
        )
        // The placement applies to the phone bottom bar. A wide window keeps its navigation rail: turning it into a
        // phone dock would move the sections away from the leading edge and lose the space the rail exists for.
        if (isRail) {
            Row(Modifier.fillMaxSize()) {
                MainTabRail(
                    tabs = tabs,
                    selected = selected,
                    onSelect = onSelect,
                    slim = slimRail,
                    bottomContent = if (slimRail) { { player(false, true) } } else null
                )
                    Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // Начало экрана уже заняла рейка: разделу не нужен ещё один ведущий отступ.
                        .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                        // Нижнего меню больше нет, поэтому содержимое и плеер сами держатся
                        // выше системной навигации.
                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        CompositionLocalProvider(LocalNavigationDock provides dock) {
                            content()
                        }
                    }
                    if (!slimRail) player(false, false)
                }
            }
        } else if (floating) {
            // The floating placement puts the bar on top of the content, so the translucent material has something to
            // float above. Everything that floats at the bottom (mini-player, capsule, margins, system inset) is
            // measured as one block; a screen that draws under the dock pads its list by that height, every other
            // screen simply ends above it.
            val navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            // Record the complete clipped content viewport, including both animated pages, into one layer per host.
            // Neither page writes into the dock's backdrop independently. The bar and player sit outside this subtree,
            // so the panel never samples a layer that is being written in the same pass (native render-thread crash).
            // Nothing is recorded unless the dock really blurs it: Balanced, Lite and old Android pay nothing.
            val backdrop = if (design.recordsGlassBackdrop) rememberGlassBackdrop() else null
            val recordContent = if (backdrop != null) Modifier.glassBackdropSource(backdrop) else Modifier
            // Every floating placement lets the scrollable list extend behind the floating mini-player and dock
            // capsule (using contentInset for bottom clearance) so no empty dark strip shows in the gap between them.
            val underDock = contentUnderDock
            var overlayHeight by remember(design) { mutableStateOf(0.dp) }
            // Until the overlay has measured itself the token is a safe approximation; afterwards the real height is
            // used, so a large font or a 3-button navigation inset cannot put a row under the dock. The measured
            // overlay already holds the gap above the capsule (the mini-player slot's bottom padding).
            val measuredReserve = overlayHeight.takeIf { it > 0.dp }
                ?: (design.spacing.navigationHeight + navigationBarInset + spec.bottomMargin + DefaultNavigationDockGap)
            val reserve = if (imeVisible) 0.dp else measuredReserve
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize()
                        .then(if (underDock) Modifier else Modifier.padding(bottom = reserve))
                        .then(recordContent)
                ) {
                    val screenDock = if (underDock) dock.copy(contentInset = reserve) else dock
                    CompositionLocalProvider(LocalNavigationDock provides screenDock) {
                        content()
                    }
                }
                if (!imeVisible) CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .onSizeChanged { overlayHeight = with(density) { it.height.toDp() } }
                    ) {
                        // The mini-player floats with the dock and keeps the same gap above the capsule the list gets.
                        Box(Modifier.padding(bottom = DefaultNavigationDockGap)) {
                            player(true, false)
                        }
                        MainTabBar(
                            tabs = tabs,
                            selected = selected,
                            onSelect = onSelect,
                            onPanelHeightChange = { measuredBarHeight = it }
                        )
                    }
                }
            }
        } else {
            // A pinned bar has nothing but the window behind it, so the whole content is not recorded here. Glass
            // chrome inside a screen (the chat list header) records only its own list, never this subtree.
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CompositionLocalProvider(LocalNavigationDock provides dock) {
                        content()
                    }
                }
                player(false, false)
                if (!imeVisible) MainTabBar(tabs = tabs, selected = selected, onSelect = onSelect)
            }
        }
    }
}
