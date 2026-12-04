package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.playback.KaraokeVocalSwitchContent
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The karaoke mode switch as it appears in the player and the lyrics header: vocals, instrumental, loading, error. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w360dp-h780dp-xhdpi", application = Application::class)
class KaraokeUxScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun capture(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val design = designFor(DesignStyle.Default, GlassQuality.Balanced, NavigationPlacement.Pinned)
            BeyGramTheme(darkTheme = dark, design = design) {
                Box(Modifier.fillMaxSize().background(beyGramPalette().screen), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.padding(top = 40.dp)) { content() }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun vocalsSelected() = capture("karaoke_switch_vocals") {
        KaraokeVocalSwitchContent(
            enabled = false,
            loading = false,
            unavailable = false,
            compact = false,
            onSelectVocals = {},
            onSelectInstrumental = {},
        )
    }

    @Test
    fun instrumentalSelected() = capture("karaoke_switch_instrumental") {
        KaraokeVocalSwitchContent(
            enabled = true,
            loading = false,
            unavailable = false,
            compact = false,
            onSelectVocals = {},
            onSelectInstrumental = {},
        )
    }

    @Test
    fun loading() = capture("karaoke_switch_loading") {
        KaraokeVocalSwitchContent(
            enabled = false,
            loading = true,
            unavailable = false,
            compact = false,
            onSelectVocals = {},
            onSelectInstrumental = {},
        )
    }

    @Test
    fun unavailableDark() = capture("karaoke_switch_unavailable_dark", dark = true) {
        KaraokeVocalSwitchContent(
            enabled = false,
            loading = false,
            unavailable = true,
            compact = false,
            onSelectVocals = {},
            onSelectInstrumental = {},
        )
    }

    @Test
    fun compactInstrumental() = capture("karaoke_switch_compact") {
        KaraokeVocalSwitchContent(
            enabled = true,
            loading = false,
            unavailable = false,
            compact = true,
            onSelectVocals = {},
            onSelectInstrumental = {},
        )
    }
}