package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkFrameTest {

    private fun item(id: Int, occurrence: String = "ym:$id") = PlaybackItem(
        key = "ym:$id",
        kind = MediaKind.Audio,
        path = "",
        title = "Track $id",
        durationSeconds = 180,
        occurrenceId = occurrence,
    )

    private fun commit(targetIndex: Int, incoming: PlaybackItem) = PendingSwipeCommit(
        targetIndex = targetIndex,
        direction = -1,
        incomingItem = incoming,
        incomingProviderCover = null,
    )

    @Test
    fun withoutPendingCommitTheGestureOffsetIsUsed() {
        val frame = resolveCarouselFrame(null, "ym:1", 0, gestureOffset = -0.4f)
        assertEquals(CarouselFrameMode.Gesture, frame.mode)
        assertEquals(-0.4f, frame.offset, 0.0001f)
    }

    @Test
    fun confirmedTargetIsSettledInTheSameFrameEvenIfTheGestureOffsetIsStillOneCardAway() {
        // The engine has already published the target, but the LaunchedEffect that resets the offset has not run yet.
        val incoming = item(2)
        val frame = resolveCarouselFrame(
            pending = commit(targetIndex = 1, incoming = incoming),
            playerOccurrenceId = incoming.occurrenceId,
            playerQueueIndex = 1,
            gestureOffset = -1f,
        )
        assertEquals(CarouselFrameMode.Settled, frame.mode)
        assertEquals(0f, frame.offset, 0.0001f)
    }

    @Test
    fun heldUntilTheEnginePublishesTheTargetOccurrence() {
        val incoming = item(2)
        val frame = resolveCarouselFrame(
            pending = commit(targetIndex = 1, incoming = incoming),
            playerOccurrenceId = "ym:1",
            playerQueueIndex = 0,
            gestureOffset = -1f,
        )
        assertEquals(CarouselFrameMode.CommitHold, frame.mode)
    }

    @Test
    fun engineConfirmationDoesNotMeanTheDisplayedUiHasAcknowledgedTheCommit() {
        val incoming = item(2)
        val pending = commit(targetIndex = 1, incoming = incoming)
        // The raw engine has switched; the throttled UI is still showing the previous occurrence.
        assertEquals(true, pending.matchesOccurrence(incoming.occurrenceId, 1))
        assertEquals(false, pending.matchesOccurrence("ym:1", 0))
        val beforeUiAcknowledgement = resolveCarouselFrame(pending, "ym:1", 0, gestureOffset = -1f)
        assertEquals(CarouselFrameMode.CommitHold, beforeUiAcknowledgement.mode)
        // Releasing here would draw the old occurrence at rest, exactly the recorded rollback.
        assertEquals(CarouselFrameMode.Gesture, resolveCarouselFrame(null, "ym:1", 0, 0f).mode)
        val acknowledged = resolveCarouselFrame(pending, incoming.occurrenceId, 1, gestureOffset = -1f)
        assertEquals(CarouselFrameMode.Settled, acknowledged.mode)
        assertEquals(0f, acknowledged.offset, 0.0001f)
    }

    @Test
    fun pendingCommitDoesNotMatchNullOrWrongQueueIndex() {
        val pending = commit(targetIndex = 1, incoming = item(2))
        assertEquals(false, pending.matchesOccurrence(null, 1))
        assertEquals(false, pending.matchesOccurrence("ym:2", 0))
        assertEquals(true, pending.matchesOccurrence("ym:2", 1))
    }

    @Test
    fun sameTrackInAnotherQueueRowIsNotTheConfirmedTarget() {
        // Two rows carry the same track key: the queue index tells them apart.
        val incoming = item(2)
        val frame = resolveCarouselFrame(
            pending = commit(targetIndex = 3, incoming = incoming),
            playerOccurrenceId = incoming.occurrenceId,
            playerQueueIndex = 1,
            gestureOffset = 0f,
        )
        assertEquals(CarouselFrameMode.CommitHold, frame.mode)
    }

    @Test
    fun repeatedOccurrencesOfOneTrackAreDistinguishedByOccurrenceId() {
        val incoming = item(2, occurrence = "ym:2#b")
        val frame = resolveCarouselFrame(
            pending = commit(targetIndex = 1, incoming = incoming),
            playerOccurrenceId = "ym:2#a",
            playerQueueIndex = 1,
            gestureOffset = 0f,
        )
        assertEquals(CarouselFrameMode.CommitHold, frame.mode)
    }
}
