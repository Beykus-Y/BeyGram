package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.ComposerButtonSize
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.DictationVoiceRecordingDock
import com.beykus.beygram.ui.screens.chat.RecordingControlButton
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

/** Synthetic chat captures use the production active voice dock and standard recording/send control. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h780dp-xhdpi", application = Application::class)
class DictationVoiceDockScreenshotTest(private val style: DesignStyle, private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun heldAndHandsFreeUseTheirOwnCompactRecorderLayouts() {
        val paused = style == DesignStyle.LiquidGlass
        val ui = if (paused) {
            DictationUiState(
                phase = DictationPhase.Paused,
                elapsedMs = 18_200,
                stableText = "Could you send the revised draft before lunch?",
                hasVoice = true,
            )
        } else {
            DictationUiState(
                phase = DictationPhase.Listening,
                elapsedMs = 12_400,
                level = 0.55f,
                stableText = "Could you send the revised draft",
                draftText = "before lunch?",
            )
        }
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                VoiceDockChatScene(ui)
            }
        }
        compose.waitForIdle()
        val dock = compose.onNodeWithTag("dictation_voice_recording_dock").assertIsDisplayed()
        if (paused) {
            compose.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
            compose.onNodeWithContentDescription("Resume").assertExists()
            compose.onNodeWithContentDescription("Cancel dictation").assertExists()
            compose.onNodeWithText("To draft").assertExists()
        } else {
            // This specimen is held, not hands-free: the pointer still owns the one recording row.
            dock.assertHeightIsEqualTo(ComposerButtonSize)
            compose.onNodeWithTag("dictation_voice_status").assertIsDisplayed()
            compose.onNodeWithTag("dictation_locked_preview").assertDoesNotExist()
            compose.onNodeWithTag("dictation_live_text").assertDoesNotExist()
            compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
            compose.onNodeWithContentDescription("Resume").assertDoesNotExist()
            compose.onNodeWithContentDescription("Cancel dictation").assertDoesNotExist()
            compose.onNodeWithText("To draft").assertDoesNotExist()
        }
        compose.onNodeWithContentDescription("Send voice message").assertExists()
        compose.onNodeWithTag("dictation_audio_send_indicator", useUnmergedTree = true).assertExists()

        if (System.getProperty("roborazzi.test.record") == "true") {
            compose.onRoot().captureRoboImage(
                "build/outputs/roborazzi/review/composer-dictation-audio-priority-${style.name.lowercase()}-${if (dark) "dark" else "light"}.png",
            )
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}")
        fun cases(): List<Array<Any>> = listOf(
            arrayOf(DesignStyle.Default, false),
            arrayOf(DesignStyle.LiquidGlass, true),
        )
    }
}

@Composable
private fun VoiceDockChatScene(ui: DictationUiState) {
    val palette = beyGramPalette()
    Column(Modifier.width(320.dp).fillMaxSize().background(palette.screen)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.Start,
        ) {
            androidx.compose.material3.Text("I’m updating the proposal now.", color = palette.textPrimary)
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.Text("Great, send it when ready.", color = palette.textPrimary)
        }
        Row(
            Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            DictationVoiceRecordingDock(
                ui = ui,
                locked = ui.phase == DictationPhase.Paused,
                modifier = Modifier.weight(1f),
                onPause = {},
                onResume = {},
                onCancel = {},
                onUseText = {},
            )
            Spacer(Modifier.width(8.dp))
            RecordingControlButton(
                mode = ComposerRecordingMode.Voice,
                active = true,
                canceling = false,
                enabled = true,
                onTap = {},
                onStart = {},
                onAccessibleStart = {},
                onCanceling = {},
                onLock = {},
                onRelease = {},
                activeDescription = "Send voice message",
                activeIcon = Icons.AutoMirrored.Rounded.Send,
                activeEnabled = ui.canSendVoice,
                onActiveClick = {},
                activeActionLabel = "Send voice message",
                onActiveAction = {},
            )
        }
    }
}
