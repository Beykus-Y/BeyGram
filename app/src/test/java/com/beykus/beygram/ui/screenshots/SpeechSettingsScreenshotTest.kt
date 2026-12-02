package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechSettings
import com.beykus.beygram.data.speech.TinyAsrModelSource
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.settings.SpeechSettingsContent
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
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class SpeechSettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun modelDownloadInLiquidGlass() {
        val models = TinyAsrModelSource.models
        val design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Pinned)
        compose.setContent {
            BeyGramTheme(darkTheme = false, design = design) {
                SpeechSettingsContent(
                    settings = SpeechSettings(true, true, SpeechLanguage("en-ru-uk", "en")),
                    models = models,
                    supported = true,
                    installed = emptySet(),
                    pending = "en-ru-uk",
                    progress = 0.42f,
                    error = null,
                    onBack = {},
                    onEnabled = {},
                    onNetwork = {},
                    onLanguage = {},
                    onModel = {},
                    onCancel = {},
                )
            }
        }
        compose.onNodeWithText("Recognition language").assertExists()
        compose.onNodeWithText("Cancel").assertExists()
        if (java.lang.Boolean.getBoolean("roborazzi.test.record") ||
            java.lang.Boolean.getBoolean("roborazzi.test.compare")
        ) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/speech_settings_glass.png")
        }
    }
}
