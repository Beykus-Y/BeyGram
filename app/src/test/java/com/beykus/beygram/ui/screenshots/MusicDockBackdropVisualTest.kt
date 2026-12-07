package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.ui.components.MainTabDockTag
import com.beykus.beygram.ui.components.MainTabsScaffold
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.music.MusicHomeSource
import com.beykus.beygram.ui.screens.music.MyMusicShell
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dock must sample the root Music/Chats viewport, not substitute a dark tint over an empty reserved slot. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class MusicDockBackdropVisualTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun dockMaterialSamplesMusicAndChatsWithMiniPlayerOnOrOff() {
        val tab = mutableStateOf(MainTab.Music)
        val activePlayer = mutableStateOf(true)
        val backdropColor = mutableStateOf(Color(0xFF00E6C8))
        val alternateColor = Color(0xFFE900D7)
        val design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Floating)

        compose.setContent {
            var selected by tab
            var hasPlayer by activePlayer
            var sourceColor by backdropColor
            BeyGramTheme(darkTheme = true, design = design) {
                val stateHolder = rememberSaveableStateHolder()
                MainTabsScaffold(
                    key = "synthetic-root-visual",
                    selected = selected,
                    visibility = TabVisibility(musicVisible = true),
                    onSelect = { selected = it },
                    stateHolder = stateHolder,
                    contentUnderDock = true,
                    player = { _, _ ->
                        if (selected == MainTab.Chats && hasPlayer) SyntheticMiniPlayer()
                    },
                ) {
                    when (selected) {
                        MainTab.Music -> MyMusicShell(
                            showSourceSwitch = false,
                            selectedSource = MusicHomeSource.Telegram,
                            providerLabel = "",
                            onSelectSource = {},
                            onBack = {},
                            onSearch = {},
                            onSettings = {},
                            bottomBar = if (hasPlayer) ({ SyntheticMiniPlayer() }) else null,
                        ) { _, _ ->
                            item {
                                Box(Modifier.fillMaxWidth().height(1200.dp).background(sourceColor))
                            }
                        }
                        MainTab.Chats -> Box(Modifier.fillMaxSize().background(sourceColor))
                        else -> Box(Modifier.fillMaxSize().background(sourceColor))
                    }
                }
            }
        }

        val cases = listOf(
            MainTab.Music to true,
            MainTab.Music to false,
            MainTab.Chats to true,
            MainTab.Chats to false,
        )
        cases.forEach { (rootTab, miniPlayerActive) ->
            compose.runOnIdle {
                tab.value = rootTab
                activePlayer.value = miniPlayerActive
                backdropColor.value = Color(0xFF00E6C8)
            }
            compose.waitForIdle()
            val first = captureDock()
            captureReview("${rootTab.name.lowercase()}-${if (miniPlayerActive) "player" else "idle"}-teal")

            compose.runOnIdle { backdropColor.value = alternateColor }
            compose.waitForIdle()
            val second = captureDock()
            captureReview("${rootTab.name.lowercase()}-${if (miniPlayerActive) "player" else "idle"}-magenta")

            assertTrue(
                "${rootTab.name} with mini-player=$miniPlayerActive: dock pixels should change with the backdrop",
                meanColorDistance(first, second) > 0.035f,
            )
        }
    }

    @Composable
    private fun SyntheticMiniPlayer() {
        Box(Modifier.fillMaxWidth().height(52.dp).background(Color(0xFF6573B8)))
    }

    private fun captureDock() = compose.onNodeWithTag(MainTabDockTag).captureToImage().toPixelMap()

    private fun meanColorDistance(
        first: androidx.compose.ui.graphics.PixelMap,
        second: androidx.compose.ui.graphics.PixelMap,
    ): Float {
        assertTrue(
            "dock captures have the same dimensions",
            first.width == second.width && first.height == second.height,
        )
        var total = 0f
        for (y in 2 until first.height - 2) {
            for (x in 2 until first.width - 2) {
                val a = first[x, y]
                val b = second[x, y]
                total += kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) +
                    kotlin.math.abs(a.blue - b.blue)
            }
        }
        return total / ((first.width - 4) * (first.height - 4) * 3)
    }

    private fun captureReview(name: String) {
        if (
            java.lang.Boolean.getBoolean("roborazzi.test.record") ||
            java.lang.Boolean.getBoolean("roborazzi.test.compare")
        ) {
            compose.onNodeWithTag(MainTabDockTag).captureRoboImage(
                "build/outputs/roborazzi/review/music-dock-backdrop-$name.png"
            )
        }
    }
}
