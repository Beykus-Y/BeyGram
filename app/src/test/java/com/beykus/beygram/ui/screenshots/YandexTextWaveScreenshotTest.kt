package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.music.yandex.TextWaveSection
import com.beykus.beygram.ui.screens.music.yandex.TextWaveUiState
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Goldens of the «Волна по описанию» section in its three states: empty, a confirmed wave waiting for «Слушать», and
 * a rejected prompt with «Повторить». Only the section is rendered; the sheet around it is the shared bottom sheet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w360dp-h780dp-xhdpi", application = Application::class)
class YandexTextWaveScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun capture(name: String, prompt: String, state: TextWaveUiState) {
        compose.setContent {
            val design = designFor(DesignStyle.Default, GlassQuality.Balanced, NavigationPlacement.Pinned)
            BeyGramTheme(darkTheme = false, design = design) {
                val palette = beyGramPalette()
                Column(Modifier.fillMaxSize().background(palette.screen).padding(20.dp)) {
                    TextWaveSection(
                        prompt = prompt,
                        onPromptChange = {},
                        state = state,
                        onCreate = {},
                        onPlay = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun empty() = capture("yandex_text_wave_idle", "", TextWaveUiState.Idle)

    @Test
    fun ready() = capture(
        "yandex_text_wave_ready",
        "Ночной Токио",
        TextWaveUiState.Ready("Ночной Токио", "Ночной Токио", "Моя волна — как я чувствую"),
    )

    @Test
    fun rejected() = capture(
        "yandex_text_wave_rejected",
        "Ночной Токио",
        TextWaveUiState.Failed("Ночной Токио", R.string.yandex_text_wave_rejected),
    )
}