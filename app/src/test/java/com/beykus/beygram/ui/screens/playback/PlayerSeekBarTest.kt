package com.beykus.beygram.ui.screens.playback

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The seek bar exposes whole seconds to TalkBack even though the drawn thumb moves on every interpolated tick.
 * Driving [PlayerSeekBar] with an explicit smooth position makes that split deterministic, without a running engine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class PlayerSeekBarTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()
    private val label get() = context.getString(R.string.player_progress)

    private fun progress(fraction: Float) = SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo,
        ProgressBarRangeInfo(fraction, 0f..1f, 0)
    )

    private fun state(text: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private fun stateText(elapsed: String, duration: String) =
        context.getString(R.string.player_progress_a11y, elapsed, duration)

    @Composable
    private fun SeekBarHost(
        smooth: MutableLongState,
        override: MutableState<Float?>,
        durationMs: Long = 10_000L,
        onSeek: (Float) -> Unit = {}
    ) {
        BeyGramTheme {
            PlayerSeekBar(
                position = PlaybackPositionUi(
                    positionMs = 0L,
                    durationMs = durationMs,
                    fraction = 0f,
                    bufferedFraction = 0f
                ),
                fallbackDurationSeconds = (durationMs / 1_000L).toInt(),
                contentLabel = label,
                dragging = null,
                overrideFraction = override.value,
                onDragging = {},
                onSeekCommitted = onSeek,
                smoothMs = smooth
            )
        }
    }

    @Test
    fun fastTicksDoNotMoveTheAccessibleValueBeforeTheNextWholeSecond() {
        val smooth = mutableLongStateOf(1_000L)
        val override = mutableStateOf<Float?>(null)
        compose.setContent { SeekBarHost(smooth, override) }
        compose.waitForIdle()

        val node = compose.onNodeWithContentDescription(label)
        node.assert(state(stateText("0:01", "0:10")))
            .assert(progress(seekBarFraction(1_000L, 10_000L)))

        // The playhead is interpolated every frame; the accessible value stays on the shown second.
        compose.runOnIdle { smooth.longValue = 1_996L }
        compose.waitForIdle()
        node.assert(state(stateText("0:01", "0:10")))
            .assert(progress(seekBarFraction(1_000L, 10_000L)))

        compose.runOnIdle { smooth.longValue = 2_000L }
        compose.waitForIdle()
        node.assert(state(stateText("0:02", "0:10")))
            .assert(progress(seekBarFraction(2_000L, 10_000L)))
    }

    @Test
    fun pendingSeekFreezesTheReportedProgressUntilTheEngineCatchesUp() {
        val smooth = mutableLongStateOf(3_000L)
        val override = mutableStateOf<Float?>(null)
        compose.setContent { SeekBarHost(smooth, override) }
        compose.waitForIdle()

        val node = compose.onNodeWithContentDescription(label)

        compose.runOnIdle { override.value = 0.8f }
        compose.waitForIdle()
        node.assert(state(stateText("0:08", "0:10"))).assert(progress(0.8f))

        // The engine position moves on, but the pending target keeps the reported value frozen.
        compose.runOnIdle { smooth.longValue = 9_800L }
        compose.waitForIdle()
        node.assert(state(stateText("0:08", "0:10"))).assert(progress(0.8f))

        compose.runOnIdle { override.value = null }
        compose.waitForIdle()
        node.assert(state(stateText("0:09", "0:10"))).assert(progress(0.9f))
    }

    @Test
    fun talkBackSeekActionAndThe48dpHitTargetRemain() {
        val smooth = mutableLongStateOf(4_000L)
        val override = mutableStateOf<Float?>(null)
        var seeked: Float? = null
        compose.setContent { SeekBarHost(smooth, override) { seeked = it } }
        compose.waitForIdle()

        val node = compose.onNodeWithContentDescription(label)
        node.assertHeightIsAtLeast(48.dp)
        node.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
            assertEquals(true, setProgress(0.35f))
        }
        compose.runOnIdle { assertEquals(0.35f, seeked!!, 0f) }
    }

    @Test
    fun fractionalDurationReportsFullProgressAtTheEnd() {
        val smooth = mutableLongStateOf(1_500L)
        val override = mutableStateOf<Float?>(null)
        compose.setContent { SeekBarHost(smooth, override, durationMs = 1_500L) }
        compose.waitForIdle()

        compose.onNodeWithContentDescription(label)
            .assert(state(stateText("0:01", "0:01")))
            .assert(progress(1f))
    }

    @Test
    fun subSecondTrackReachesFullProgressAtTheEnd() {
        val smooth = mutableLongStateOf(800L)
        val override = mutableStateOf<Float?>(null)
        compose.setContent { SeekBarHost(smooth, override, durationMs = 800L) }
        compose.waitForIdle()

        compose.onNodeWithContentDescription(label)
            .assert(state(stateText("0:00", "0:00")))
            .assert(progress(1f))
    }

    @Test
    fun explicitSeekKeepsItsExactFraction() {
        val smooth = mutableLongStateOf(250L)
        val override = mutableStateOf<Float?>(0.12345f)
        compose.setContent { SeekBarHost(smooth, override, durationMs = 1_000L) }
        compose.waitForIdle()

        compose.onNodeWithContentDescription(label)
            .assert(state(stateText("0:00", "0:01")))
            .assert(progress(0.12345f))
    }
}
