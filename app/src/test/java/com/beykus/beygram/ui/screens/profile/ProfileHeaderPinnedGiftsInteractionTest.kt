package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.model.GiftCollectibleDetails
import com.beykus.beygram.domain.model.GiftVisual
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ReceivedGiftItem
import com.beykus.beygram.domain.model.StickerFileFormat
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class ProfileHeaderPinnedGiftsInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun collapsedHeaderRemovesPinnedGiftsFromHitTestingAndTalkBackAndRestoresWhenExpanded() {
        var collapse by mutableFloatStateOf(0f)
        var rowClicks by mutableIntStateOf(0)
        val fileObservations = AtomicInteger(0)
        val fileAccess = GiftFileAccess(
            observeFile = { id ->
                fileObservations.incrementAndGet()
                MutableStateFlow(MediaFileState(id))
            },
            downloadFile = {},
        )
        val gift = ReceivedGiftItem(
            id = "g1",
            senderName = "Alice",
            dateSeconds = 1000,
            emoji = "🎁",
            starCount = 50L,
            name = "Crystal Star",
            text = "",
            isPrivate = false,
            isSaved = true,
            isUpgraded = true,
            wasRefunded = false,
            isPinned = true,
            visual = GiftVisual(91, StickerFileFormat.Tgs, null, 40, 40),
            collectible = GiftCollectibleDetails(
                number = 7,
                symbol = null,
                backdropCenterColor = 0x224466,
                backdropEdgeColor = 0x112233,
                backdropSymbolColor = 0x88AACC,
                backdropTextColor = 0xFFFFFF,
                modelRarityPerMille = 10,
                modelRarityTier = null,
                upgradedGiftId = 101L
            )
        )
        var slotCenterX = 0f
        var slotCenterY = 0f

        compose.setContent {
            val density = LocalDensity.current.density
            val slot = computePinnedGiftSlots(
                containerWidthPx = 360f * density,
                containerHeightPx = 320f * density,
                avatarCenterXPx = 180f * density,
                avatarCenterYPx = 120f * density,
                avatarRadiusPx = 56f * density,
                toolbarBottomPx = 56f * density,
                titleTopPx = 192f * density,
                itemSizePx = 40f * density,
                densityScale = density,
                preset = ProfileSceneDensity.Balanced,
                count = 1
            ).single()
            slotCenterX = slot.xPx + 20f * density
            slotCenterY = slot.yPx + 20f * density

            BeyGramTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .offset { IntOffset(slot.xPx.roundToInt(), slot.yPx.roundToInt()) }
                            .size(40.dp)
                            .clickable { rowClicks++ }
                    ) {
                        Text("Underlying row")
                    }
                    ProvideGiftFileAccess(fileAccess) {
                        ProfileHeaderPinnedGifts(
                            gifts = listOf(gift),
                            emojiStatusUpgradedGiftId = null,
                            frame = {
                                ProfileSceneFrame(
                                    collapse = collapse,
                                    travelPx = 300f,
                                    stageHeightPx = 320f * density,
                                    stageBottomPx = 320f * density,
                                    titleRect = SceneRect(20f, 200f, 340f, 234f),
                                    statusRect = SceneRect(20f, 238f, 340f, 258f),
                                    badgesRect = SceneRect(20f, 258f, 340f, 258f),
                                    photoWidthPx = 360f * density,
                                    photoHeightPx = 320f * density,
                                    revealEnabled = true,
                                    canToggleReveal = collapse == 0f,
                                    avatarRect = SceneRect(124f, 64f, 236f, 176f),
                                    layerScale = 1f,
                                    layerSidePx = 360f * density,
                                    clipTopPx = 56f * density,
                                    parallaxPx = 0f,
                                    displayedBottomPx = 258f
                                )
                            },
                            reveal = { 0f },
                            preset = ProfileSceneDensity.Balanced,
                            reduceMotion = false,
                            stageTopLocalPx = 64f * density,
                            toolbarBottomLocalPx = 56f * density
                        )
                    }
                }
            }
        }

        val giftNode = compose.onNodeWithContentDescription("Crystal Star #7")
        giftNode.assertIsDisplayed().assertHasClickAction()
        val initialNodeId = giftNode.fetchSemanticsNode().id
        val initialObservations = fileObservations.get()
        assertTrue(initialObservations > 0)

        // Cross the threshold several times. Invisible gifts must not intercept taps or
        // expose accessibility actions, and the same visual/observers must survive.
        repeat(3) {
            compose.runOnIdle { collapse = 1f }
            giftNode.assertDoesNotExist()
            compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(slotCenterX, slotCenterY)) }
            compose.runOnIdle { assertEquals(it + 1, rowClicks) }

            compose.runOnIdle { collapse = 0f }
            giftNode.assertIsDisplayed().assertHasClickAction()
            assertEquals(initialNodeId, giftNode.fetchSemanticsNode().id)
            assertEquals(initialObservations, fileObservations.get())
        }
        giftNode.performClick()
        compose.onNodeWithText("Crystal Star").assertIsDisplayed()
    }
}
