package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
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
class BgKineticAdaptiveTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aLongLineOnlyLyricKeepsTheAnimatedCanvas() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 9_000,
            text = "Это очень длинная строка текста песни, которая должна остаться на кинетической сцене " +
                "и не превращаться в статичный текст на узком экране телефона",
        )
        render(line, LyricsTextSize.Compact)
        compose.waitForCanvas()
    }

    @Test
    fun aLineWithTooManyWordSegmentsUsesTheWholeLineAnimation() {
        val text = "one two three four five six seven eight nine ten eleven twelve thirteen"
        val words = mutableListOf<LyricWord>()
        var cursor = 0
        for (token in text.split(' ')) {
            words += LyricWord(cursor * 100L, cursor * 100L + 90L, cursor, cursor + token.length)
            cursor += token.length + 1
        }
        val line = RichLyricLine(1_000, 9_000, text, words = words)
        render(line, LyricsTextSize.Large)
        compose.waitForCanvas()
    }

    @Test
    fun aVeryNarrowViewportStillGetsAnAnimatedWholeLine() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 9_000,
            text = "Длинная строка на очень узком экране должна быть перенесена и анимирована целиком",
        )
        render(line, LyricsTextSize.Normal, width = 200.dp)
        compose.waitForCanvas()
    }

    @Test
    fun aLongLineEntranceAndDriftAreCaptured() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 9_000,
            text = "Длинная строка остаётся на кинетической сцене и плавно движется вместе с музыкой",
        )
        val position = render(
            line,
            LyricsTextSize.Compact,
            motion = KineticMotionOptions(style = LyricsMotionStyle.Smooth),
        )
        compose.waitForCanvas()
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_long_line_start.png")
        compose.runOnIdle { position.longValue = 5_000 }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_long_line_drift.png")
    }

    private fun render(
        line: RichLyricLine,
        size: LyricsTextSize,
        width: androidx.compose.ui.unit.Dp? = null,
        motion: KineticMotionOptions = KineticMotionOptions(),
    ): MutableLongState {
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(line),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        val position = mutableLongStateOf(1_000)
        compose.setContent {
            BeyGramTheme {
                Surface {
                    Box(Modifier.fillMaxHeight().let { if (width != null) it.width(width) else it }) {
                        BgKineticStage("long-line", document, position, size, motion = motion)
                    }
                }
            }
        }
        return position
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.waitForCanvas() {
        waitUntil(10_000) {
            onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }
}