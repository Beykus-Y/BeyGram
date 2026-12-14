package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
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
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class DictationComposerSelectionUiTest {
    @get:Rule val compose = createComposeRule()

    private val owner = DictationDraftOwner("account", 1L, 0L, 0L, null, null)

    @Test
    fun reviewCommitUsesAcceptedRepositoryDraftNotAStaleComposerSnapshot() {
        val owner = DictationDraftOwner("account", 11L, 3L, 3L, 12L, null)
        val cursor = ComposerCursor()
        val staleUi = com.beykus.beygram.domain.model.MessageDraft("old draft", replyToMessageId = 12L)
        val current = kotlinx.coroutines.flow.MutableStateFlow(staleUi)
        var typingCalls = 0
        val typing = { typingCalls++; Unit }
        cursor.update(staleUi.text, TextRange(0, 3))
        cursor.captureDictationTarget(owner, staleUi.text)

        // The repository has moved the reply since the screen last observed the flow.
        current.value = staleUi.copy(replyToMessageId = 99L)
        assertFalse(cursor.commitDictationDraft(owner, "phrase", { current.value }, onDraftChanged = typing) {
            error("a stale reply cannot write a draft")
        })
        assertEquals(0, typingCalls)
        assertEquals(staleUi.copy(replyToMessageId = 99L), current.value)
        assertTrue(cursor.matchesDictationOwner(owner))

        current.value = staleUi.copy(text = "newer draft")
        // A dropped transform is not an accepted handoff, even with an otherwise valid target.
        assertFalse(cursor.commitDictationDraft(owner, "phrase", { current.value }, onDraftChanged = typing) {})
        assertEquals(0, typingCalls)
        assertEquals("newer draft", current.value.text)
        assertTrue(cursor.matchesDictationOwner(owner))
        assertTrue(cursor.commitDictationDraft(owner, "phrase", { current.value }, onDraftChanged = typing) {
            current.value = it(current.value)
        })
        assertEquals(1, typingCalls)
        assertEquals("newer draft phrase", current.value.text)
        assertEquals(12L, current.value.replyToMessageId)
        assertFalse(cursor.matchesDictationOwner(owner))
    }

    @Test
    fun declinedTargetDoesNotConsumeCapturedDraftSelection() {
        val original = DictationDraftOwner("account", 11L, 3L, 3L, 12L, null)
        val cursor = ComposerCursor()
        val text = "Keep chosen words"
        cursor.update(text, TextRange(5, 11))
        cursor.captureDictationTarget(original, text)
        assertEquals(null, cursor.dictationSelection(original.copy(replyToMessageId = 99L), text))
        assertEquals(TextRange(5, 11), cursor.dictationSelection(original, text))
        assertEquals(TextRange("new draft".length), cursor.dictationSelection(original, "new draft"))
        assertTrue(cursor.matchesDictationOwner(original))
        cursor.clearDictationTarget()
        assertFalse(cursor.matchesDictationOwner(original))
    }

    @Test
    fun identicalDictationReplacementCollapsesSelectionWhenTheDraftReappears() {
        val draft = "Before formatted after"
        val start = draft.indexOf("formatted")
        val end = start + "formatted".length
        val bold = MessageTextEntity(start, end - start, TextStyleKind.Bold)
        val replyOwner = owner.copy(replyToMessageId = 57L)
        val authoritative = com.beykus.beygram.domain.model.MessageDraft(
            draft, replyToMessageId = 57L, entities = listOf(bold),
        )
        val cursor = ComposerCursor()
        var recording by mutableStateOf(false)
        compose.setContent {
            BeyGramTheme {
                if (!recording) {
                    FormattingTextField(
                        value = draft,
                        entities = listOf(bold),
                        onChange = { error("Identical replacement must not rewrite the draft") },
                        onEntitiesChange = { error("Identical replacement must not rewrite formatting") },
                        placeholder = "Message",
                        locked = false,
                        isError = false,
                        modifier = Modifier.testTag("composer"),
                        cursor = cursor,
                    )
                }
            }
        }

        val field = compose.onNode(hasSetTextAction(), useUnmergedTree = true)
        field.performTouchInput { click() }
        // Use the supported Compose selection action here; reversed ranges are tested without
        // Robolectric key-event timing in ComposerTextEditsTest.
        field.performTextInputSelection(TextRange(start, end))
        field.assertIsFocused()
        val spansBefore = field.renderedSpans()
        assertTrue("the formatted selection must render before recording", spansBefore.any {
            it.start == start && it.end == end && it.item.fontWeight != null
        })
        compose.runOnIdle {
            assertEquals(TextRange(start, end), cursor.selectionFor(draft))
            cursor.captureDictationTarget(replyOwner, authoritative.text)
            recording = true
        }
        field.assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(cursor.commitDictationDraft(
                replyOwner.copy(replyToMessageId = 99L), "formatted", { authoritative },
            ) { error("A changed target must not write the draft") })
            assertTrue(cursor.matchesDictationOwner(replyOwner))
            assertTrue(cursor.commitDictationDraft(
                replyOwner, "formatted", { authoritative },
                onDraftChanged = { error("Identical replacement must not advertise typing") },
            ) {
                error("Identical replacement must not rewrite the authoritative draft")
            })
            assertEquals(57L, authoritative.replyToMessageId)
            assertEquals(listOf(bold), authoritative.entities)
            assertFalse(cursor.matchesDictationOwner(replyOwner))
            recording = false
        }

        field.assertTextEquals(draft)
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(end)))
        assertEquals("the original rendered formatting survives remount", spansBefore, field.renderedSpans())
    }

    private fun SemanticsNodeInteraction.renderedSpans() =
        mutableListOf<TextLayoutResult>().also { layouts ->
            performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        }.single().layoutInput.text.spanStyles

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
