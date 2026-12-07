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
    fun analysingAndReadyKeepSlotAcrossHandoffButOldContentDoesNotMatchNewItem() {
        assertTrue(bgBeatPlayerSlotReserved(ready(item)))
        assertFalse(bgBeatStateMatchesDisplayedItem(ready(item), other))
        assertTrue(
            bgBeatPlayerSlotReserved(
                BgBeatUiState.Analyzing(fraction = 0.4f, stage = "wave", itemKey = item, accountId = "account")
            )
        )
        assertFalse(
            bgBeatStateMatchesDisplayedItem(
                BgBeatUiState.Analyzing(fraction = 0.4f, stage = "wave", itemKey = item, accountId = "account"),
                other
            )
        )
        assertTrue(bgBeatStateMatchesDisplayedItem(ready(other), other))
    }

    @Test
    fun staleEmptyStatesFromPreviousTrackNeverCreateAnEmptySlot() {
        val previousItemStates = listOf(
            BgBeatUiState.Idle(itemKey = item, accountId = "account"),
            BgBeatUiState.Ineligible(BgBeatIneligibleReason.NotDownloaded, itemKey = item, accountId = "account"),
            BgBeatUiState.Error("x", itemKey = item, accountId = "account")
        )
        val reservedForHandoff = previousItemStates.map(::bgBeatPlayerSlotReserved)
        assertEquals(listOf(false, false, false), reservedForHandoff)
        assertFalse(bgBeatStateMatchesDisplayedItem(previousItemStates[1], other))
    }

    @Test
    fun currentIdleIneligibleAndErrorTakeNoSpace() {
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Idle(itemKey = item, accountId = "account")))
        assertFalse(
            bgBeatPlayerSlotReserved(
                BgBeatUiState.Ineligible(BgBeatIneligibleReason.NotDownloaded, itemKey = item, accountId = "account")
            )
        )
        assertFalse(bgBeatPlayerSlotReserved(BgBeatUiState.Error("x", itemKey = item, accountId = "account")))
    }

    @Test
    fun twoUnavailableTracksKeepSlotCollapsedBeforeAndAfterStateHandoff() {
        val old = BgBeatUiState.Ineligible(BgBeatIneligibleReason.NotDownloaded, itemKey = item, accountId = "account")
        val new = BgBeatUiState.Ineligible(BgBeatIneligibleReason.NotDownloaded, itemKey = other, accountId = "account")
        // While playback already shows B, BG Beat can still expose A's state; neither frame has a waveform.
        assertEquals(listOf(false, false, false), listOf(old, old, new).map(::bgBeatPlayerSlotReserved))
        assertFalse(bgBeatStateMatchesDisplayedItem(old, other))
        assertTrue(bgBeatStateMatchesDisplayedItem(new, other))
    }

    @Test
    fun actualWaveformAndAnalysisReserveGeometry() {
        val analyzing = BgBeatUiState.Analyzing(fraction = 0.4f, stage = "wave", itemKey = other, accountId = "account")
        assertEquals(listOf(true, true), listOf(analyzing, ready(other)).map(::bgBeatPlayerSlotReserved))
    }
}
