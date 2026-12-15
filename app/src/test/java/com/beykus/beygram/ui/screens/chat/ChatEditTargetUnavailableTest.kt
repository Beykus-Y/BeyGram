package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MessageDraft
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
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
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class ChatEditTargetUnavailableTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun evictedEditStaysDistinctFromDraftAndCanRecoverOrBeCancelled() {
        val source = ChatMessage(id = 33L, chatId = 7L, text = "Original", time = "", isOutgoing = true)
        val externalDraft = MessageDraft("Unrelated draft", replyToMessageId = 99L)
        val formatting = listOf(MessageTextEntity(0, 5, TextStyleKind.Bold))
        val modified = ChatMessageEditDraft.from(source).copy(text = "Edited message", entities = formatting)
        // The same id on another chat cannot be the edit target either.
        var window by mutableStateOf(listOf(source))
        var localDraft by mutableStateOf(externalDraft)
        var observedEdit: ChatMessageEditDraft? = null
        var saves = 0
        var ordinarySends = 0
        lateinit var unavailable: String
        lateinit var cancelLabel: String
        lateinit var saveLabel: String
        lateinit var sendLabel: String

        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            BeyGramTheme {
                var edit by rememberSaveable(7L, stateSaver = ChatMessageEditDraft.Saver) {
                    mutableStateOf<ChatMessageEditDraft?>(modified)
                }
                val currentEdit = edit
                observedEdit = currentEdit
                val target = currentEdit?.let { window.firstOrNull(it::matches) }
                unavailable = stringResource(R.string.message_edit_target_unavailable)
                cancelLabel = stringResource(R.string.message_edit_cancel_description)
                saveLabel = stringResource(R.string.common_save)
                sendLabel = stringResource(R.string.common_send)

                Column {
                    if (currentEdit != null) {
                        ChatMessageEditBanner(currentEdit, target, 4096, error = null, onClose = { edit = null })
                    }
                    Text(currentEdit?.text ?: localDraft.text)
                    ChatComposerSubmitButton(
                        busy = false,
                        canSend = currentEdit?.let { it.canSave(target) } ?: localDraft.text.isNotBlank(),
                        editing = currentEdit != null,
                        onOpenOptions = null,
                        onClick = {
                            if (edit != null) saves++
                            else { ordinarySends++; localDraft = MessageDraft() }
                        },
                    )
                }
            }
        }

        rule.onNodeWithContentDescription(saveLabel).assertIsEnabled()
        rule.runOnIdle { window = listOf(source.copy(chatId = 123L)) }
        rule.onNodeWithText(unavailable).assertIsDisplayed()
        rule.onNodeWithText(modified.text).assertIsDisplayed()
        rule.onNodeWithContentDescription(saveLabel).assertIsNotEnabled()
        rule.onNodeWithContentDescription(sendLabel).assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithContentDescription(saveLabel).assertIsNotEnabled()
        rule.runOnIdle {
            assertEquals(modified, observedEdit)
            assertEquals(externalDraft, localDraft)
            assertEquals(0, saves)
            assertEquals(0, ordinarySends)
            window = listOf(source)
        }
        // Paging back to the row re-enables editing without rebuilding the user's text or formatting from it.
        rule.onNodeWithContentDescription(saveLabel).assertIsEnabled()
        rule.runOnIdle { assertEquals(modified, observedEdit); window = emptyList() }

        rule.onNodeWithText(unavailable).assertIsDisplayed()
        rule.onNodeWithContentDescription(cancelLabel).performClick()
        rule.onNodeWithText(externalDraft.text).assertIsDisplayed()
        rule.onNodeWithContentDescription(sendLabel).assertIsEnabled()
        rule.runOnIdle {
            assertEquals(externalDraft, localDraft)
            assertEquals(0, saves)
            assertEquals(0, ordinarySends)
        }
    }
}
