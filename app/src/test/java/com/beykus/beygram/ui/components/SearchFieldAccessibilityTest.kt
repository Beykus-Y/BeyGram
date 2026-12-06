package com.beykus.beygram.ui.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The search pill draws its placeholder itself, so TalkBack must still hear it as the field's label. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
class SearchFieldAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun placeholderLabelsTheEditableField() {
        compose.setContent {
            var text by remember { mutableStateOf("") }
            BeyGramTheme {
                SearchField(query = text, onChange = { text = it }, placeholder = "Search chats")
            }
        }

        compose.onNodeWithContentDescription("Search chats")
            .assertExists()
            .assert(hasSetTextAction())
            .performTextInput("bey")

        // The same labelled node remains the editable field after typing.
        compose.onNodeWithContentDescription("Search chats").assert(hasSetTextAction())
    }
}
