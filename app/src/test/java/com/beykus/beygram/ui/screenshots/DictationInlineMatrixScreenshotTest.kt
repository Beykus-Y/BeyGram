package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.DictationEntryAction
import com.beykus.beygram.ui.screens.chat.DictationFinishControl
import com.beykus.beygram.ui.screens.chat.ComposerDictationTransition
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.FormattingTextField
import com.beykus.beygram.ui.screens.chat.StickerPanelEntryButton
import com.beykus.beygram.ui.screens.chat.RecordingControlButton
import com.beykus.beygram.ui.screens.chat.ChatReplyHeaderStrip
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Synthetic inline-composer review matrix: 5 real design presets × light/dark × four dictation states. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class DictationInlineMatrixScreenshotTest(private val style: DesignStyle, private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun inlineComposerStatesRemainReadableAcrossStyles() {
        val current = mutableStateOf(states.first())
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                DictationReviewScene(current.value) { current.value = it }
            }
        }

        states.forEach { state ->
            current.value = state
            compose.waitForIdle()
            if (state.isActive) compose.onNodeWithContentDescription("Finish and keep text in draft").assertExists()
            if (state.phase == DictationPhase.Idle) compose.onNodeWithTag("dictation_entry_action").assertIsDisplayed()
            when {
                System.getProperty("roborazzi.test.record") == "true" -> compose.onRoot().captureRoboImage(imagePath(state.phase))
                System.getProperty("roborazzi.test.compare") == "true" ->
                    compose.onRoot().captureRoboImage("build/outputs/roborazzi/${imagePath(state.phase).substringAfter("src/test/screenshots/")}")
            }
        }
    }

    private fun imagePath(phase: DictationPhase) =
        "src/test/screenshots/dictation_inline_${style.name}_${if (dark) "dark" else "light"}_${phase.name.lowercase()}.png"

    companion object {
        private val states = listOf(
            DictationUiState(),
            DictationUiState(
                phase = DictationPhase.Listening,
                elapsedMs = 12_400,
                level = 0.72f,
                stableText = "Could you send the revised draft",
                draftText = "before lunch?",
            ),
            DictationUiState(
                phase = DictationPhase.Paused,
                elapsedMs = 18_200,
                stableText = "Could you send the revised draft before lunch?",
                draftText = "I can review it this afternoon.",
            ),
            DictationUiState(
                phase = DictationPhase.Finalizing,
                elapsedMs = 22_100,
                stableText = "Could you send the revised draft before lunch?",
                draftText = "I can review it this afternoon.",
            ),
            DictationUiState(
                phase = DictationPhase.Failed,
                elapsedMs = 22_100,
                stableText = "Could you send the revised draft before lunch?",
                failure = R.string.bg_speech_recognition_error,
                hasVoice = true,
            ),
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}")
        fun cases(): List<Array<Any>> = DesignStyle.entries.flatMap { style ->
            listOf(false, true).map { dark -> arrayOf<Any>(style, dark) }
        }
    }
}

/** Uses the same formatter field and finish control mounted by ChatComposerSection, with no account or chat service. */
@androidx.compose.runtime.Composable
private fun DictationReviewScene(state: DictationUiState, setState: (DictationUiState) -> Unit) {
    val palette = com.beykus.beygram.ui.components.beyGramPalette()
    Column(
        Modifier.fillMaxSize().background(palette.screen).padding(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            androidx.compose.material3.Text("A few messages", style = androidx.compose.material3.MaterialTheme.typography.titleMedium, color = palette.textSecondary)
            androidx.compose.material3.Text("I’m updating the proposal now.", color = palette.textPrimary, modifier = Modifier.background(palette.surface).padding(14.dp))
            androidx.compose.material3.Text("Great, send it when ready.", color = palette.textPrimary, modifier = Modifier.background(palette.accentSoft).padding(14.dp))
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormattingTextField(
                value = "",
                entities = emptyList(),
                onChange = {},
                onEntitiesChange = {},
                placeholder = stringResource(R.string.chat_message),
                locked = false,
                isError = false,
                modifier = Modifier.weight(1f),
                header = {
                    ComposerDictationTransition(
                        ui = state,
                        onPause = { setState(state.copy(phase = DictationPhase.Paused)) },
                        onResume = { setState(state.copy(phase = DictationPhase.Listening)) },
                        onCancel = { setState(DictationUiState()) },
                        onSendVoice = {},
                    )
                },
                trailingAction = if (!state.isActive) {
                    {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DictationEntryAction(enabled = true) { setState(DictationUiState(phase = DictationPhase.Preparing)) }
                            StickerPanelEntryButton(open = false, enabled = true, onClick = {})
                        }
                    }
                } else null,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            if (state.isActive) {
                DictationFinishControl({ state }) { setState(state.copy(phase = DictationPhase.Finalizing)) }
            } else {
                androidx.compose.material3.IconButton(onClick = {}) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Record voice message", tint = palette.accentInk)
                }
            }
        }
    }
}

