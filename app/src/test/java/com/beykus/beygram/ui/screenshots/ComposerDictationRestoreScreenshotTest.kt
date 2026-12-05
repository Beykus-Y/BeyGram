package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.DictationEntryAction
import com.beykus.beygram.ui.screens.chat.DictationFinishControl
import com.beykus.beygram.ui.screens.chat.DictationLiveSurface
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.DictationVoiceRecordingDock
import com.beykus.beygram.ui.screens.chat.FormattingTextField
import com.beykus.beygram.ui.screens.chat.RecordingControlButton
import com.beykus.beygram.ui.screens.chat.StickerPanelEntryButton
import com.beykus.beygram.ui.components.beyGramPalette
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

/** Synthetic before/after composer geometry using the production dictation dock and recorder control. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class ComposerDictationRestoreScreenshotTest(private val style: DesignStyle, private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun capturesRejectedDictationCompositionAndRestoredSingleRecorder() {
        val variant = "${style.name.lowercase()}-${if (dark) "dark" else "light"}"
        val sizes = listOf(
            "normal" to (360.dp to 340.dp),
            "narrow-short" to (320.dp to 220.dp),
        )
        val currentSize = mutableStateOf(sizes.first().second)
        val showPrevious = mutableStateOf(true)
        val currentUi = mutableStateOf(active)
        compose.setContent {
            theme {
                val size = currentSize.value
                if (showPrevious.value) PreviousDictationComposerScene(size.first, size.second)
                else ActiveComposerScene(size.first, size.second, currentUi.value)
            }
        }
        sizes.forEach { (sizeName, size) ->
            compose.runOnIdle {
                currentSize.value = size
                showPrevious.value = true
            }
            compose.waitForIdle()
            captureReviewPng("build/outputs/roborazzi/review/composer-dictation-before-$variant-$sizeName.png")

            compose.runOnIdle {
                showPrevious.value = false
                currentUi.value = active
            }
            compose.waitForIdle()
            assertActiveDock("dictation_pause")
            captureReviewPng("build/outputs/roborazzi/review/composer-dictation-after-$variant-$sizeName-recording.png")
            compose.runOnIdle { currentUi.value = active.copy(phase = DictationPhase.Paused) }
            compose.waitForIdle()
            assertActiveDock("dictation_resume")
            captureReviewPng("build/outputs/roborazzi/review/composer-dictation-after-$variant-$sizeName-paused.png")
        }
    }

    private fun assertActiveDock(transportTag: String) {
        compose.onNodeWithTag("dictation_voice_recording_dock").assertIsDisplayed()
        compose.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
        compose.onNodeWithTag("dictation_use_text").assertIsDisplayed()
        compose.onNodeWithTag(transportTag).assertIsDisplayed()
        // The control merges its child semantics; assert the visible user action rather than its inner test tag.
        compose.onNodeWithContentDescription("Send voice message").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Send voice message").assertCountEquals(1)
    }

    /** These frames are review artifacts, not baselines for the repository's Roborazzi comparisons. */
    private fun captureReviewPng(path: String) {
        // Review-only frames have no committed baseline. Keep ordinary verify CI assertion-only.
        val captureRequested = System.getProperty("roborazzi.test.record") == "true" ||
            System.getProperty("roborazzi.test.compare") == "true"
        if (captureRequested) compose.onNodeWithTag("review_composer").captureRoboImage(path)
    }

    @Composable
    private fun theme(content: @Composable () -> Unit) {
        BeyGramTheme(
            darkTheme = dark,
            tokens = if (dark) DarkTokens else LightTokens,
            design = designFor(style, GlassQuality.Balanced),
        ) { content() }
    }

    private val active = DictationUiState(
        phase = DictationPhase.Listening,
        elapsedMs = 12_400,
        level = 0.62f,
        stableText = "Could you send the revised draft",
        draftText = "before lunch?",
    )

    @Composable
    private fun PreviousDictationComposerScene(width: Dp, height: Dp) {
        val palette = beyGramPalette()
        Box(Modifier.width(width).height(height).background(palette.screen).testTag("review_composer")) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                if (height > 240.dp) {
                    Column(Modifier.weight(1f).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("A few messages", color = palette.textSecondary, style = MaterialTheme.typography.titleSmall)
                        Text("I’m updating the proposal now.", color = palette.textPrimary, modifier = Modifier.background(palette.surface, RoundedCornerShape(18.dp)).padding(12.dp))
                        Text("Great, send it when ready.", color = palette.textPrimary, modifier = Modifier.align(Alignment.End).background(palette.accentSoft, RoundedCornerShape(18.dp)).padding(12.dp))
                    }
                } else Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                    FormattingTextField(
                        value = "", entities = emptyList(), onChange = {}, onEntitiesChange = {},
                        placeholder = stringResource(R.string.chat_message), locked = false, isError = false,
                        modifier = Modifier.weight(1f),
                        header = {
                            DictationLiveSurface(
                                ui = active, onPause = {}, onResume = {}, onCancel = {}, onSendVoice = {},
                            )
                        },
                        trailingAction = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DictationEntryAction(enabled = true) {}
                                StickerPanelEntryButton(open = false, enabled = true, onClick = {})
                            }
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    DictationFinishControl({ active }) {}
                }
            }
        }
    }

    @Composable
    private fun ActiveComposerScene(width: Dp, height: Dp, ui: DictationUiState) {
        val palette = beyGramPalette()
        Box(Modifier.width(width).height(height).background(palette.screen).testTag("review_composer")) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                if (height > 240.dp) {
                    Column(Modifier.weight(1f).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("A few messages", color = palette.textSecondary, style = MaterialTheme.typography.titleSmall)
                        Text("I’m updating the proposal now.", color = palette.textPrimary, modifier = Modifier.background(palette.surface, RoundedCornerShape(18.dp)).padding(12.dp))
                        Text("Great, send it when ready.", color = palette.textPrimary, modifier = Modifier.align(Alignment.End).background(palette.accentSoft, RoundedCornerShape(18.dp)).padding(12.dp))
                    }
                } else Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        DictationVoiceRecordingDock(
                            ui = ui,
                            locked = true,
                            onPause = {},
                            onResume = {},
                            onCancel = {},
                            onUseText = {},
                        )
                    }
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
                        activeDescription = stringResource(R.string.bg_speech_send_voice),
                        activeIcon = Icons.AutoMirrored.Rounded.Send,
                        onActiveClick = {},
                        activeActionLabel = stringResource(R.string.bg_speech_send_voice),
                        onActiveAction = {},
                    )
                }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}")
        fun cases(): List<Array<Any>> = listOf(DesignStyle.Default, DesignStyle.LiquidGlass).flatMap { style ->
            listOf(false, true).map { dark -> arrayOf<Any>(style, dark) }
        }
    }
}
