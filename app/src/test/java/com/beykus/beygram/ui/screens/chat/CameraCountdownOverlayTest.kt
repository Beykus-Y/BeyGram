package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraCountdownOverlayTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun countdownIsAnnouncedAsOneLiveCancelTarget() {
        var cancels = 0
        compose.setContent {
            BeyGramTheme(darkTheme = true) {
                CameraCountdownOverlay(countdown = 3, onCancel = { cancels++ })
            }
        }

        compose.onNodeWithContentDescription("3 s left. Tap to cancel")
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .performClick()
        // The visible digits and label are merged into the labelled cancel target, not read twice.
        compose.onNodeWithText("Tap to cancel").assertDoesNotExist()
        compose.onNodeWithText("3").assertDoesNotExist()
        assertEquals(1, cancels)
    }
}
