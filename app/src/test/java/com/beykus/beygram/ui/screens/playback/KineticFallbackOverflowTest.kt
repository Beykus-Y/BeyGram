package com.beykus.beygram.ui.screens.playback

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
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
class KineticFallbackOverflowTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun overflowingRtlPhraseIsScrollableAboveAttributionAndSeekResetsItsScroll() {
        val first = List(48) { "שלום עולם" }.joinToString(" ")
        val second = List(48) { "לילה טוב" }.joinToString(" ")
        val source = "Fixture"
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(RichLyricLine(1_000, 4_000, first), RichLyricLine(5_000, 8_000, second)),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, source),
        )
        val position = mutableLongStateOf(1_500)
        compose.setContent {
            BeyGramTheme {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    Box(Modifier.size(width = 220.dp, height = 220.dp)) {
                        BgKineticStage(
                            trackKey = "oversized-rtl",
                            document = document,
                            position = position,
                            textSize = LyricsTextSize.Large,
                            motion = KineticMotionOptions(reducedMotion = true),
                        )
                    }
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val attribution = compose.onNodeWithText(context.getString(R.string.lyrics_source_attribution, source))
        val viewport = compose.onNodeWithTag("bg-kinetic-fallback-viewport")
        val firstLine = compose.onNodeWithText(first)
        fun scrollRange(text: String) = compose.onNodeWithText(text).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(scrollRange(first).maxValue() > 0f)
        val viewportBottom = viewport.getUnclippedBoundsInRoot().bottom
        val attributionTop = attribution.getUnclippedBoundsInRoot().top
        assertTrue("Scroll region bottom $viewportBottom must not overlap attribution at $attributionTop",
            viewportBottom <= attributionTop)

        firstLine.performTouchInput { swipeUp() }
        compose.runOnIdle { /* wait for input and scrolling to settle */ }
        assertTrue(scrollRange(first).value() > 0f)

        compose.runOnIdle { position.longValue = 5_500 }
        firstLine.assertDoesNotExist()
        val secondRange = scrollRange(second)
        assertTrue(secondRange.maxValue() > 0f)
        assertEquals(0f, secondRange.value(), 0f)

        compose.runOnIdle { position.longValue = 1_500 }
        assertEquals(0f, scrollRange(first).value(), 0f)
    }
}
