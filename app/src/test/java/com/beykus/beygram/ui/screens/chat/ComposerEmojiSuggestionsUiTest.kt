package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class ComposerEmojiSuggestionsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun suggestsAfterCompositionEndsAndReplacesOnlyTheWord() {
        var text by mutableStateOf("hi привет, friend")
        var entities by mutableStateOf(listOf(MessageTextEntity(3, 6, TextStyleKind.Bold)))
        val cursor = ComposerCursor().apply { update(text, TextRange(9), composing = true) }
        val file = MutableStateFlow(MediaFileState(id = 0))
        val repository = object : ConversationRepository by UnavailableTelegramRepository() {
            override suspend fun suggestUnicodeEmoji(word: String, languages: List<String>): Result<List<String>> =
                Result.success(if (word == "привет") listOf("👋") else emptyList())
        }
        compose.setContent {
            BeyGramTheme {
                ComposerEmojiSuggestions(text, entities, cursor, repository, 1, false, { file }, {}) { edit ->
                    val before = text
                    val result = edit(before, cursor.selectionFor(before))
                    cursor.update(result.text, result.selection)
                    entities = result.entitiesAfter(before, entities)
                    text = result.text
                }
            }
        }
        compose.onNodeWithText("👋").assertDoesNotExist()
        compose.runOnIdle { cursor.update(text, TextRange(9)) }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("👋", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("👋", substring = true).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals("hi 👋, friend", text)
            assertEquals(TextRange(5), cursor.selectionFor(text))
            assertEquals(listOf(MessageTextEntity(3, 2, TextStyleKind.Bold)), entities)
        }
        compose.onNodeWithText("👋").assertDoesNotExist()
    }
}
