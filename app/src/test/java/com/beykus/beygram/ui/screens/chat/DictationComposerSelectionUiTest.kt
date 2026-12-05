package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.text.TextRange
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class DictationComposerSelectionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun dictationUsesSelectionFromTheFocusedMultilineComposerField() {
        val initial = "First line\n😀 note\nlast line"
        val selectionStart = "First line\n".length
        val selectionEnd = selectionStart + "😀".length
        val selected = TextRange(selectionStart, selectionEnd)
        val customEmoji = MessageTextEntity(selectionStart, "😀".length, TextStyleKind.CustomEmoji, "42")
        val trailingBold = MessageTextEntity(initial.indexOf("last"), 4, TextStyleKind.Bold)
        var draft by mutableStateOf(initial)
        var entities by mutableStateOf(listOf(customEmoji, trailingBold))
        val cursor = ComposerCursor()

        compose.setContent {
            BeyGramTheme {
                FormattingTextField(
                    value = draft,
                    entities = entities,
                    onChange = { draft = it },
                    onEntitiesChange = { entities = it },
                    placeholder = "Message",
                    locked = false,
                    isError = false,
                    modifier = Modifier.testTag("composer"),
                    cursor = cursor,
                )
            }
        }

        val field = compose.onNode(hasSetTextAction(), useUnmergedTree = true)
        field.performTouchInput { click() }
        field.performTextInputSelection(selected)
        field.assertIsFocused()
        compose.runOnIdle {
            assertEquals("The production text field reports the active selection", selected, cursor.selectionFor(draft))

            // Mirrors ChatScreen.editComposerText, called by DictationSession's explicit onText commit.
            val before = draft
            val edit = insertDictationText(before, cursor.selectionFor(before), "😀 spoken")
            cursor.update(edit.text, edit.selection)
            entities = edit.entitiesAfter(before, entities)
            draft = edit.text
        }
        compose.waitForIdle()

        field.assertTextEquals("First line\n😀 spoken note\nlast line")
        compose.runOnIdle {
            assertEquals(TextRange(selectionStart + "😀 spoken".length), cursor.selectionFor(draft))
            assertEquals(listOf(trailingBold.copy(offset = draft.indexOf("last"))), entities)
        }
    }
}
