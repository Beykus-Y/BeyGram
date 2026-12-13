package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.GiftCatalogItem
import com.beykus.beygram.domain.model.GiftCollectionItem
import com.beykus.beygram.domain.model.GiftSendOutcome
import com.beykus.beygram.domain.model.GiftsInfo
import com.beykus.beygram.domain.model.GiftsScreenTab
import com.beykus.beygram.domain.model.ReceivedGiftFilter
import com.beykus.beygram.domain.model.ReceivedGiftItem
import com.beykus.beygram.domain.model.ReceivedGiftSort
import com.beykus.beygram.domain.model.ReceivedGiftsPage
import com.beykus.beygram.domain.model.StarBalance
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class GiftsCollectionsFilterTest {
    @get:Rule val compose = createComposeRule()

    private fun sampleGift(id: String, name: String, isPinned: Boolean = false) = ReceivedGiftItem(
        id = id,
        senderName = "Alice",
        dateSeconds = 1_700_000_000,
        emoji = "\uD83C\uDF81",
        starCount = 50L,
        name = name,
        text = "",
        isPrivate = false,
        isSaved = true,
        isUpgraded = false,
        wasRefunded = false,
        isPinned = isPinned
    )

    @Test
    fun otherProfileSeparatesReceivedGiftsAndShopAndLoadsCollections() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val queries = mutableListOf<Triple<Int, ReceivedGiftFilter, ReceivedGiftSort>>()
        val baseInfo = GiftsInfo(
            balance = StarBalance(200L),
            catalog = listOf(GiftCatalogItem(1L, "\uD83C\uDF81", 15L, false, null, false, false)),
            received = listOf(sampleGift("g1", "Rose")),
            receivedNextOffset = "next_1",
            collections = listOf(GiftCollectionItem(id = 7, name = "Favorites", giftCount = 1, emoji = "⭐")),
            isPremium = false,
            receivedUnavailable = false,
            collectionsUnavailable = false,
            textMaxLength = 128
        )

        compose.setContent {
            BeyGramTheme(darkTheme = false) {
                GiftsScreen(
                    accountId = "acc_1",
                    title = "Gifts",
                    profileId = 99L,
                    profileTitle = "Bob",
                    isSelf = false,
                    initialTab = GiftsScreenTab.Received,
                    load = { Result.success(baseInfo) },
                    loadMoreReceived = { Result.success(ReceivedGiftsPage(emptyList(), "")) },
                    loadReceivedPage = { collectionId, filter, sort, offset ->
                        queries += Triple(collectionId, filter, sort)
                        if (offset == "next_1") {
                            Result.success(ReceivedGiftsPage(listOf(sampleGift("g2", "Gem")), ""))
                        } else {
                            Result.success(ReceivedGiftsPage(listOf(sampleGift("g3", "Star Gift")), ""))
                        }
                    },
                    send = { _, _, _ -> GiftSendOutcome.Sent },
                    onOpenStars = {},
                    onBack = {}
                )
            }
        }

        compose.onNodeWithText("Rose").assertIsDisplayed()
        compose.onNodeWithText("⭐ Favorites (1)").assertIsDisplayed().performClick()
        compose.onNodeWithText("Star Gift").assertIsDisplayed()
        assertEquals(Triple(7, ReceivedGiftFilter.All, ReceivedGiftSort.Date), queries.last())

        // Switch to Shop tab without losing received gifts tab separation.
        compose.onNodeWithText(context.getString(R.string.gifts_tab_shop)).performClick()
        compose.onNodeWithText(context.getString(R.string.gifts_catalog_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.gifts_send)).assertIsDisplayed()
    }

    @Test
    fun hidingTheLastSavedGiftKeepsTheFilterAndItsNextPage() =
        verifySavedFilterMutation(wasSaved = true)

    @Test
    fun showingTheLastUnsavedGiftKeepsTheFilterAndItsNextPage() =
        verifySavedFilterMutation(wasSaved = false)

    private fun verifySavedFilterMutation(wasSaved: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val filter = if (wasSaved) ReceivedGiftFilter.Saved else ReceivedGiftFilter.Unsaved
        val filterLabel = context.getString(
            if (wasSaved) R.string.gifts_received_filter_saved else R.string.gifts_received_filter_unsaved
        )
        val changeLabel = context.getString(
            if (wasSaved) R.string.gifts_action_hide_profile else R.string.gifts_action_show_profile
        )
        val original = sampleGift("moving", "Moving Gift").copy(isSaved = wasSaved)
        val older = sampleGift("older", "Older Gift").copy(isSaved = wasSaved)
        val pages = mutableListOf<Pair<ReceivedGiftFilter, String>>()
        val mutations = mutableListOf<Pair<String, Boolean>>()
        compose.setContent {
            BeyGramTheme(darkTheme = false) {
                GiftsScreen(
                    accountId = "own-filter-mutation",
                    title = "Gifts",
                    profileId = 1L,
                    profileTitle = "Me",
                    isSelf = true,
                    initialTab = GiftsScreenTab.Received,
                    load = {
                        Result.success(GiftsInfo(
                            balance = StarBalance(0L), catalog = emptyList(), received = listOf(original),
                            receivedNextOffset = "", collections = emptyList(), isPremium = false,
                            receivedUnavailable = false, collectionsUnavailable = false, textMaxLength = 128,
                        ))
                    },
                    loadMoreReceived = { error("Use the explicit filtered page loader") },
                    toggleGiftSaved = { id, saved ->
                        mutations += id to saved
                        Result.success(Unit)
                    },
                    loadReceivedPage = { _, selected, _, offset ->
                        pages += selected to offset
                        when (offset) {
                            "" -> Result.success(ReceivedGiftsPage(listOf(original), "next-page"))
                            "next-page" -> Result.success(ReceivedGiftsPage(listOf(older), ""))
                            else -> error("Unexpected gift cursor")
                        }
                    },
                    send = { _, _, _ -> error("Filtering gifts must not send") },
                    onOpenStars = {},
                    onBack = {},
                )
            }
        }

        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText(filterLabel))
        compose.onNodeWithText(filterLabel).performClick()
        list.performScrollToNode(hasText(original.name))
        compose.onNodeWithText(original.name).performClick()
        compose.onNodeWithText(changeLabel).performClick()
        compose.onNodeWithText(original.name).assertDoesNotExist()
        assertEquals(listOf(original.id to !wasSaved), mutations)
        assertEquals(listOf(filter to ""), pages)

        val loadMore = context.getString(R.string.gifts_received_more)
        list.performScrollToNode(hasText(loadMore))
        compose.onNodeWithText(loadMore).performClick()
        list.performScrollToNode(hasText(older.name))
        compose.onNodeWithText(older.name).assertIsDisplayed()
        assertEquals(listOf(filter to "", filter to "next-page"), pages)
    }

    @Test
    fun ownProfileShopIsReadOnlyWithHintAndKeepsAuctionAndResale() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val baseInfo = GiftsInfo(
            balance = StarBalance(500L),
            catalog = listOf(
                GiftCatalogItem(1L, "\uD83C\uDF81", 15L, false, null, false, false),
                GiftCatalogItem(2L, "\uD83C\uDFC6", 50L, false, null, false, false, auctionId = "auc_1"),
                GiftCatalogItem(3L, "\uD83D\uDC8E", 100L, true, 0, false, true, resaleCount = 3, minResaleStarCount = 200L)
            ),
            received = emptyList(),
            receivedNextOffset = "",
            collections = emptyList(),
            isPremium = true,
            receivedUnavailable = false,
            collectionsUnavailable = false,
            textMaxLength = 128
        )

        compose.setContent {
            BeyGramTheme(darkTheme = false) {
                GiftsScreen(
                    accountId = "acc_1",
                    title = "Gifts",
                    profileId = 1L,
                    profileTitle = "Me",
                    isSelf = true,
                    initialTab = GiftsScreenTab.Shop,
                    load = { Result.success(baseInfo) },
                    loadMoreReceived = { Result.success(ReceivedGiftsPage(emptyList(), "")) },
                    send = { _, _, _ -> GiftSendOutcome.Sent },
                    onOpenStars = {},
                    onBack = {}
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.gifts_catalog_own_hint)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.gifts_send)).assertDoesNotExist()
        compose.onAllNodesWithText(context.getString(R.string.gift_auction_title)).onFirst().assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        compose.onAllNodesWithText(context.getString(R.string.gifts_resale_title)).onLast().assertIsDisplayed()
    }
}
