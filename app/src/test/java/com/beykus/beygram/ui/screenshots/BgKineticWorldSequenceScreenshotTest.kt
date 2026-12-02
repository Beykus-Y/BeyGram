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
import com.github.takahirom.roborazzi.RoborazziOptions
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
class BgKineticWorldSequenceScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cameraTravelsBetweenThreePhrases() {
        val position = mutableLongStateOf(2_000)
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(
                RichLyricLine(1_000, 3_000, "Первый кадр"),
                RichLyricLine(3_600, 6_000, "Второй кадр"),
                RichLyricLine(6_600, 9_600, "Третий кадр"),
            ),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            "world-sequence",
                            document,
                            position,
                            LyricsTextSize.Normal,
                            motion = KineticMotionOptions(
                                style = LyricsMotionStyle.Smooth,
                                followCamera = true,
                                reactToMusic = true,
                            ),
                        )
                    }
                }
            }
        }
        waitForCanvas()
        capture(position, 2_000, "bg_kinetic_world_1.png")
        capture(position, 3_300, "bg_kinetic_world_2.png")
        capture(position, 3_800, "bg_kinetic_world_3.png")
        capture(position, 6_400, "bg_kinetic_world_4.png")
        capture(position, 7_000, "bg_kinetic_world_5.png")
    }

    private fun capture(position: androidx.compose.runtime.MutableLongState, at: Long, file: String) {
        compose.runOnIdle { position.longValue = at }
        waitForCanvas()
        // Compose rasterizes the 3D-transformed phrase through its own glyph cache; a full-suite
        // run and a screenshot-only record run can anti-alias the same moving frame differently.
        // 0.5% of the frame is far below a whole phrase and above that edge-only difference.
        compose.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/$file",
            roborazziOptions = SEQUENCE_SCREENSHOT_OPTIONS,
        )
    }

    private fun waitForCanvas() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        val SEQUENCE_SCREENSHOT_OPTIONS = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f),
        )
    }
}