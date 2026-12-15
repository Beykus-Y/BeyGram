package com.beykus.beygram.ui.screens.playback

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import com.beykus.beygram.playback.PlaybackItem
import kotlin.math.abs

/**
 * Spatial transform for a single card in the continuous artwork carousel.
 *
 * [slotPosition] is relative to the viewport center:
 * - `0f`: centered active artwork
 * - `+1f`: resting position of the next track's artwork (right)
 * - `-1f`: resting position of the previous track's artwork (left)
 */
@Immutable
internal data class CarouselCardTransform(
    val translationX: Float,
    val scale: Float,
    val rotationY: Float,
    val alpha: Float,
    val zIndex: Float,
)

/**
 * Pending track switch whose visual animation has already carried the incoming artwork to center
 * (or is finishing its settle), awaiting [PlaybackEngine] to publish the same occurrence.
 */
@Immutable
internal data class PendingSwipeCommit(
    /** Queue index of the shown occurrence: two rows may carry the same track key. */
    val targetIndex: Int,
    val direction: Int,
    val incomingItem: PlaybackItem,
    val incomingProviderCover: String?,
)

/** Compare a single coherent engine or UI snapshot, not the track key or a neighbour. */
internal fun PendingSwipeCommit.matchesOccurrence(occurrenceId: String?, queueIndex: Int): Boolean =
    occurrenceId == incomingItem.occurrenceId && queueIndex == targetIndex

/**
 * Once the engine has confirmed this commit, its cover belongs to the handoff until the UI catches up.
 * A cancelled/rejected commit that the engine never reached does not block a new drag.
 */
internal fun canStartArtworkDrag(pending: PendingSwipeCommit?, occurrenceId: String?, queueIndex: Int): Boolean =
    pending?.matchesOccurrence(occurrenceId, queueIndex) != true

/** Claims each gesture once, so a drag that began before acknowledgement cannot commit on a later move or up. */
internal suspend fun PointerInputScope.detectArtworkCarouselDrags(
    canStart: () -> Boolean,
    onDragStart: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onHorizontalDrag: (PointerInputChange, Float) -> Unit,
) {
    var ownsDrag = false
    detectHorizontalDragGestures(
        onDragStart = { position ->
            ownsDrag = canStart()
            if (ownsDrag) onDragStart(position)
        },
        onDragEnd = {
            if (ownsDrag) onDragEnd()
            ownsDrag = false
        },
        onDragCancel = {
            if (ownsDrag) onDragCancel()
            ownsDrag = false
        },
        onHorizontalDrag = { change, amount ->
            if (ownsDrag) onHorizontalDrag(change, amount)
        },
    )
}

/** What the artwork carousel draws in one frame. */
internal enum class CarouselFrameMode {
    /** The incoming card is held in the centre until [PlaybackEngine] publishes the same occurrence. */
    CommitHold,

    /** The engine already plays the confirmed occurrence: it sits at rest and no neighbour is drawn. */
    Settled,

    /** No commit is pending: the current card follows the gesture and a neighbour shows while it is offset. */
    Gesture,
}

/** The frame decision: [offset] is the effective horizontal offset in card widths for the current card. */
@Immutable
internal data class CarouselFrame(
    val mode: CarouselFrameMode,
    val offset: Float,
)

/**
 * Decides one frame of the artwork carousel. The engine's publication and the `LaunchedEffect` that resets the gesture
 * offset run in different frames, so the frame must not rely on that reset: once the pending target is the current
 * occurrence, the card is drawn at rest in that same frame, and the neighbour of the new track is not drawn.
 */
internal fun resolveCarouselFrame(
    pending: PendingSwipeCommit?,
    playerOccurrenceId: String,
    playerQueueIndex: Int,
    gestureOffset: Float,
): CarouselFrame {
    if (pending == null) return CarouselFrame(CarouselFrameMode.Gesture, gestureOffset)
    val confirmed = pending.matchesOccurrence(playerOccurrenceId, playerQueueIndex)
    return if (confirmed) {
        CarouselFrame(CarouselFrameMode.Settled, 0f)
    } else {
        CarouselFrame(CarouselFrameMode.CommitHold, 0f)
    }
}

/**
 * Computes deterministic 3D-like perspective transform for a carousel card at [slotPosition].
 * At `slotPosition == 0f`, the card sits at exact center (`translationX = 0f`, `scale = 1f`,
 * `rotationY = 0f`, `alpha = 1f`, `zIndex = 1f`), ensuring seamless handoff without a second pop-in.
 */
internal fun carouselCardTransform(
    slotPosition: Float,
    travelDistancePx: Float,
    reducedMotion: Boolean,
): CarouselCardTransform {
    val absS = abs(slotPosition).coerceIn(0f, 1.25f)
    if (reducedMotion) {
        return CarouselCardTransform(
            translationX = 0f,
            scale = 1f,
            rotationY = 0f,
            alpha = if (absS < 0.5f) 1f else 0f,
            zIndex = 1f - absS,
        )
    }
    val clamped = absS.coerceAtMost(1f)
    return CarouselCardTransform(
        translationX = slotPosition * travelDistancePx,
        scale = 1f - 0.16f * clamped,
        rotationY = (-slotPosition * 14f).coerceIn(-18f, 18f),
        alpha = 1f - 0.65f * (absS * 0.9f).coerceIn(0f, 1f),
        zIndex = 1f - absS,
    )
}

/**
 * Applies soft rubber-band resistance when dragging past the start or end of the queue.
 */
internal fun applyCarouselEdgeResistance(
    rawFraction: Float,
    canNext: Boolean,
    canPrevious: Boolean,
): Float {
    val clamped = rawFraction.coerceIn(-1f, 1f)
    return when {
        clamped < 0f && !canNext -> (clamped * 0.22f).coerceAtLeast(-0.22f)
        clamped > 0f && !canPrevious -> (clamped * 0.22f).coerceAtMost(0.22f)
        else -> clamped
    }
}

/**
 * Decides whether a released horizontal drag commits to next (`-1`), previous (`+1`),
 * or cancels back to center (`0`), combining normalized offset and fling velocity.
 */
internal fun resolveCarouselSwipeDecision(
    offsetFraction: Float,
    velocityPxPerSec: Float,
    canNext: Boolean,
    canPrevious: Boolean,
): Int = when {
    canNext && (offsetFraction <= -0.28f || (offsetFraction < -0.05f && velocityPxPerSec <= -650f)) -> -1
    canPrevious && (offsetFraction >= 0.28f || (offsetFraction > 0.05f && velocityPxPerSec >= 650f)) -> 1
    else -> 0
}
