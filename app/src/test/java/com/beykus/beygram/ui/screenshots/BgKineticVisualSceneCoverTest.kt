package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
class BgKineticVisualSceneCoverTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun matchingArtworkAppearsOnlyInTheRealLongGapOn320DpViewport() {
        val position = mutableLongStateOf(1_200)
        val enabled = mutableStateOf(true)
        val artworkIdentity = mutableStateOf(TRACK_KEY)
        show(compose, position, enabled, artworkIdentity)

        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
        position.longValue = PAUSE_POSITION_MS

        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(COVER_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
        val cover = compose.onNodeWithTag(COVER_TAG).fetchSemanticsNode().boundsInRoot
        val coverWidthDp = with(compose.density) { cover.width.toDp() }
        assertTrue("cover should render at its bounded 112dp size", coverWidthDp == 112.dp)
        assertTrue("cover must fit inside the 320dp viewport", cover.right <= with(compose.density) { 320.dp.toPx() })
        compose.onNodeWithTag("bg-kinetic-canvas").assertDoesNotExist()
    }

    @Test
    fun toggleOffOrStaleTrackIdentityNeverShowsTheCachedImage() {
        val position = mutableLongStateOf(1_200)
        val enabled = mutableStateOf(false)
        val artworkIdentity = mutableStateOf(TRACK_KEY)
        show(compose, position, enabled, artworkIdentity)

        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("bg-kinetic-canvas")).fetchSemanticsNodes().isNotEmpty()
        }
        position.longValue = PAUSE_POSITION_MS
        compose.onNodeWithTag(COVER_TAG).assertDoesNotExist()
        enabled.value = true
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(COVER_TAG)).fetchSemanticsNodes().isNotEmpty() }
        artworkIdentity.value = "old-track"
        compose.onNodeWithTag(COVER_TAG).assertDoesNotExist()
    }

    private fun show(
        rule: ComposeContentTestRule,
        position: androidx.compose.runtime.MutableLongState,
        enabled: androidx.compose.runtime.MutableState<Boolean>,
        artworkIdentity: androidx.compose.runtime.MutableState<String>,
    ) {
        rule.setContent {
            BeyGramTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        BgKineticStage(
                            trackKey = TRACK_KEY,
                            document = longPauseDocument(),
                            position = position,
                            textSize = LyricsTextSize.Normal,
                            // Calm uses a snap so this bounded render check is deterministic.
                            motion = KineticMotionOptions(style = LyricsMotionStyle.Calm),
                            visualSceneCoverEnabled = enabled.value,
                            artworkBitmap = fixtureArtwork(),
                            artworkIdentity = artworkIdentity.value,
                        )
                    }
                }
            }
        }
    }

    private fun longPauseDocument() = LyricsDocument(
        syncMode = LyricsSyncMode.LineSynced,
        lines = listOf(
            RichLyricLine(1_000, 1_500, "A line before the pause"),
            RichLyricLine(6_000, 6_800, "A line after the pause"),
        ),
        plainText = null,
        attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
    )

    private fun fixtureArtwork() = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.rgb(92, 54, 143))
    }

    private companion object {
        const val TRACK_KEY = "visual-scene-fixture-track"
        const val COVER_TAG = "bg-kinetic-visual-scene-cover"
        const val PAUSE_POSITION_MS = 2_500L
    }
}
