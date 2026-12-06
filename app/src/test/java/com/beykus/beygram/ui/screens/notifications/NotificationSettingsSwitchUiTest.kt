package com.beykus.beygram.ui.screens.notifications

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h570dp-xhdpi")
class NotificationSettingsSwitchUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun labelAndStateBelongToOneToggle() {
        var checked by mutableStateOf(false)
        var calls = 0
        compose.setContent {
            BeyGramTheme {
                SettingToggle("Background delivery", "Receive messages while the app is closed", checked) {
                    calls++
                    checked = it
                }
            }
        }

        val row = hasText("Background delivery") and hasClickAction() and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(row).assertIsOff().performClick()
        compose.onNode(row).assertIsOn()
        compose.runOnIdle { assertEquals(1, calls) }
    }

    @Test
    fun disabledStateRemainsOnTheNamedSwitch() {
        compose.setContent {
            BeyGramTheme {
                SettingToggle("Previews", "Show text in notifications", checked = true, enabled = false) {
                    error("Disabled notification toggle must not run")
                }
            }
        }

        val row = hasText("Previews") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        compose.onNode(row).assertIsOn().assertIsNotEnabled()
    }
}
