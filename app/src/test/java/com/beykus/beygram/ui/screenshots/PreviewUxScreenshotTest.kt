package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.music.PreviewNowBarContent
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The visible preview affordances: the headphones badge on a catalog row and the «Фрагмент» strip above the player. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w360dp-h780dp-xhdpi", application = Application::class)
class PreviewUxScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val track = ProviderTrack(
        trackId = "preview-1",
        title = "Ночной Токио",
        artists = listOf("Suisoh", "Shabo"),
        albumTitle = "City Lights",
        durationMs = 213_000,
        coverUrl = null,
        isAvailable = true,
        specialAudio = setOf(ProviderSpecialAudio.SMART_PREVIEW),
    )

    private fun capture(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val design = designFor(DesignStyle.Default, GlassQuality.Balanced, NavigationPlacement.Pinned)
            BeyGramTheme(darkTheme = dark, design = design) {
                Box(Modifier.fillMaxSize().background(beyGramPalette().screen)) { content() }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun nowBarPlaying() = capture("preview_now_bar") {
        Column(Modifier.padding(top = 300.dp)) {
            PreviewNowBarContent(
                track = track,
                positionMs = 8_400,
                durationMs = 16_900,
                loading = false,
                onStop = {},
                onFull = {},
            )
        }
    }

    @Test
    fun nowBarLoadingDark() = capture("preview_now_bar_loading_dark", dark = true) {
        Column(Modifier.padding(top = 300.dp)) {
            PreviewNowBarContent(
                track = track,
                positionMs = 0,
                durationMs = 0,
                loading = true,
                onStop = {},
                onFull = null,
            )
        }
    }

    @Test
    fun nowBarLongTitle() = capture("preview_now_bar_long") {
        Column(Modifier.padding(top = 300.dp)) {
            PreviewNowBarContent(
                track = track.copy(
                    title = "Очень длинное название трека, которое не помещается в одну строку",
                    artists = listOf("Очень длинное имя исполнителя и ещё один"),
                ),
                positionMs = 1_200,
                durationMs = 13_700,
                loading = false,
                onStop = {},
                onFull = {},
            )
        }
    }

    @Test
    fun catalogRowBadge() = capture("preview_catalog_row") {
        Column(Modifier.padding(top = 40.dp)) {
            ProviderTrackRow(track = track, onClick = {})
            ProviderTrackRow(track = track.copy(trackId = "preview-2", title = "Without preview", specialAudio = emptySet()), onClick = {})
        }
    }
}