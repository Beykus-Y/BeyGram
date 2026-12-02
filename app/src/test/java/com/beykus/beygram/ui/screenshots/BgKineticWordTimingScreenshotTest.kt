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
class BgKineticWordTimingScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun wordTimingAndBackwardSeekRenderFromTheSameCue() {
        val position = mutableLongStateOf(1_650)
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 3_000,
            text = "Stars rise",
            words = listOf(LyricWord(1_000, 1_450, 0, 5), LyricWord(1_600, 2_400, 6, 10)),
        )
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.WordSynced,
            lines = listOf(line, RichLyricLine(4_000, 5_000, "Новый свет")),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.LrcLib, "LRCLIB"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            "editorial-6",
                            document,
                            position,
                            LyricsTextSize.Normal,
                            motion = KineticMotionOptions(style = LyricsMotionStyle.Smooth),
                        )
                    }
                }
            }
        }
        waitForCanvas()
        compose.onNodeWithText(line.text).assertExists()
        compose.runOnIdle { position.longValue = 4_000 }
        compose.onNodeWithText(line.text).assertDoesNotExist()
        compose.runOnIdle { position.longValue = 4_500 }
        compose.onNodeWithText("Новый свет").assertExists()
        compose.runOnIdle { position.longValue = 1_300 }
        waitForCanvas()
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_word_outline.png")
        compose.runOnIdle { position.longValue = 1_800 }
        waitForCanvas()
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_word_timing.png")
    }

    private fun waitForCanvas() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }
}





