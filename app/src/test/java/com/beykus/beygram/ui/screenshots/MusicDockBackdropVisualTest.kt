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
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.navigation.MainTab
import com.beykus.beygram.navigation.TabVisibility
import com.beykus.beygram.ui.components.MainTabDockTag
import com.beykus.beygram.ui.components.MainTabsScaffold
import com.beykus.beygram.ui.components.MusicRootTabsScaffold
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.music.MusicHomeSource
import com.beykus.beygram.ui.screens.music.MyMusicShell
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** The dock must sample the root Music/Chats viewport rather than an empty strip or dark fallback. */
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
                val content: @Composable () -> Unit = {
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
                if (selected == MainTab.Music) {
                    // This is the same production root wrapper, including under-dock and player routing.
                    MusicRootTabsScaffold(
                        key = "synthetic-root-visual",
                        visibility = TabVisibility(musicVisible = true),
                        onSelect = { selected = it },
                        stateHolder = stateHolder,
                        content = content,
                    )
                } else {
                    MainTabsScaffold(
                        key = "synthetic-root-visual",
                        selected = selected,
                        visibility = TabVisibility(musicVisible = true),
                        onSelect = { selected = it },
                        stateHolder = stateHolder,
                        contentUnderDock = true,
                        player = { _, _ -> if (hasPlayer) SyntheticMiniPlayer() },
                        content = content,
                    )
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
            val first = captureDock("${rootTab.name.lowercase()}-${if (miniPlayerActive) "player" else "idle"}-teal")
            if (miniPlayerActive) {
                assertMiniPlayerClearsDockOnce()
            } else {
                // Inactive Music has no bottomBar for MusicGlassScaffold to inset; Chats has no root player slot.
                compose.onNodeWithTag(SyntheticMiniPlayerTag).assertDoesNotExist()
            }
            compose.runOnIdle { backdropColor.value = alternateColor }
            compose.waitForIdle()
            val second = captureDock("${rootTab.name.lowercase()}-${if (miniPlayerActive) "player" else "idle"}-magenta")
            assertTrue(
                "${rootTab.name} with mini-player=$miniPlayerActive: dock pixels should change with the backdrop",
                meanColorDistance(first, second) > 0.035f,
            )
        }
    }

    @Composable
    private fun SyntheticMiniPlayer() {
        Box(
            Modifier.fillMaxWidth().height(52.dp).background(Color(0xFF6573B8))
                .testTag(SyntheticMiniPlayerTag)
        )
    }

    /** Capture the root Compose view and crop only the dock's rendered pixels. */
    private fun captureDock(reviewName: String): DockCapture {
        val rootImage = compose.onRoot().captureToImage()
        val pixels = rootImage.toPixelMap()
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val dockBounds = compose.onNodeWithTag(MainTabDockTag).fetchSemanticsNode().boundsInRoot
        val scaleX = pixels.width / rootBounds.width
        val scaleY = pixels.height / rootBounds.height
        val left = floor((dockBounds.left - rootBounds.left) * scaleX).toInt().coerceIn(0, pixels.width - 1)
        val top = floor((dockBounds.top - rootBounds.top) * scaleY).toInt().coerceIn(0, pixels.height - 1)
        val right = ceil((dockBounds.right - rootBounds.left) * scaleX).toInt().coerceIn(left + 1, pixels.width)
        val bottom = ceil((dockBounds.bottom - rootBounds.top) * scaleY).toInt().coerceIn(top + 1, pixels.height)
        saveDockCapture(reviewName, pixels, left, top, right, bottom)
        return DockCapture(pixels, left, top, right, bottom)
    }

    private fun meanColorDistance(first: DockCapture, second: DockCapture): Float {
        assertTrue(
            "dock captures have the same bounds",
            first.left == second.left && first.top == second.top &&
                first.right == second.right && first.bottom == second.bottom,
        )
        var total = 0f
        for (y in first.top + 2 until first.bottom - 2) {
            for (x in first.left + 2 until first.right - 2) {
                val a = first.pixels[x, y]
                val b = second.pixels[x, y]
                total += abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
            }
        }
        val width = first.right - first.left
        val height = first.bottom - first.top
        return total / ((width - 4) * (height - 4) * 3)
    }

    private fun assertMiniPlayerClearsDockOnce() {
        val player = compose.onNodeWithTag(SyntheticMiniPlayerTag).fetchSemanticsNode().boundsInRoot
        val dock = compose.onNodeWithTag(MainTabDockTag).fetchSemanticsNode().boundsInRoot
        val gap = dock.top - player.bottom
        val expected = with(compose.density) { 8.dp.toPx() }
        assertTrue(
            "MusicGlassScaffold/root player should apply shared dock clearance once: gap=$gap px",
            abs(gap - expected) <= 1f,
        )
    }

    private fun saveDockCapture(name: String, pixels: PixelMap, left: Int, top: Int, right: Int, bottom: Int) {
        val image = BufferedImage(right - left, bottom - top, BufferedImage.TYPE_INT_ARGB)
        for (y in top until bottom) {
            for (x in left until right) image.setRGB(x - left, y - top, pixels[x, y].toArgb())
        }
        val file = File("build/outputs/roborazzi/review/music-dock-backdrop-$name.png")
        file.parentFile?.mkdirs()
        check(ImageIO.write(image, "png", file)) { "PNG writer unavailable for dock review capture" }
    }

    private data class DockCapture(
        val pixels: PixelMap,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    )

    private companion object {
        const val SyntheticMiniPlayerTag = "synthetic-root-mini-player"
    }
}
