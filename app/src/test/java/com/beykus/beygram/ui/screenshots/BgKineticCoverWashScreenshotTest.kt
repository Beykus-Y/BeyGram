package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
class BgKineticCoverWashScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun theCurrentTracksCoverWashesTheScene() {
        show("cover-wash", ambient = Color(0xFF3B5BDB), ambientTrackKey = "cover-wash")
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_cover_wash.png")
    }

    @Test
    fun anotherTracksCoverLeavesTheThemeSurface() {
        // The same track key as the wash golden, so the composition differs only by the rejected ambience.
        show("cover-wash", ambient = Color(0xFF3B5BDB), ambientTrackKey = "previous-track")
        compose.onRoot().captureRoboImage("src/test/screenshots/bg_kinetic_cover_theme.png")
    }

    private fun show(trackKey: String, ambient: Color, ambientTrackKey: String) {
        val position = mutableLongStateOf(1_500)
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(RichLyricLine(1_000, 4_000, "Hold the night")),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
        )
        compose.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            trackKey = trackKey,
                            document = document,
                            position = position,
                            textSize = LyricsTextSize.Normal,
                            // Calm snaps the wash instead of fading, so the golden is deterministic.
                            motion = KineticMotionOptions(style = LyricsMotionStyle.Calm),
                            ambientAccent = ambient,
                            ambientTrackKey = ambientTrackKey,
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Hold the night").assertExists()
    }
}
