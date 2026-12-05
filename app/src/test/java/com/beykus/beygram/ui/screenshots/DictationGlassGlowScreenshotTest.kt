package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.motion.LocalMotionSettings
import com.beykus.beygram.ui.motion.MotionPreset
import com.beykus.beygram.ui.motion.MotionSettings
import com.beykus.beygram.ui.screens.chat.DictationLiveSurface
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.FormattingTextField
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Same production composer fixture in light/dark, driven by quiet/loud PCM, pause/finalize, and Motion Off. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class DictationGlassGlowScreenshotTest(private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()

    @Test fun glassContourTracksOnlyTheListeningPcmLevel() {
        val current = mutableStateOf(fixtures.first())
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced),
            ) {
                val palette = com.beykus.beygram.ui.components.beyGramPalette()
                val fixture = current.value
                CompositionLocalProvider(
                    LocalMotionSettings provides if (fixture.motionOff) MotionSettings(preset = MotionPreset.Off) else MotionSettings(),
                    LocalSystemReducedMotion provides fixture.motionOff,
                ) {
                    Box(Modifier.fillMaxSize().background(palette.screen).padding(16.dp)) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                            Spacer(Modifier.weight(1f))
                            FormattingTextField(
                                value = "",
                                entities = emptyList(),
                                onChange = {},
                                onEntitiesChange = {},
                                placeholder = androidx.compose.ui.res.stringResource(R.string.chat_message),
                                locked = false,
                                isError = false,
                                modifier = Modifier.fillMaxWidth(),
                                header = {
                                    DictationLiveSurface(
                                        ui = fixture.state,
                                        onPause = {},
                                        onResume = {},
                                        onCancel = {},
                                        onSendVoice = {},
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        fixtures.forEach { fixture ->
            compose.runOnIdle { current.value = fixture }
            compose.waitForIdle()
            val name = "dictation_glass_${fixture.name}_${if (dark) "dark" else "light"}.png"
            when {
                System.getProperty("roborazzi.test.record") == "true" ->
                    compose.onRoot().captureRoboImage("src/test/screenshots/$name")
                System.getProperty("roborazzi.test.compare") == "true" ->
                    compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name")
            }
        }
    }

    private data class Fixture(val name: String, val state: DictationUiState, val motionOff: Boolean = false)

    companion object {
        // These normalized levels correspond to quiet (peak .02 × 3.5) and loud (peak .20 × 3.5) PCM fixtures.
        // DictationCapturePolicyTest verifies the production pcmLevel() mapping for those samples.
        private val fixtures = listOf(
            Fixture("quiet", DictationUiState(phase = DictationPhase.Listening, elapsedMs = 12_000, level = 0.07f,
                stableText = "Please send the revised draft", draftText = "before lunch.")),
            Fixture("loud", DictationUiState(phase = DictationPhase.Listening, elapsedMs = 12_000, level = 0.70f,
                stableText = "Please send the revised draft", draftText = "before lunch.")),
            Fixture("paused", DictationUiState(phase = DictationPhase.Paused, elapsedMs = 14_000,
                stableText = "Please send the revised draft before lunch.")),
            Fixture("finalizing", DictationUiState(phase = DictationPhase.Finalizing, elapsedMs = 14_000,
                stableText = "Please send the revised draft before lunch.")),
            Fixture("motion_off", DictationUiState(phase = DictationPhase.Listening, elapsedMs = 12_000, level = 0.70f,
                stableText = "Please send the revised draft", draftText = "before lunch."), motionOff = true),
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun cases(): List<Array<Any>> = listOf(arrayOf(false), arrayOf(true))
    }
}
