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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.beykus.beygram.R
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.media.ComposerRecordingMode
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.beykus.beygram.ui.screens.chat.DictationVoiceRecordingDock
import com.beykus.beygram.ui.screens.chat.RecordingControlButton
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The active voice-note dock after #1628 is the production dictation surface. At 280 dp with a 2× font and RTL the
 * labelled "to draft" action cannot keep its full label beside pause/cancel, so it must fall back to a labelled 48 dp
 * icon instead of clipping or pushing into the send control.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class DictationVoiceDockNarrowScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun narrowRtlLargeFontKeepsEveryDockActionInsideTheComposerRow() {
        var usedText = false
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(LocalDensity.current.density, 2f),
                ) {
                    NarrowVoiceDockScene(onUseText = { usedText = true })
                }
            }
        }

        val row = compose.onNodeWithTag("dictation_composer_row").fetchSemanticsNode().boundsInRoot
        listOf(
            "Pause",
            "Cancel dictation",
            "Finish and keep text in draft",
            "Send voice message",
        ).forEach { label ->
            compose.onNodeWithContentDescription(label).assertInside(row)
        }

        compose.onNodeWithTag("dictation_use_text")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
            .assertContentDescriptionEquals("Finish and keep text in draft")
            .performClick()
        compose.runOnIdle { assertTrue("the compact action still keeps the text in the draft", usedText) }
        compose.onNodeWithContentDescription("Cancel dictation")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Send voice message")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)

        val ordered = listOf("Pause", "Cancel dictation", "Finish and keep text in draft", "Send voice message")
            .map { compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot }
            .sortedBy { it.left }
        ordered.zipWithNext().forEach { (first, second) ->
            assertTrue("dock actions must not overlap: $first / $second", second.left >= first.right - 1f)
        }

        if (System.getProperty("roborazzi.test.record") == "true" ||
            System.getProperty("roborazzi.test.compare") == "true"
        ) {
            compose.onNodeWithTag("dictation_composer_row")
                .captureRoboImage("build/outputs/roborazzi/review/composer-dictation-narrow-rtl-large.png")
        }
    }

    @Test
    fun shortNarrowRtlLargeFontKeepsOnePreviewLineAndFullHeightControls() {
        var usedText = false
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(LocalDensity.current.density, 2f),
                ) {
                    NarrowVoiceDockScene(modifier = Modifier.heightIn(max = 160.dp), onUseText = { usedText = true })
                }
            }
        }

        val row = compose.onNodeWithTag("dictation_composer_row").fetchSemanticsNode().boundsInRoot
        listOf("Pause", "Cancel dictation", "Finish and keep text in draft", "Send voice message").forEach { label ->
            compose.onNodeWithContentDescription(label).assertHeightIsEqualTo(48.dp).assertInside(row)
        }
        val preview = compose.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val oneLineBudgetPx = with(compose.density) { 48.dp.toPx() }
        assertTrue("the short dock keeps a readable single line: $preview", preview.height in 1f..oneLineBudgetPx)
        compose.onNodeWithTag("dictation_use_text").performClick()
        compose.runOnIdle { assertTrue(usedText) }
    }

    @Test
    fun finalizingKeepsCancelInTheSameSlotWithoutAnActionablePause() {
        val phase = mutableStateOf(DictationPhase.Listening)
        var cancels = 0
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(LocalDensity.current.density, 2f),
                ) {
                    NarrowVoiceDockScene(
                        phase = phase.value,
                        onCancel = { cancels++ },
                        onUseText = { phase.value = DictationPhase.Finalizing },
                    )
                }
            }
        }

        val cancel = compose.onNodeWithTag("dictation_cancel")
        val useText = compose.onNodeWithTag("dictation_use_text")
        compose.onNodeWithTag("dictation_pause").assertIsDisplayed()
        val recordingBounds = cancel.fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { phase.value = DictationPhase.Paused }
        compose.onNodeWithTag("dictation_resume").assertIsDisplayed()
        assertEquals(recordingBounds.left, cancel.fetchSemanticsNode().boundsInRoot.left, 1f)

        useText.performClick()
        compose.onNodeWithTag("dictation_finalizing").assertIsDisplayed()
        compose.onNodeWithTag("dictation_pause").assertDoesNotExist()
        compose.onNodeWithTag("dictation_resume").assertDoesNotExist()
        useText.assertIsNotEnabled()

        val finalizingBounds = cancel.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(recordingBounds.left, finalizingBounds.left, 1f)
        assertEquals(recordingBounds.right, finalizingBounds.right, 1f)
        cancel.performClick()
        compose.runOnIdle { assertEquals(1, cancels) }
    }

    @Test
    fun failedDictationShowsTheReasonWithoutHidingRecoveryActions() {
        var usedText = false
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(LocalDensity.current.density, 2f),
                ) {
                    NarrowVoiceDockScene(
                        modifier = Modifier.heightIn(max = 160.dp),
                        phase = DictationPhase.Failed,
                        failure = R.string.bg_speech_recognition_error,
                        onUseText = { usedText = true },
                    )
                }
            }
        }

        val row = compose.onNodeWithTag("dictation_composer_row").fetchSemanticsNode().boundsInRoot
        val status = compose.onNodeWithTag("dictation_voice_status")
        status.assertInside(row)
        val layouts = mutableListOf<TextLayoutResult>()
        status.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue("the full reason must fit instead of being clipped to a single line", !layout.hasVisualOverflow)
        assertTrue("the test must exercise line wrapping", layout.lineCount > 1)
        listOf("Cancel dictation", "Finish and keep text in draft").forEach { label ->
            compose.onNodeWithContentDescription(label).assertHeightIsEqualTo(48.dp).assertInside(row)
        }
        compose.onNodeWithTag("dictation_use_text").performClick()
        compose.runOnIdle { assertTrue(usedText) }

        if (System.getProperty("roborazzi.test.record") == "true" ||
            System.getProperty("roborazzi.test.compare") == "true"
        ) {
            compose.onNodeWithTag("dictation_composer_row")
                .captureRoboImage("build/outputs/roborazzi/review/composer-dictation-recovery-rtl-large.png")
        }
    }

    @Test
    fun newDictationWordsStayVisibleWithoutGrowingAShortLockedDock() {
        val spoken = mutableStateOf("Short text")
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(LocalDensity.current.density, 2f),
                ) {
                    NarrowVoiceDockScene(
                        modifier = Modifier.heightIn(max = 160.dp),
                        stableText = spoken.value,
                        onUseText = {},
                    )
                }
            }
        }

        val preview = compose.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
        compose.runOnIdle { spoken.value = "Earlier part of the recording. ".repeat(20) + "Most recent words." }
        val semantics = preview.fetchSemanticsNode()
        val axis = semantics.config[SemanticsProperties.VerticalScrollAxisRange]
        val max = axis.maxValue()
        assertTrue("long text must exceed the short preview", max > 0f)
        assertEquals("the live view must follow the end, not the first spoken words", max, axis.value(), 0f)

        val row = compose.onNodeWithTag("dictation_composer_row").fetchSemanticsNode().boundsInRoot
        listOf("Pause", "Cancel dictation", "Finish and keep text in draft", "Send voice message").forEach { label ->
            compose.onNodeWithContentDescription(label).assertHeightIsEqualTo(48.dp).assertInside(row)
        }
    }

    @Test
    fun lockedDockKeepsTheSameHeightBeforeWordsAcrossPartialRevisionsAndOnFinish() {
        val spoken = mutableStateOf("")
        val phase = mutableStateOf(DictationPhase.Listening)
        compose.setContent {
            BeyGramTheme {
                NarrowVoiceDockScene(
                    stableText = spoken.value,
                    draftText = "",
                    phase = phase.value,
                    onUseText = { phase.value = DictationPhase.Finalizing },
                )
            }
        }

        val row = compose.onNodeWithTag("dictation_composer_row")
        val before = row.fetchSemanticsNode().boundsInRoot
        val preview = compose.onNodeWithTag("dictation_locked_preview")
        preview.assertDoesNotExist()

        compose.runOnIdle { spoken.value = "Hello" }
        preview.assertIsDisplayed()
        assertEquals("first words must not resize the composer", before, row.fetchSemanticsNode().boundsInRoot)

        compose.runOnIdle { spoken.value = "Previous words of the transcript. ".repeat(12) + "Last line." }
        assertEquals("a multi-line partial must not resize the composer", before, row.fetchSemanticsNode().boundsInRoot)

        compose.runOnIdle { spoken.value = "" }
        preview.assertDoesNotExist()
        assertEquals("an empty revision keeps the text slot", before, row.fetchSemanticsNode().boundsInRoot)

        compose.runOnIdle { spoken.value = "Final memo" }
        compose.onNodeWithTag("dictation_use_text").performClick()
        compose.onNodeWithTag("dictation_finalizing").assertIsDisplayed()
        assertEquals("finishing does not shift the locked controls", before, row.fetchSemanticsNode().boundsInRoot)
    }

    private fun SemanticsNodeInteraction.assertInside(row: androidx.compose.ui.geometry.Rect) {
        assertIsDisplayed()
        val bounds = fetchSemanticsNode().boundsInRoot
        assertTrue("action must stay inside the composer row: $bounds / $row", bounds.left >= row.left - 1f)
        assertTrue("action must stay inside the composer row: $bounds / $row", bounds.right <= row.right + 1f)
        assertTrue("action must stay inside the composer row: $bounds / $row", bounds.top >= row.top - 1f)
        assertTrue("action must stay inside the composer row: $bounds / $row", bounds.bottom <= row.bottom + 1f)
    }
}

@androidx.compose.runtime.Composable
private fun NarrowVoiceDockScene(
    modifier: Modifier = Modifier,
    stableText: String = "Please send the revised proposal before the end of the day",
    phase: DictationPhase = DictationPhase.Listening,
    draftText: String = "and include the budget table",
    failure: Int? = null,
    onCancel: () -> Unit = {},
    onUseText: () -> Unit,
) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxSize().background(palette.screen), verticalArrangement = Arrangement.Bottom) {
        Box(modifier.width(280.dp).testTag("dictation_composer_row")) {
            Row(
                Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                DictationVoiceRecordingDock(
                    ui = DictationUiState(
                        phase = phase,
                        failure = failure,
                        elapsedMs = 41_000,
                        level = 0.6f,
                        stableText = stableText,
                        draftText = draftText,
                    ),
                    locked = true,
                    modifier = Modifier.weight(1f),
                    onPause = {},
                    onResume = {},
                    onCancel = onCancel,
                    onUseText = onUseText,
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
                    activeEnabled = phase != DictationPhase.Failed,
                    onActiveClick = {},
                    activeActionLabel = "Send voice message",
                    onActiveAction = {},
                )
            }
        }
    }
}
