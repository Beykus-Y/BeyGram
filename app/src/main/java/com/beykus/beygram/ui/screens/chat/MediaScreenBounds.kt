package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.LayoutCoordinates

/** Activity and Dialog have different window origins. Keep thumbnail, viewport and media in screen coordinates. */
internal fun LayoutCoordinates.mediaScreenBounds(): Rect? {
    if (!isAttached) return null
    val corners = listOf(Offset.Zero, Offset(size.width.toFloat(), 0f),
        Offset(0f, size.height.toFloat()), Offset(size.width.toFloat(), size.height.toFloat()))
        .map { localToScreen(it) }
    if (corners.any { !it.isSpecified }) return null
    return Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
}

/**
 * Full measured screen rectangle of a timeline bubble for the lifted context scene.
 *
 * [androidx.compose.ui.layout.boundsInWindow] clips by default, so a row at the top or bottom edge of
 * the history reports only the slice that is still visible through the timeline. Handing that slice
 * to the scene makes the lifted copy exactly that short: a square video note receives a smaller
 * height, its circular mask is flattened, and the framing inside the circle shifts. The scene sizes
 * the copy to its anchor, so this anchor must be the unclipped measurement; placing the whole copy
 * inside the scene viewport is a separate step that already happens in
 * [computeMessageContextTransitionBounds]. Window-space rectangles stay with callers that animate
 * inside the chat window, such as the composer launch.
 */
internal fun LayoutCoordinates.messageContextAnchorBounds(): Rect? = mediaScreenBounds()
