package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.theme.LocalBeyGramDarkTheme

internal data class ChatProfileQuickAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val tag: String? = null,
    val spokenAction: String? = null,
    val checked: Boolean? = null,
    val spokenState: String? = null,
)

/**
 * The screen owns eligibility and callbacks. The rail never guesses whether the peer supports a control and
 * never reserves space for an absent action. Natural widths and wrapping keep all text at large system scales.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatProfileQuickActions(
    actions: List<ChatProfileQuickAction>,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    val style = LocalDesignSystem.current.style
    val dark = LocalBeyGramDarkTheme.current
    val palette = beyGramPalette()
    val chrome = profileInlineChrome(style, dark)
    val railShape = styledShape(chrome.railRadius)
    val frosted = usesHorizonFrostedMaterial()
    val actionShape = styledShape(chrome.actionRadius)
    val rim = profileGlassRim(palette.divider, palette.accent)
    // Regular Glass retains its own shared material; AMOLED controls sit directly on the profile.
    val group = if (chrome.glass && !frosted) Modifier.clip(railShape)
        .background(lerp(palette.surface, palette.surface2, if (dark) 0.32f else 0.50f).copy(alpha = if (dark) 0.94f else 0.90f))
        .border(1.dp, rim, railShape)
        .padding(3.dp) else Modifier
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        val wraps = profileInlineWrap(width, fontScale)
        val upright = frosted && !wraps
        val button: @Composable (Int, ChatProfileQuickAction, Modifier) -> Unit = { index, action, placement ->
            val primary = index == 0
            val fill = when {
                frosted || (chrome.glass && !primary) -> Color.Transparent
                primary -> lerp(palette.surface2, palette.accent, if (dark) 0.11f else 0.14f)
                style == DesignStyle.Material3 -> palette.surface2
                else -> palette.surface
            }
            val shadow = if (chrome.dayElevation > 0.dp)
                Modifier.shadow(chrome.dayElevation, actionShape, clip = false) else Modifier
            val surface = if (frosted) Modifier.horizonFrostedSurface(15.dp)
                else Modifier.then(shadow).clip(actionShape).background(fill)
                    .then(if (!chrome.glass && chrome.divider) Modifier.border(1.dp, palette.divider, actionShape) else Modifier)
            val state = if (action.checked == null) Modifier else Modifier.semantics {
                toggleableState = ToggleableState(action.checked)
                action.spokenState?.let { stateDescription = it }
            }
            val visibility = rememberHorizonControlVisibility()
            val interaction = if (visibility.interactive) Modifier
                .testTag(action.tag ?: if (primary) "chat_profile_return" else "chat_profile_quick_$index")
                .clickable(role = Role.Button, onClickLabel = action.spokenAction, onClick = visibility.guard(action.onClick))
                .then(state) else Modifier
            val target = placement.widthIn(min = 48.dp, max = width).heightIn(min = 48.dp)
                .then(surface).then(visibility.modifier).then(interaction)
                .padding(horizontal = 8.dp, vertical = if (upright) 5.dp else 7.dp)
            val art: @Composable () -> Unit = {
                Icon(action.icon, contentDescription = null, modifier = Modifier.size(18.dp),
                    tint = if (frosted && action.checked == false) palette.accent else palette.accentInk)
                Text(
                    action.label, color = palette.textPrimary, fontSize = if (frosted) 13.sp else 14.sp,
                    fontWeight = if (primary && !frosted) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = if (frosted) 1 else Int.MAX_VALUE,
                    overflow = if (frosted) TextOverflow.Ellipsis else TextOverflow.Clip,
                )
            }
            if (upright) Column(
                target,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                content = { art() },
            ) else Row(
                target,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                content = { art() },
            )
        }
        if (actions.size in 2..3 && !wraps) {
            // At ordinary phone widths, evenly sized slots prevent a longer translation from orphaning Gift.
            // Text can still wrap inside the slot; touch targets are never shrunk.
            Row(
                modifier = Modifier.fillMaxWidth().then(group),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEachIndexed { index, action -> button(index, action, Modifier.weight(1f)) }
            }
        } else {
            // Keep the 48dp target, natural text widths and wrapping for accessibility/narrow panes.
            FlowRow(
                modifier = Modifier.fillMaxWidth().then(group),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                maxItemsInEachRow = if (wraps) 2 else Int.MAX_VALUE,
            ) {
                actions.forEachIndexed { index, action -> button(index, action, Modifier) }
            }
        }
    }
}

/** Profile-local accents built on the established design style, not an app-wide theme override. */
internal data class ProfileInlineChrome(
    val actionRadius: Dp,
    val railRadius: Dp,
    val dayElevation: Dp,
    val divider: Boolean,
    val glass: Boolean = false,
)

internal fun profileInlineChrome(style: DesignStyle, dark: Boolean): ProfileInlineChrome = when (style) {
    DesignStyle.Material2 -> ProfileInlineChrome(8.dp, 10.dp, if (dark) 0.dp else 1.dp, divider = dark)
    DesignStyle.Material3 -> ProfileInlineChrome(24.dp, 18.dp, 0.dp, divider = false)
    DesignStyle.LiquidGlass -> ProfileInlineChrome(24.dp, 20.dp, 0.dp, divider = true, glass = true)
    DesignStyle.Signature -> ProfileInlineChrome(10.dp, 12.dp, 0.dp, divider = true)
    DesignStyle.Default -> ProfileInlineChrome(12.dp, 14.dp, 0.dp, divider = true)
}

internal fun profileInlineWrap(width: Dp, fontScale: Float): Boolean = width < 304.dp || fontScale >= 1.5f

internal fun profileGlassRim(divider: Color, accent: Color): Color = lerp(divider, accent, 0.20f)
