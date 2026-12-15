package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
class BgKineticLongLineScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aLongLineEntranceAndDriftAreCaptured() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 9_000,
            text = "Длинная строка остаётся на кинетической сцене и плавно движется вместе с музыкой",
        )
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(line),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        val position = mutableLongStateOf(1_000)
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            "long-line-golden",
                            document,
                            position,
                            LyricsTextSize.Compact,
                            motion = KineticMotionOptions(style = LyricsMotionStyle.Smooth),
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_long_line_start.png")
        compose.runOnIdle { position.longValue = 5_000 }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_long_line_drift.png")
    }
}