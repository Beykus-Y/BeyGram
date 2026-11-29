package com.beykus.beygram.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GiftTextAndPagingTest {
    private fun gift(id: String, name: String) = ReceivedGiftItem(
        id = id,
        senderName = null,
        dateSeconds = 0,
        emoji = "",
        starCount = null,
        name = name,
        text = "",
        isPrivate = false,
        isSaved = true,
        isUpgraded = false,
        wasRefunded = false
    )

    @Test
    fun `missing or implausible server limit keeps the default`() {
        assertEquals(128, GIFT_TEXT_MAX_LENGTH_DEFAULT)
        assertEquals(GIFT_TEXT_MAX_LENGTH_DEFAULT, giftTextLimit(null))
        assertEquals(GIFT_TEXT_MAX_LENGTH_DEFAULT, giftTextLimit(0L))
        assertEquals(GIFT_TEXT_MAX_LENGTH_DEFAULT, giftTextLimit(-1L))
        assertEquals(GIFT_TEXT_MAX_LENGTH_DEFAULT, giftTextLimit(100_000L))
    }

    @Test
    fun `plausible server limit is used as reported`() {
        assertEquals(255, giftTextLimit(255L))
        assertEquals(4096, giftTextLimit(4096L))
    }

    @Test
    fun `text is valid up to the limit and too long beyond it`() {
        assertEquals(GiftTextValidation.Valid, validateGiftText("", 128))
        assertEquals(GiftTextValidation.Valid, validateGiftText("a".repeat(128), 128))
        assertEquals(GiftTextValidation.TooLong, validateGiftText("a".repeat(129), 128))
    }

    @Test
    fun `length is counted in UTF-16 units like the dialog counter`() {
        // Each gift emoji is two UTF-16 units: 64 of them fit a limit of 128, 65 do not.
        assertEquals(GiftTextValidation.Valid, validateGiftText("🎁".repeat(64), 128))
        assertEquals(GiftTextValidation.TooLong, validateGiftText("🎁".repeat(65), 128))
    }

    @Test
    fun `merging a page keeps one copy of each gift in arrival order`() {
        val first = listOf(gift("1", "a"), gift("2", "b"))
        val next = listOf(gift("2", "b-again"), gift("3", "c"))

        val merged = mergeReceivedGifts(first, next)

        assertEquals(listOf("1", "2", "3"), merged.map { it.id })
        assertEquals("b", merged.single { it.id == "2" }.name)
    }

    @Test
    fun `a page that repeats only known gifts adds nothing`() {
        val known = listOf(gift("1", "a"))

        assertEquals(known, mergeReceivedGifts(known, listOf(gift("1", "a"))))
    }

    @Test
    fun `an empty or unchanged cursor ends the list`() {
        assertEquals("", nextReceivedGiftsOffset(requestedOffset = "", returnedOffset = ""))
        assertEquals("", nextReceivedGiftsOffset(requestedOffset = "abc", returnedOffset = ""))
        assertEquals("", nextReceivedGiftsOffset(requestedOffset = "abc", returnedOffset = "abc"))
        assertEquals("def", nextReceivedGiftsOffset(requestedOffset = "abc", returnedOffset = "def"))
    }

    @Test
    fun `walking pages until the cursor stops loads every gift once`() {
        val pages = mapOf(
            "" to ReceivedGiftsPage(listOf(gift("1", "a"), gift("2", "b")), nextOffset = "p2"),
            "p2" to ReceivedGiftsPage(listOf(gift("2", "b"), gift("3", "c")), nextOffset = "p3"),
            "p3" to ReceivedGiftsPage(listOf(gift("4", "d")), nextOffset = "p3")
        )
        var offset = ""
        var loaded = emptyList<ReceivedGiftItem>()
        var requests = 0
        do {
            val page = pages.getValue(offset)
            requests++
            loaded = mergeReceivedGifts(loaded, page.gifts)
            offset = nextReceivedGiftsOffset(offset, page.nextOffset)
        } while (offset.isNotEmpty() && requests < 10)

        assertEquals(listOf("1", "2", "3", "4"), loaded.map { it.id })
        assertEquals(3, requests)
    }

    /** A gift of another user: TDLib gives no receivedGiftId, so the id is blank and the row key is positional. */
    private fun foreignGift(page: String, index: Int, name: String = "Bear") = ReceivedGiftItem(
        id = "",
        senderName = "Sender",
        dateSeconds = 1000,
        emoji = "",
        starCount = 50L,
        name = name,
        text = "",
        isPrivate = false,
        isSaved = false,
        isUpgraded = false,
        wasRefunded = false,
        uiKey = "$page#$index"
    )

    @Test
    fun `foreign gifts with blank ids are not collapsed across pages`() {
        val page1 = listOf(foreignGift("o::c:0", 0), foreignGift("o::c:0", 1), foreignGift("o::c:0", 2))
        val page2 = listOf(foreignGift("o:p2:c:0", 0), foreignGift("o:p2:c:0", 1))

        val merged = mergeReceivedGifts(page1, page2)

        assertEquals(5, merged.size)
        assertEquals(5, merged.map { it.uiKey }.toSet().size)
    }

    @Test
    fun `identical foreign gifts with blank ids stay separate`() {
        val twins = listOf(foreignGift("o::c:0", 0, "Same"), foreignGift("o::c:0", 1, "Same"))

        val merged = mergeReceivedGifts(emptyList(), twins)

        assertEquals(2, merged.size)
        assertNotEquals(merged[0].uiKey, merged[1].uiKey)
    }

    @Test
    fun `real ids repeated across pages keep the first occurrence`() {
        val first = listOf(gift("7", "first"))
        val next = listOf(gift("7", "second"), gift("8", "other"))

        val merged = mergeReceivedGifts(first, next)

        assertEquals(listOf("7", "8"), merged.map { it.id })
        assertEquals("first", merged.first().name)
    }

    @Test
    fun `blank and real ids mixed keep every blank and one of each real id`() {
        val first = listOf(foreignGift("o::c:0", 0), gift("1", "a"))
        val next = listOf(foreignGift("o:p2:c:0", 0), gift("1", "a-again"), gift("2", "b"))

        val merged = mergeReceivedGifts(first, next)

        assertEquals(listOf("", "1", "", "2"), merged.map { it.id })
        assertEquals(4, merged.map { it.uiKey }.toSet().size)
    }

    @Test
    fun `empty and single gift lists merge cleanly`() {
        assertEquals(emptyList<ReceivedGiftItem>(), mergeReceivedGifts(emptyList(), emptyList()))
        val one = listOf(gift("1", "a"))
        assertEquals(one, mergeReceivedGifts(emptyList(), one))
        assertEquals(one, mergeReceivedGifts(one, emptyList()))
    }

    @Test
    fun `ui key defaults to the real id for own gifts`() {
        assertEquals("1", gift("1", "a").uiKey)
    }
}
