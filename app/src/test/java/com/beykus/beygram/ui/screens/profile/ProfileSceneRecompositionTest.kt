package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.model.GiftCollectibleDetails
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.domain.model.ReceivedGiftItem
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.util.concurrent.atomic.AtomicInteger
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
class ProfileSceneRecompositionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pinnedGiftsDoNotRecomposeDuringScrollFrames() {
        val recompositions = AtomicInteger(0)
        var collapse by mutableFloatStateOf(0f)
        val gifts = listOf(
            ReceivedGiftItem(
                id = "g1", senderName = "Alice", dateSeconds = 1000, emoji = "🎁",
                starCount = 50L, name = "Gift 1", text = "", isPrivate = false,
                isSaved = true, isUpgraded = true, wasRefunded = false, isPinned = true,
                collectible = GiftCollectibleDetails(
                    number = 1, symbol = null, backdropCenterColor = 0x224466,
                    backdropEdgeColor = 0x112233, backdropSymbolColor = 0x88AACC,
                    backdropTextColor = 0xFFFFFF, modelRarityPerMille = 10,
                    modelRarityTier = null, upgradedGiftId = 101L
                )
            )
        )

        compose.setContent {
            BeyGramTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    SideEffect { recompositions.incrementAndGet() }
                    ProfileHeaderPinnedGifts(
                        gifts = gifts,
                        emojiStatusUpgradedGiftId = null,
                        frame = {
                            ProfileSceneFrame(
                                collapse = collapse,
                                travelPx = 300f,
                                stageHeightPx = 320f,
                                stageBottomPx = 320f - collapse * 300f,
                                titleRect = SceneRect(20f, 200f, 340f, 234f),
                                statusRect = SceneRect(20f, 238f, 340f, 258f),
                                badgesRect = SceneRect(20f, 258f, 340f, 258f),
                                photoWidthPx = 360f,
                                photoHeightPx = 320f,
                                revealEnabled = true,
                                canToggleReveal = collapse == 0f,
                                avatarRect = SceneRect(124f, 64f, 236f, 176f),
                                layerScale = 1f,
                                layerSidePx = 360f,
                                clipTopPx = 56f,
                                parallaxPx = 0f,
                                displayedBottomPx = 258f
                            )
                        },
                        reveal = { 0f },
                        preset = ProfileSceneDensity.Balanced,
                        reduceMotion = false,
                        stageTopLocalPx = 64f,
                        toolbarBottomLocalPx = 56f
                    )
                }
            }
        }

        compose.waitForIdle()
        val initialCount = recompositions.get()

        listOf(0.05f, 0.12f, 0.25f, 0.38f, 0.65f, 0.90f, 1.0f, 0.2f, 0.0f).forEach { next ->
            compose.runOnIdle { collapse = next }
            compose.waitForIdle()
        }

        assertEquals(
            "Scrolling collapse frames must not recompose ProfileHeaderPinnedGifts",
            initialCount,
            recompositions.get()
        )
    }

    @Test
    fun profileSceneCoverAndScrollDoNotTriggerPerPixelScreenRecomposition() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileSceneSettings.load(context)
        ProfileSceneSettings.setEnabled(context, true)
        val profile = ProfileState(
            ProfileInfo(
                id = 55L,
                title = "Иван Петров",
                bio = "Строка профиля 1\nСтрока профиля 2\nСтрока профиля 3",
                status = ProfilePresence.Online
            )
        )
        val screenRecompositions = AtomicInteger(0)
        try {
            compose.setContent {
                BeyGramTheme(darkTheme = true) {
                    SideEffect { screenRecompositions.incrementAndGet() }
                    ProfileScreen(
                        state = profile,
                        isOwnProfile = false,
                        observeFile = { MutableStateFlow(com.beykus.beygram.domain.model.MediaFileState(it)) },
                        downloadFile = {},
                        onBack = {},
                        onRefresh = {},
                        onEdit = {},
                        setPhoto = { Result.success(Unit) },
                        lastSeenStyle = LastSeenStyle.Relative,
                        accountId = "acc_recomp"
                    )
                }
            }
            compose.waitForIdle()
            val afterSettle = screenRecompositions.get()
            val scrollable = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            repeat(6) {
                scrollable.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, 45f) }
                compose.waitForIdle()
            }
            val afterScroll = screenRecompositions.get()
            assertTrue(
                "Expected minimal/zero root recompositions during scroll, had $afterSettle -> $afterScroll",
                afterScroll - afterSettle <= 2
            )
        } finally {
            ProfileSceneSettings.setEnabled(context, false)
        }
    }
}
