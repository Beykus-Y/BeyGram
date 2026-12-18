package com.beykus.beygram.ui.screens.music

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdvancedMusicTopSourcesTest {
    @get:Rule val compose = createComposeRule()
    private val selected = mutableStateOf(MusicHomeSource.Telegram)
    private val widthDp = mutableStateOf(360)
    private val app get() = RuntimeEnvironment.getApplication()
    private fun source(value: MusicHomeSource) = compose.onNodeWithTag("advanced_music_source_${value.storageKey}")

    private fun show(width: Int, fontScale: Float, withSoundCloud: Boolean = true) {
        widthDp.value = width
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                BeyGramTheme {
                    Box(Modifier.width(widthDp.value.dp)) {
                        MusicFloatingChromeBar(
                            title = "Music title",
                            scrolledFraction = 0f, showSourceSwitch = true, selectedSource = selected.value,
                            providerLabel = app.getString(R.string.yandex_tab_label),
                            soundCloudLabel = app.getString(R.string.soundcloud_tab_label),
                            showSoundCloud = withSoundCloud,
                            onSelectSource = { selected.value = it },
                            onBack = {}, onSearch = {}, onSettings = {}, onGlass = false,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun threeFullLabelsShareOneTopRowAtPhoneWidth() {
        show(360, 1f)
        val back = compose.onNodeWithContentDescription(app.getString(R.string.common_back)).fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithContentDescription(app.getString(R.string.music_search_action)).fetchSemanticsNode().boundsInRoot
        for ((value, label) in listOf(
            MusicHomeSource.Telegram to R.string.music_source_telegram,
            MusicHomeSource.Provider to R.string.yandex_tab_label,
            MusicHomeSource.SoundCloud to R.string.soundcloud_tab_label,
        )) {
            val tab = source(value).assertIsDisplayed().assert(hasText(app.getString(label)))
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
            assertEquals(back.center.y, tab.center.y, 1f)
            assertTrue(tab.left >= back.right && tab.right <= search.left)
        }
        assertNull(compose.onNodeWithTag("advanced_music_sources").fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange))
        compose.onNodeWithText("Music title").assertDoesNotExist()
        source(MusicHomeSource.SoundCloud).performClick().assertIsSelected()
    }

    @Test
    fun largeTextIsScrollableInTheTopRowAndRevealsTheSelectedProvider() {
        selected.value = MusicHomeSource.SoundCloud
        show(320, 2f)
        val rail = compose.onNodeWithTag("advanced_music_sources")
        val cloud = source(MusicHomeSource.SoundCloud)
        val viewport = rail.fetchSemanticsNode().boundsInRoot
        assertNotNull(rail.fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange))
        val visible = cloud.assertIsSelected().assertIsDisplayed().assert(hasText(app.getString(R.string.soundcloud_tab_label)))
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(visible.left >= viewport.left && visible.right <= viewport.right)
        val back = compose.onNodeWithContentDescription(app.getString(R.string.common_back)).fetchSemanticsNode().boundsInRoot
        assertEquals(back.center.y, visible.center.y, 1f)
        rail.performSemanticsAction(SemanticsActions.ScrollBy) { it(-500f, 0f) }
        source(MusicHomeSource.Telegram).assertIsDisplayed().assertWidthIsAtLeast(48.dp).performClick().assertIsSelected()
    }

    @Test
    fun selectedSoundCloudIsRevealedAgainWhenAnOverflowingRailNarrows() {
        selected.value = MusicHomeSource.SoundCloud
        show(340, 2f)
        val rail = compose.onNodeWithTag("advanced_music_sources")
        val cloud = source(MusicHomeSource.SoundCloud)
        fun scrollBounds() =
            rail.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
        val first = scrollBounds()
        assertTrue(first.maxValue() > 0f)
        assertEquals(first.maxValue(), first.value(), 1f)
        val widthBefore = cloud.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.width
        val extentBefore = first.maxValue()

        compose.runOnIdle { widthDp.value = 320 }
        val narrower = scrollBounds()
        assertTrue(narrower.maxValue() > extentBefore)
        assertEquals(narrower.maxValue(), narrower.value(), 1f)
        assertEquals(widthBefore, cloud.assertIsSelected().assertIsDisplayed().fetchSemanticsNode().boundsInRoot.width, 1f)
    }

    @Test
    fun partiallyClippedNeighborCannotClaimOrInvokeAnActionUntilRevealed() {
        selected.value = MusicHomeSource.SoundCloud
        show(320, 2f)
        val rail = compose.onNodeWithTag("advanced_music_sources")
        val yandex = hasTestTag("advanced_music_source_provider") and hasClickAction()
        compose.onAllNodes(yandex).assertCountEquals(0)
        source(MusicHomeSource.SoundCloud).assertIsDisplayed().assertIsSelected()

        fun revealYandex() {
            // Bring the middle tab into the measured viewport, not just one visible glyph.
            repeat(40) {
                if (compose.onAllNodes(yandex).fetchSemanticsNodes().isNotEmpty()) return
                rail.performSemanticsAction(SemanticsActions.ScrollBy) { it(-4f, 0f) }
            }
            error("Yandex never became completely visible")
        }
        revealYandex()
        val node = compose.onNode(yandex).assertHasClickAction().assertIsDisplayed()
        val tabBounds = node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        val railBounds = rail.fetchSemanticsNode().boundsInRoot
        assertTrue(tabBounds.left >= railBounds.left && tabBounds.right <= railBounds.right)
        val staleClick = requireNotNull(node.fetchSemanticsNode().config[SemanticsActions.OnClick].action)

        rail.performSemanticsAction(SemanticsActions.ScrollBy) { it(500f, 0f) }
        compose.onAllNodes(yandex).assertCountEquals(0)
        compose.runOnIdle {
            staleClick()
            assertEquals(MusicHomeSource.SoundCloud, selected.value)
        }

        revealYandex()
        compose.onNode(yandex).performClick().assertIsSelected()
        assertEquals(MusicHomeSource.Provider, selected.value)
    }

    @Test
    fun originalTwoProviderPillStillShowsItsFullLabelsWithoutTheNewRail() {
        show(360, 1f, withSoundCloud = false)
        compose.onNodeWithText(app.getString(R.string.music_source_telegram)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.yandex_tab_label)).assertIsDisplayed()
        compose.onNodeWithTag("advanced_music_sources").assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.soundcloud_tab_label)).assertDoesNotExist()
    }
}
