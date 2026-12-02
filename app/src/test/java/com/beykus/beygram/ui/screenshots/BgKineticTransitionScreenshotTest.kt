package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
class BgKineticTransitionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aLineChangeShowsBothScenesDuringTheMontage() {
        val position = mutableLongStateOf(1_500)
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(
                RichLyricLine(1_000, 3_000, "Первый кадр"),
                RichLyricLine(3_600, 8_000, "Второй кадр"),
            ),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            "transition-golden",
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
        waitForCanvas()
        compose.runOnIdle { position.longValue = 3_400 }
        waitForCanvas()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Первый кадр").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_gap_hold.png")
        compose.runOnIdle { position.longValue = 3_620 }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Второй кадр").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_transition_start.png")
        compose.runOnIdle { position.longValue = 3_720 }
        waitForCanvas()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Второй кадр").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_transition.png")
        compose.runOnIdle { position.longValue = 3_960 }
        waitForCanvas()
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_transition_end.png")
    }

    @Test
    fun aLongPauseFadesOutAndDoesNotReplayTheOldPhrase() {
        val position = mutableLongStateOf(1_500)
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(
                RichLyricLine(1_000, 3_000, "Первый кадр"),
                RichLyricLine(7_000, 10_000, "Второй кадр"),
            ),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            "gap-golden",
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
        waitForCanvas()
        compose.runOnIdle { position.longValue = 5_000 }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Первый кадр").fetchSemanticsNodes().isEmpty()
        }
        compose.runOnIdle { position.longValue = 7_200 }
        waitForCanvas()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Второй кадр").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Первый кадр").fetchSemanticsNodes().isEmpty()
        }
    }

    private fun waitForCanvas() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }
}