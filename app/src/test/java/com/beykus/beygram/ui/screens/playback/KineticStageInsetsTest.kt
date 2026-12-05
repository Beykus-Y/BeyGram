package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Separating the wash from the text layer must not move the lyric canvas: the 24/28 dp insets, the canvas size and the
 * camera viewport stay exactly as before.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
class KineticStageInsetsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun theLyricCanvasKeepsItsPaddedBounds() {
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
                            trackKey = "track",
                            document = document,
                            position = position,
                            textSize = LyricsTextSize.Normal,
                            motion = KineticMotionOptions(style = LyricsMotionStyle.Calm),
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }

        val canvas = compose.onNodeWithTag("bg-kinetic-canvas").getUnclippedBoundsInRoot()
        assertEquals("left inset", 24f, canvas.left.value, 0.5f)
        assertEquals("top inset", 28f, canvas.top.value, 0.5f)
        assertEquals("canvas width", 272f, (canvas.right - canvas.left).value, 0.5f)
        assertEquals("camera viewport height", 556f, (canvas.bottom - canvas.top).value, 0.5f)
    }
}
