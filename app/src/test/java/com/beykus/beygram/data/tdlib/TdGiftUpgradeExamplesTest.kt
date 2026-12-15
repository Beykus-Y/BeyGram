package com.beykus.beygram.data.tdlib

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
