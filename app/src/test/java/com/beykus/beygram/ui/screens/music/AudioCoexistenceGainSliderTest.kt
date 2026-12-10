package com.beykus.beygram.ui.screens.music

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class AudioCoexistenceGainSliderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun resettingCustomAudioSettingsRequiresExplicitConfirmation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reset = context.getString(R.string.coexistence_reset)
        val cancel = context.getString(R.string.common_cancel)
        var resets = 0
        compose.setContent {
            BeyGramTheme { AudioCoexistenceResetControl { resets++ } }
        }

        compose.onNodeWithText(reset).performClick()
        compose.onNodeWithText(context.getString(R.string.coexistence_reset_warning)).assertExists()
        compose.runOnIdle { assertEquals(0, resets) }
        compose.onNodeWithText(cancel).performClick()
        compose.runOnIdle { assertEquals(0, resets) }

        compose.onNodeWithText(reset).performClick()
        compose.onNode(hasText(reset) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle { assertEquals(1, resets) }
        compose.onNodeWithText(context.getString(R.string.coexistence_reset_warning)).assertDoesNotExist()
    }

    @Test
    fun touchingTheSameVolumeDoesNotWriteAndDraggingWritesOnlyAtRelease() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val volume = context.getString(R.string.coexistence_music_volume)
        val prefs = context.getSharedPreferences("audio_coexistence", Context.MODE_PRIVATE)
        val writtenVolumes = mutableListOf<Int>()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { settings, key ->
            if (key == "music") writtenVolumes += settings.getInt(key, -1)
        }
        try {
            prefs.registerOnSharedPreferenceChangeListener(listener)
            compose.setContent {
                BeyGramTheme {
                    Surface(Modifier.fillMaxSize()) { AudioCoexistenceSettingsGroup() }
                }
            }
            val slider = compose.onNodeWithContentDescription(volume)
            // Default Robolectric qualifiers gave this fixture a 19px-wide UI; a genuine
            // slider gesture needs enough room to cross Material's touch slop.
            assertTrue(slider.getUnclippedBoundsInRoot().width.value > 200f)

            // Near the far edge maps to the already-selected default of 100%.
            slider.performTouchInput { click(Offset(width - 1f, center.y)) }
            compose.runOnIdle { assertFalse(prefs.contains("music")) }

            slider.performTouchInput {
                down(Offset(width - 1f, center.y))
                moveTo(Offset(width * 0.75f, center.y))
                moveTo(center)
            }
            compose.runOnIdle {
                assertFalse(prefs.contains("music"))
                assertTrue(writtenVolumes.isEmpty())
            }
            compose.onNodeWithText(context.getString(R.string.coexistence_percent, volume, 100)).assertDoesNotExist()
            val preview = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            assertTrue(preview > 0f && preview < 100f)
            slider.performTouchInput { up() }
            compose.runOnIdle {
                val value = prefs.getInt("music", -1)
                assertTrue(value in 1..99)
                assertEquals(listOf(value), writtenVolumes)
            }
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    @Test
    fun mutedMusicHasTheSameLabelOnScreenAndOnTheSlider() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val volume = context.getString(R.string.coexistence_music_volume)
        val silent = context.getString(R.string.coexistence_silent)
        compose.setContent {
            BeyGramTheme {
                GainSlider(R.string.coexistence_music_volume, percent = 0, silentAtZero = true) {}
            }
        }

        compose.onNodeWithText(context.getString(R.string.coexistence_selection, volume, silent)).assertExists()
        compose.onNodeWithContentDescription(volume)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, silent))
    }
}
