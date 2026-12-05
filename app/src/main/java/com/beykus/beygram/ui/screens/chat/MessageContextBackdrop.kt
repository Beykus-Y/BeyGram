package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/** Full-window modal hit target. The composer is uniformly shaded because this Popup owns its pointer stream. */
@Composable
internal fun MessageContextBackdrop(
    rootBounds: Rect?,
    composerBounds: Rect?,
    progress: Float,
    showForeground: Boolean,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit
) {
    val alpha = (if (showForeground) 0.62f else 0.28f) * progress.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxSize().drawBehind {
            val root = rootBounds ?: Rect(0f, 0f, size.width, size.height)
            val sceneScrim = computeMessageContextScrimBounds(root, composerBounds)
            val top = (sceneScrim.top - root.top).coerceIn(0f, size.height)
            val bottom = (sceneScrim.bottom - root.top).coerceIn(top, size.height)
            drawRect(Color.Black.copy(alpha = alpha), topLeft = Offset(0f, top), size = Size(size.width, bottom - top))
            composerBounds?.let { composer ->
                val composerTop = (composer.top - root.top).coerceIn(0f, size.height)
                val composerBottom = (composer.bottom - root.top).coerceIn(composerTop, size.height)
                if (composerBottom > composerTop) {
                    // Popup consumes events over the composer; shade its full measured bounds uniformly to make that
                    // modal behavior apparent without drawing a split line through its controls.
                    drawRect(Color.Black.copy(alpha = alpha), topLeft = Offset(0f, composerTop), size = Size(size.width, composerBottom - composerTop))
                }
            }
        }.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss
        )
    )
}
