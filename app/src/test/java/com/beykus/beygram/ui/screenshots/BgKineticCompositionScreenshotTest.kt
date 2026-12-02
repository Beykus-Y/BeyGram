package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.ui.screens.playback.BgKineticStage
import com.beykus.beygram.ui.screens.playback.KineticMotionOptions
import com.beykus.beygram.ui.screens.playback.LyricsMotionStyle
import com.beykus.beygram.ui.screens.playback.LyricsTextSize
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
class BgKineticCompositionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editorialLeadWordShowsItsSupportingBlock() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 5_000,
            text = "Hold the night close",
            words = listOf(
                LyricWord(1_000, 1_800, 0, 4),
                LyricWord(1_900, 2_600, 5, 8),
                LyricWord(2_700, 3_500, 9, 14),
                LyricWord(3_600, 4_500, 15, 20),
            ),
        )
        showDocument(line, "editorial-6")
        compose.runOnIdle { position.longValue = 2_200 }
        waitForLine(line.text)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_editorial.png")
    }

    @Test
    fun ribbonKeepsAWholePhraseOnOneHorizontalLine() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 2_200,
            text = "Go far up",
            words = listOf(
                LyricWord(1_000, 1_300, 0, 2),
                LyricWord(1_400, 1_700, 3, 6),
                LyricWord(1_800, 2_200, 7, 9),
            ),
        )
        showDocument(line, "ribbonx-2")
        compose.runOnIdle { position.longValue = 1_600 }
        waitForLine(line.text)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_ribbon.png")
    }

    @Test
    fun ransomMixesFacesSizesAndTilts() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 4_200,
            text = "Loud strange little fire",
            words = listOf(
                LyricWord(1_000, 1_500, 0, 4),
                LyricWord(1_600, 2_200, 5, 12),
                LyricWord(2_300, 2_800, 13, 19),
                LyricWord(2_900, 3_500, 20, 24),
            ),
        )
        showDocument(line, "ransom-0")
        compose.runOnIdle { position.longValue = 2_500 }
        waitForLine(line.text)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_ransom.png")
    }

    @Test
    fun ransomCyrillicFallsBackFromCursiveToAReadableSerif() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 3_600,
            text = "Гром странный огонь",
            words = listOf(
                LyricWord(1_000, 1_600, 0, 4),
                LyricWord(1_700, 2_600, 5, 13),
                LyricWord(2_700, 3_400, 14, 19),
            ),
        )
        showDocument(line, "ransom-0")
        compose.runOnIdle { position.longValue = 2_200 }
        waitForLine(line.text)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_ransom_cyrillic.png")
    }

    @Test
    fun tiltedRowsShowAVisibleEditorialSlant() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 4_000,
            text = "Turn the whole sky",
            words = listOf(
                LyricWord(1_000, 1_300, 0, 4),
                LyricWord(1_400, 1_700, 5, 8),
                LyricWord(1_800, 2_300, 9, 14),
                LyricWord(2_400, 3_000, 15, 18),
            ),
        )
        showDocument(line, "tiltx-4")
        compose.runOnIdle { position.longValue = 2_200 }
        waitForLine(line.text)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_tilted.png")
    }

    private fun showDocument(line: RichLyricLine, trackKey: String) {
        position.longValue = 1_050
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.WordSynced,
            lines = listOf(line),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            trackKey,
                            document,
                            position,
                            LyricsTextSize.Normal,
                            motion = KineticMotionOptions(
                                style = LyricsMotionStyle.Smooth,
                                followCamera = true,
                            ),
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForLine(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).assertExists()
    }

    private val position = mutableLongStateOf(1_050)
}

