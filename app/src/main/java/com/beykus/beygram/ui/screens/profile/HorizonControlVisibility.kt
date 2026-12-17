package com.beykus.beygram.ui.screens.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility

// Supplied only by the narrow fixed-toolbar profile, to its actual clipped scrolling body.
internal val LocalHorizonActionViewport = compositionLocalOf<LayoutBoundsHolder?> { null }

internal class HorizonControlVisibility(
    val modifier: Modifier,
    private val visible: State<Boolean>? = null,
) {
    val interactive: Boolean get() = visible?.value ?: true

    // Also guard an action already exported before a scroll updated the semantics tree.
    fun guard(onClick: () -> Unit): () -> Unit =
        if (visible == null) onClick else ({ if (interactive) onClick() })
}

private val OrdinaryHorizonControl = HorizonControlVisibility(Modifier)

/**
 * The drawing clip is not sufficient for accessibility: Android can export a partially clipped
 * action with a centre behind the fixed toolbar. Keep the visual node and its layout, but require
 * the complete real target in the measured viewport before it can take focus or handle an action.
 */
@Composable
internal fun rememberHorizonControlVisibility(): HorizonControlVisibility {
    val viewport = LocalHorizonActionViewport.current ?: return OrdinaryHorizonControl
    val visible = remember(viewport) { mutableStateOf(false) }
    val observer = remember(viewport, visible) {
        Modifier.onVisibilityChanged(minDurationMs = 0, minFractionVisible = 1f, viewportBounds = viewport) {
            visible.value = it
        }
    }
    val modifier = if (visible.value) observer else observer.clearAndSetSemantics { hideFromAccessibility() }
    return HorizonControlVisibility(modifier, visible)
}
