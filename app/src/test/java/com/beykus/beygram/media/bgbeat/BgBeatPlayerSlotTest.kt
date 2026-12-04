package com.beykus.beygram.media.bgbeat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BgBeatPlayerSlotTest {

    private val item = "track-a"
    private val other = "track-b"

    private fun ready(key: String) = BgBeatUiState.Ready(
        analysis = BgBeatAnalysis(
            status = BgBeatStatus.OK,
            analyzed = true,
            bpm = 120.0,
            bpmConfidence = 0.9f,
            tempoStable = true,
            octaveAmbiguous = false
        ),
        itemKey = key,
        accountId = "account"
    )

    @Test
    fun disabledNeverReservesSlot() {
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Disabled))
    }

    @Test
    fun analysingAndReadyForSameTrackKeepSlot() {
        assertTrue(bgBeatPlayerSlotReserved(ready(item)))
        assertTrue(
            bgBeatPlayerSlotReserved(
                BgBeatUiState.Analyzing(fraction = 0.4f, stage = "wave", itemKey = item, accountId = "account")
            )
        )
    }

    @Test
    fun idleIneligibleAndErrorTakeNoSpace() {
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Idle(itemKey = item, accountId = "account")))
        assertFalse(
            bgBeatPlayerSlotReserved(
                BgBeatUiState.Ineligible(BgBeatIneligibleReason.NotDownloaded, itemKey = item, accountId = "account")
            )
        )
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Error("x", itemKey = item, accountId = "account")))
    }

    @Test
    fun twoTracksWithoutWaveformsDoNotExpandTheSlotDuringUiHandoff() {
        val old = ineligible(item)
        val new = ineligible(other)
        // The player changes to B before the analysis collector sees B. The middle frame still has A's state.
        assertEquals(listOf(false, false, false), listOf(old, old, new).map(::bgBeatPlayerSlotReserved))
    }

    @Test
    fun existingWaveformKeepsItsSlotUntilTheNextWaveformIsReady() {
        val old = ready(item)
        val analyzing = BgBeatUiState.Analyzing(fraction = 0.4f, stage = "wave", itemKey = other, accountId = "account")
        assertEquals(listOf(true, true, true, true), listOf(old, old, analyzing, ready(other)).map(::bgBeatPlayerSlotReserved))
    }

    private fun ineligible(key: String) = BgBeatUiState.Ineligible(
        BgBeatIneligibleReason.NotDownloaded,
        itemKey = key,
        accountId = "account"
    )
}
