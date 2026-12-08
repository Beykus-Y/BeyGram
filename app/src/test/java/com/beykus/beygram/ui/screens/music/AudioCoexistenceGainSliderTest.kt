package com.beykus.beygram.ui.screens.music

import android.app.Application
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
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
