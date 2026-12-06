package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class ChatComposerDictationEntryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun enabledDictationAddsOneExplicitActionBesideTheReplyPreview() {
        val starts = mutableIntStateOf(0)
        compose.setContent {
            BeyGramTheme {
                Box(Modifier.width(360.dp)) {
                    ChatComposerFieldHeader(
                        replyContent = { Box(Modifier.fillMaxWidth()) { Text("Reply to Sam") } },
                        onStartDictation = { starts.intValue++ },
                    )
                }
            }
        }

        compose.onNodeWithText("Reply to Sam").assertIsDisplayed()
        compose.onNodeWithContentDescription("Speak a message. Text stays in your draft")
            .assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, starts.intValue) }
    }

    @Test
    fun unavailableCaptureDoesNotAddAnEmptyHeader() {
        compose.setContent {
            BeyGramTheme {
                ChatComposerFieldHeader(replyContent = null, onStartDictation = null)
            }
        }

        compose.onNodeWithContentDescription("Speak a message. Text stays in your draft").assertDoesNotExist()
    }
}
