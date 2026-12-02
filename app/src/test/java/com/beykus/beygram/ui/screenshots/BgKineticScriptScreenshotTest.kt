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
class BgKineticScriptScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cjkCuesStayReadableInANarrowViewport() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 3_000,
            text = "夜に駆ける",
            words = listOf(
                LyricWord(1_000, 1_200, 0, 1),
                LyricWord(1_200, 1_400, 1, 2),
                LyricWord(1_400, 1_700, 2, 3),
                LyricWord(1_700, 2_000, 3, 5),
            ),
        )
        showDocument(line, "cjk-narrow", positionMs = 1_600)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_cjk_narrow.png")
    }

    @Test
    fun rtlPhraseKeepsItsFullRun() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 3_000,
            text = "שלום עולם",
            words = listOf(
                LyricWord(1_000, 1_400, 0, 4),
                LyricWord(1_500, 2_000, 5, 9),
            ),
        )
        showDocument(line, "rtl-golden", positionMs = 1_500)
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_rtl_narrow.png")
    }

    private fun showDocument(line: RichLyricLine, trackKey: String, positionMs: Long) {
        val position = mutableLongStateOf(positionMs)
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
                        BgKineticStage(trackKey, document, position, LyricsTextSize.Normal)
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(line.text).assertExists()
    }
}