/** Compact/large-font/RTL layout probe for the production field and recording controls. */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class DictationInlineAccessibilityLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun narrowRtlLargeTextKeepsComposerActionsPresent() {
        val current = mutableStateOf(
            DictationUiState(
                phase = DictationPhase.Listening,
                elapsedMs = 62_000,
                stableText = "A long stable phrase stays readable in the composer",
                draftText = "with a provisional continuation",
            ),
        )
        compose.setContent {
            BeyGramTheme {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalDensity provides androidx.compose.ui.unit.Density(LocalDensity.current.density, 1.5f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    Box(Modifier.width(320.dp)) {
                        DictationReviewScene(current.value) { current.value = it }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Finish and keep text in draft").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cancel dictation").assertIsDisplayed()
        compose.onNodeWithContentDescription("Send voice message").assertIsDisplayed()
        compose.runOnIdle {
            current.value = DictationUiState(
                phase = DictationPhase.Failed,
                elapsedMs = 62_000,
                stableText = "A long stable phrase stays readable in the composer",
                failure = R.string.bg_speech_recognition_error,
                hasVoice = true,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Insert text").assertIsDisplayed()
        compose.onNodeWithText("Send voice message").assertIsDisplayed()
    }

    @Test
    fun reducedMotionUsesAnInstantDictationMeterSpec() {
        var instant = false
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(LocalSystemReducedMotion provides true) {
                    MotionInstantProbe { instant = it }
                    DictationReviewScene(DictationUiState(phase = DictationPhase.Listening, level = 0.8f)) {}
                }
            }
        }
        compose.runOnIdle { assertTrue("system reduced motion should snap the meter", instant) }
    }
}

/** Narrow IME-frame review on the production input/header/reply and record-button geometry. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class DictationNarrowImeScreenshotTest(private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun idleListeningAndPausedStayInTheComposerRowAboveIme() {
        val state = mutableStateOf(DictationUiState())
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(DesignStyle.Default, GlassQuality.Balanced),
            ) {
                NarrowImeDictationScene(state.value) { state.value = it }
            }
        }
        listOf(
            DictationUiState(),
            DictationUiState(
                phase = DictationPhase.Listening,
                elapsedMs = 12_400,
                level = 0.72f,
                stableText = "Could you send the revised draft",
                draftText = "before lunch?",
            ),
            DictationUiState(
                phase = DictationPhase.Paused,
                elapsedMs = 18_200,
                stableText = "Could you send the revised draft before lunch?",
            ),
        ).forEach { frame ->
            state.value = frame
            compose.waitForIdle()
            if (frame.isActive) compose.onNodeWithContentDescription("Finish and keep text in draft").assertIsDisplayed()
            else compose.onNodeWithTag("dictation_entry_action").assertIsDisplayed()
            compose.onNodeWithText("Replying to Sam").assertIsDisplayed()
            when (frame.phase) {
                DictationPhase.Listening -> compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
                DictationPhase.Paused -> compose.onNodeWithContentDescription("Resume").assertIsDisplayed()
                else -> Unit
            }
            if (System.getProperty("roborazzi.test.compare") == "true") {
                val status = if (frame.phase == DictationPhase.Idle) "idle" else frame.phase.name.lowercase()
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/dictation_ime_${if (dark) "dark" else "light"}_$status.png")
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "narrow_ime_dark={0}")
        fun cases(): List<Array<Any>> = listOf(false, true).map { arrayOf<Any>(it) }
    }
}

@androidx.compose.runtime.Composable
private fun NarrowImeDictationScene(state: DictationUiState, setState: (DictationUiState) -> Unit) {
    val palette = com.beykus.beygram.ui.components.beyGramPalette()
    Column(Modifier.fillMaxSize().background(palette.screen)) {
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().height(220.dp).padding(horizontal = 10.dp).padding(bottom = 8.dp)) {
            Spacer(Modifier.height(48.dp))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                FormattingTextField(
                    value = "",
                    entities = emptyList(),
                    onChange = {},
                    onEntitiesChange = {},
                    placeholder = stringResource(R.string.chat_message),
                    locked = false,
                    isError = false,
                    modifier = Modifier.weight(1f),
                    header = {
                        ComposerDictationTransition(
                            ui = state,
                            onPause = { setState(state.copy(phase = DictationPhase.Paused)) },
                            onResume = { setState(state.copy(phase = DictationPhase.Listening)) },
                            onCancel = { setState(DictationUiState()) },
                            onSendVoice = {},
                        )
                        ChatReplyHeaderStrip("Replying to Sam", "Original message preview", false, false) {}
                    },
                    trailingAction = if (!state.isActive) {
                        {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DictationEntryAction(true) { setState(DictationUiState(phase = DictationPhase.Preparing)) }
                                StickerPanelEntryButton(false, true) {}
                            }
                        }
                    } else null,
                )
                Spacer(Modifier.width(8.dp))
                if (state.isActive) {
                    DictationFinishControl({ state }) { setState(state.copy(phase = DictationPhase.Finalizing)) }
                } else {
                    RecordingControlButton(
                        mode = ComposerRecordingMode.Voice,
                        active = false,
                        canceling = false,
                        enabled = true,
                        onTap = {},
                        onStart = {},
                        onAccessibleStart = {},
                        onCanceling = {},
                        onLock = {},
                        onRelease = {},
                    )
                }
            }
        }
        // Synthetic keyboard block documents the reduced viewport; it is not a platform IME capture.
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth().height(240.dp).background(palette.surface2),
            contentAlignment = Alignment.TopCenter,
        ) {
            androidx.compose.material3.Text("Synthetic keyboard · 220 dp composer viewport", color = palette.textSecondary)
        }
    }
}

@androidx.compose.runtime.Composable
private fun MotionInstantProbe(onRead: (Boolean) -> Unit) {
    val isInstant = rememberMotionSpec(MotionToken.MicroFeedback).isInstant
    SideEffect { onRead(isInstant) }
}
