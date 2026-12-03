package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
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
import com.beykus.beygram.ui.screens.music.yandex.TextWaveUiState
import com.beykus.beygram.ui.screens.music.yandex.YandexLumenEntryCard
import com.beykus.beygram.ui.screens.music.yandex.YandexTextWaveSheetContent
import com.beykus.beygram.ui.screens.music.yandex.YandexWaveHeroStage
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Lumen composer as the listener sees it: idle, building, a confirmed wave, a rejected prompt, plus the entry card
 * on the Yandex tab. Light/dark and a compact width; the acoustic stage uses a fixed time so captures are stable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w360dp-h900dp-xhdpi", application = Application::class)
class YandexTextWaveUxScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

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

    private fun sheet(
        name: String,
        prompt: String,
        state: TextWaveUiState,
        dark: Boolean = false,
        widthDp: Int = 360,
    ) = capture(name, dark) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.width(widthDp.dp)) {
                YandexTextWaveSheetContent(
                    prompt = prompt,
                    state = state,
                    onPromptChange = {},
                    onCreate = {},
                    onPlay = {},
                    onEdit = {},
                    previewTimeSec = 1.2f,
                )
            }
        }
    }

    @Test
    fun entryCardLight() = capture("yandex_lumen_entry_light") {
        Column(Modifier.fillMaxSize().padding(top = 20.dp)) {
            YandexLumenEntryCard(readyName = null, onOpen = {})
        }
    }

    @Test
    fun heroWithDescribeLight() = capture("yandex_lumen_hero_light") {
        Box(Modifier.fillMaxSize()) {
            YandexWaveHeroStage(
                topInset = 0.dp,
                starting = false,
                active = false,
                playing = false,
                subtitle = "По вашему вкусу",
                onPrimaryAction = {},
                onSettings = {},
                onDescribe = {},
                deterministicTimeSec = 1.2f,
            )
        }
    }

    @Test
    fun entryCardReadyDark() = capture("yandex_lumen_entry_ready_dark", dark = true) {
        Column(Modifier.fillMaxSize().padding(top = 20.dp)) {
            YandexLumenEntryCard(readyName = "Ночной Токио", onOpen = {})
        }
    }

    @Test
    fun composerIdleLight() = sheet("yandex_lumen_idle_light", "", TextWaveUiState.Idle)

    @Test
    fun composerIdleDark() = sheet("yandex_lumen_idle_dark", "", TextWaveUiState.Idle, dark = true)

    @Test
    fun composerReadyLight() = sheet(
        "yandex_lumen_ready_light",
        "Ночной Токио",
        TextWaveUiState.Ready("Ночной Токио", "Ночной Токио", "Моя волна — как я чувствую"),
    )

    @Test
    fun composerLoadingLight() = sheet(
        "yandex_lumen_loading_light",
        "Ночной Токио, дождь и джаз",
        TextWaveUiState.Loading,
    )

    @Test
    fun composerReadyLongName() = sheet(
        "yandex_lumen_ready_long",
        "Очень длинное описание волны",
        TextWaveUiState.Ready(
            "Очень длинное описание волны",
            "Очень длинное описание волны для позднего вечера",
            "Моя волна — как я чувствую",
        ),
    )

    @Test
    fun composerRejectedLight() = sheet(
        "yandex_lumen_rejected_light",
        "Ночной Токио",
        TextWaveUiState.Failed("Ночной Токио", R.string.yandex_text_wave_rejected),
    )

    @Test
    fun composerCompactIdle() = sheet("yandex_lumen_idle_compact", "", TextWaveUiState.Idle, widthDp = 320)
}