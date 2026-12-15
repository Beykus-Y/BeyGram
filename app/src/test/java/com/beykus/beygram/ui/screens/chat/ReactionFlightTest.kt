package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.geometry.Offset
import com.beykus.beygram.domain.model.ReactionOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReactionFlightTest {
    @Test
    fun trajectoryStartsAtThePickerAndEndsAtTheChip() {
        val picker = Offset(20f, 60f)
        val chip = Offset(100f, 100f)

        assertEquals(picker, reactionFlightPosition(picker, chip, 0f, 24f))
        assertEquals(Offset(60f, 56f), reactionFlightPosition(picker, chip, 0.5f, 24f))
        assertEquals(chip, reactionFlightPosition(picker, chip, 1f, 24f))
    }

    @Test
    fun olderConfirmationsAndDuplicateAcknowledgementsDoNotStartAFlight() {
        val state = ReactionFlightState()
        val target = ReactionFlightTarget(1, ReactionOption("👍"))
        val first = state.capture(target, Offset.Zero)
        val second = state.capture(target, Offset.Zero)
        state.accept(first)
        assertNull(state.active)
        state.accept(second)
        assertSame(second, state.active)
        state.finish(second)
        state.accept(second)
        assertNull(state.active)
    }
}
