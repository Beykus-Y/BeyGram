package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.ReceivedGiftFilter
import com.beykus.beygram.domain.model.ReceivedGiftSort
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TdReceivedGiftsFilterMappingTest {

    private val owner = TdApi.MessageSenderUser(12345L)

    @Test
    fun allFilterExcludesNothing() {
        val req = buildGetReceivedGiftsRequest(owner = owner, filter = ReceivedGiftFilter.All)
        assertSame(owner, req.ownerId)
        assertEquals(0, req.collectionId)
        assertFalse(req.excludeUnsaved)
        assertFalse(req.excludeSaved)
        assertFalse(req.excludeUnlimited)
        assertFalse(req.excludeUpgradable)
        assertFalse(req.excludeNonUpgradable)
        assertFalse(req.excludeUpgraded)
        assertFalse(req.excludeWithoutColors)
        assertFalse(req.excludeHosted)
        assertFalse(req.sortByPrice)
    }

    @Test
    fun collectibleFilterExcludesUnlimitedUpgradableAndNonUpgradableLeavingOnlyUpgraded() {
        val req = buildGetReceivedGiftsRequest(
            owner = owner,
            collectionId = 7,
            filter = ReceivedGiftFilter.Collectible,
            sort = ReceivedGiftSort.Price,
            offset = "page_2",
            limit = 25
        )
        assertEquals(7, req.collectionId)
        assertFalse(req.excludeUnsaved)
        assertFalse(req.excludeSaved)
        assertTrue(req.excludeUnlimited)
        assertTrue(req.excludeUpgradable)
        assertTrue(req.excludeNonUpgradable)
        assertFalse(req.excludeUpgraded)
        assertFalse(req.excludeWithoutColors)
        assertFalse(req.excludeHosted)
        assertTrue(req.sortByPrice)
        assertEquals("page_2", req.offset)
        assertEquals(25, req.limit)
    }

    @Test
    fun regularFilterExcludesOnlyUpgraded() {
        val req = buildGetReceivedGiftsRequest(owner = owner, filter = ReceivedGiftFilter.Regular)
        assertFalse(req.excludeUnsaved)
        assertFalse(req.excludeSaved)
        assertFalse(req.excludeUnlimited)
        assertFalse(req.excludeUpgradable)
        assertFalse(req.excludeNonUpgradable)
        assertTrue(req.excludeUpgraded)
    }

    @Test
    fun savedFilterExcludesUnsaved() {
        val req = buildGetReceivedGiftsRequest(owner = owner, filter = ReceivedGiftFilter.Saved)
        assertTrue(req.excludeUnsaved)
        assertFalse(req.excludeSaved)
        assertFalse(req.excludeUnlimited)
        assertFalse(req.excludeUpgradable)
        assertFalse(req.excludeNonUpgradable)
        assertFalse(req.excludeUpgraded)
    }

    @Test
    fun unsavedFilterExcludesSaved() {
        val req = buildGetReceivedGiftsRequest(owner = owner, filter = ReceivedGiftFilter.Unsaved)
        assertFalse(req.excludeUnsaved)
        assertTrue(req.excludeSaved)
        assertFalse(req.excludeUnlimited)
        assertFalse(req.excludeUpgradable)
        assertFalse(req.excludeNonUpgradable)
        assertFalse(req.excludeUpgraded)
    }
}
