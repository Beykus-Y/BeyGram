package com.beykus.beygram.ui.screens.settings

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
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
class SettingsToggleUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun labelAndStateBelongToOneToggle() {
        var checked by mutableStateOf(false)
        val changes = mutableListOf<Boolean>()
        compose.setContent {
            BeyGramTheme {
                SettingsToggle(Icons.Rounded.Forum, "Topic previews", "Show the latest reply", checked) {
                    changes += it
                    checked = it
                }
            }
        }

        val row = hasText("Topic previews") and hasClickAction() and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(row).assertIsOff().performClick()
        compose.onNode(row).assertIsOn().performClick()
        compose.onNode(row).assertIsOff()
        compose.runOnIdle { assertEquals(listOf(true, false), changes) }
    }
}
