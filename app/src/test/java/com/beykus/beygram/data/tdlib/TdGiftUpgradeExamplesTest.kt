package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.GiftUpgradeExamples
import com.beykus.beygram.domain.model.ReceivedGiftItem
import com.beykus.beygram.ui.screens.profile.upgradeExampleId
import org.drinkless.tdlib.TdApi
import org.junit.Assert.*
import org.junit.Test

class TdGiftUpgradeExamplesTest {
    @Test
    fun keepsOnlyBoundedServerSamplesInTheirOwnGroups() {
        val preview = TdApi.GiftUpgradePreview().apply {
            models = (listOf(" ", "First", " First ") + (2..12).map { "Model $it" })
                .map { TdApi.UpgradedGiftModel().apply { name = it } }.toTypedArray()
            symbols = arrayOf(TdApi.UpgradedGiftSymbol().apply { name = "Moon" })
            backdrops = arrayOf(TdApi.UpgradedGiftBackdrop().apply { name = "Blue" })
        }
        val examples = preview.toGiftUpgradeExamples()
        assertEquals(listOf("First", "Model 2", "Model 3", "Model 4", "Model 5", "Model 6"), examples.models)
        assertEquals(listOf("Moon"), examples.symbols)
        assertEquals(listOf("Blue"), examples.backdrops)
        assertFalse(examples.isEmpty)
        assertTrue(TdApi.GiftUpgradePreview().toGiftUpgradeExamples().isEmpty)
    }

    @Test
    fun keepsOnlyTheServerColorsForTheRetainedSampleAndNeverSynthesizesMissingColors() {
        fun sample(label: String, center: Int? = null, edge: Int? = null) = TdApi.UpgradedGiftBackdrop().apply {
            name = label
            if (center != null && edge != null) {
                colors = TdApi.UpgradedGiftBackdropColors().apply { centerColor = center; edgeColor = edge }
            }
        }
        val examples = TdApi.GiftUpgradePreview().apply {
            backdrops = arrayOf(
                sample(" ", 0, 0xFFFFFF),
                sample("Night", 0, 0x123456),
                sample(" Night ", 0xFFFFFF, 0x101010),
                sample("No colors"),
                sample("Invalid", 0x1000000, -1),
                sample("Pearl", 0xFFFFFF, 0x777777),
                sample("Fifth", 0x445566, 0xFFFFFF),
                sample("Sixth", 0x123456, 0x013579),
                sample("Capped", 0, 0),
            )
        }.toGiftUpgradeExamples()
        assertEquals(listOf("Night", "No colors", "Invalid", "Pearl", "Fifth", "Sixth"), examples.backdrops)
        assertEquals(setOf("Night", "Pearl", "Fifth", "Sixth"), examples.backdropColors.keys)
        assertEquals(GiftUpgradeExamples.BackdropColors(0, 0x123456), examples.backdropColors["Night"])
        assertEquals(GiftUpgradeExamples.BackdropColors(0xFFFFFF, 0x777777), examples.backdropColors["Pearl"])
    }

    @Test
    fun onlyOwnEligibleRegularGiftWithRealIdsCanRequestExamples() {
        val gift = ReceivedGiftItem(
            id = "received-id", senderName = null, dateSeconds = 0, emoji = "", starCount = null,
            name = "", text = "", isPrivate = false, isSaved = false, isUpgraded = false,
            wasRefunded = false, canBeUpgraded = true, regularGiftId = 42L,
        )
        assertEquals(42L, gift.upgradeExampleId(isSelf = true))
        assertNull(gift.upgradeExampleId(isSelf = false))
        for (ineligible in listOf(
            gift.copy(id = ""), gift.copy(regularGiftId = null), gift.copy(regularGiftId = 0L),
            gift.copy(canBeUpgraded = false), gift.copy(isUpgraded = true), gift.copy(wasRefunded = true),
        )) assertNull(ineligible.upgradeExampleId(isSelf = true))
    }
}
