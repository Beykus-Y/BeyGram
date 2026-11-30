package com.beykus.beygram.media.bgbeat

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
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Disabled, item))
    }

    @Test
    fun analysingAndReadyForSameTrackKeepSlot() {
        assertTrue(bgBeatPlayerSlotReserved(ready(item), item))
        assertTrue(
            bgBeatPlayerSlotReserved(
                BgBeatUiState.Analyzing(fraction = 0.4f, stage = "wave", itemKey = item, accountId = "account"),
                item
            )
        )
    }

    @Test
    fun idleIneligibleAndErrorForSameTrackTakeNoSpace() {
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Idle(itemKey = item, accountId = "account"), item))
        assertFalse(
            bgBeatPlayerSlotReserved(
                BgBeatUiState.Ineligible(BgBeatIneligibleReason.NotDownloaded, itemKey = item, accountId = "account"),
                item
            )
        )
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Error("x", itemKey = item, accountId = "account"), item))
    }

    @Test
    fun stateOfAnotherTrackHoldsSlotDuringTrackChange() {
        assertTrue(bgBeatPlayerSlotReserved(ready(other), item))
        assertTrue(bgBeatPlayerSlotReserved(BgBeatUiState.Idle(itemKey = other, accountId = "account"), item))
    }
}
