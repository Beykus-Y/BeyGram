package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
class BgKineticTransitionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aLineChangeShowsBothScenesDuringTheMontage() {
        // Keep the screenshot phases tied to explicit playback positions. Auto-advancing while
        // waitUntil polls can otherwise move the Compose transition clock past the intended frame.
        compose.mainClock.autoAdvance = false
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
        waitForCanvasText("Первый кадр")
        // Advance in controlled frames instead of jumping over the asynchronous next-scene
        // prewarm. A large position jump can cancel that producer before the montage is ready.
        advancePlaybackTo(position, 3_100)
        waitForCanvasText("Первый кадр")
        assertCanvasText("Первый кадр")
        compose.onAllNodesWithText("Второй кадр").assertDoesNotExist()
        capture("bg_kinetic_gap_hold.png")
        advancePlaybackTo(position, 3_300)
        waitForCanvasText("Второй кадр")
        assertCanvasText("Второй кадр")
        // The unchanged start golden checks that the previous phrase is still drawn alongside
        // this current-line semantic during the montage's first frame.
        capture("bg_kinetic_transition_start.png")
        advancePlaybackTo(position, 3_420)
        assertCanvasText("Второй кадр")
        capture("bg_kinetic_transition.png")
        advancePlaybackTo(position, 3_580)
        assertCanvasText("Второй кадр")
        capture("bg_kinetic_transition_end.png")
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

    @Test
    fun aSharedWordTravelsFromThePreviousLine() {
        val position = mutableLongStateOf(1_500)
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.WordSynced,
            lines = listOf(
                RichLyricLine(
                    1_000,
                    3_000,
                    "Hold the light",
                    words = listOf(
                        LyricWord(1_000, 1_600, 0, 4),
                        LyricWord(1_700, 2_200, 5, 8),
                        LyricWord(2_300, 2_900, 9, 14),
                    ),
                ),
                RichLyricLine(
                    3_400,
                    7_000,
                    "Hold the night sky",
                    words = listOf(
                        LyricWord(3_400, 3_900, 0, 4),
                        LyricWord(4_000, 4_400, 5, 8),
                        LyricWord(4_500, 5_200, 9, 14),
                        LyricWord(5_300, 6_000, 15, 18),
                    ),
                ),
            ),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            "carry-golden",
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
        compose.runOnIdle { position.longValue = 3_220 }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Hold the night sky").fetchSemanticsNodes().isNotEmpty()
        }
        capture("bg_kinetic_carry.png")
    }

    private fun waitForCanvas() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForCanvasText(expected: String) {
        repeat(MAX_CONTROLLED_FRAMES) {
            if (compose.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()) return
            compose.mainClock.advanceTimeByFrame()
        }
        error("BG Kinetic canvas did not expose expected line: $expected")
    }

    private fun assertCanvasText(expected: String) {
        compose.onNodeWithTag("bg-kinetic-canvas").assertTextEquals(expected)
    }

    private fun advancePlaybackTo(position: androidx.compose.runtime.MutableLongState, targetMs: Long) {
        var currentMs = position.longValue
        require(targetMs >= currentMs)
        while (currentMs < targetMs) {
            val nextMs = (currentMs + CONTROLLED_FRAME_MS).coerceAtMost(targetMs)
            compose.runOnUiThread { position.longValue = nextMs }
            compose.mainClock.advanceTimeByFrame()
            currentMs = nextMs
        }
    }

    // A 3D-transformed glyph can be anti-aliased differently depending on which glyphs the
    // screenshot run rasterized before it (the record job runs only the screenshot package while
    // the release job runs the whole unit suite). The grid is 0.5% of the 640x1280 frame, far
    // below one phrase and well above the 0.2% edge-only difference these moving frames produce.
    private fun capture(file: String) {
        compose.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/$file",
            roborazziOptions = SEQUENCE_SCREENSHOT_OPTIONS,
        )
    }

    private companion object {
        const val CONTROLLED_FRAME_MS = 16L
        const val MAX_CONTROLLED_FRAMES = 300

        val SEQUENCE_SCREENSHOT_OPTIONS = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f),
        )
    }
}
