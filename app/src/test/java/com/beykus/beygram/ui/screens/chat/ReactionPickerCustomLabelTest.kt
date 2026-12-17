package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReactionPickerCustomLabelTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun focusDescriptionsUseTheKnownGlyphWithoutChangingReactionIdentity() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pick = app.getString(R.string.chat_reaction_custom_pick_description)
        val remove = app.getString(R.string.chat_reaction_custom_remove_description)
        val first = MutableStateFlow<CustomEmoji?>(null)
        val second = MutableStateFlow<CustomEmoji?>(null)
        val files = MutableStateFlow(MediaFileState(id = 33))
        val picked = mutableListOf<Long>()
        val observer: (Long) -> MutableStateFlow<CustomEmoji?> = { if (it == 42L) first else second }
        compose.setContent {
            BeyGramTheme {
                Row {
                    for (id in listOf(42L, 43L)) {
                        ReactionPickerCell(
                            option = ReactionOption("", id),
                            isChosen = id == 43L,
                            observeCustomEmoji = observer,
                            observeFile = { files },
                            downloadFile = { error("Synthetic WebM has no downloadable poster") },
                            onPick = { picked += it.customEmojiId },
                        )
                    }
                }
            }
        }

        fun button(vararg label: String) = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, label.toList()) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        )
        button(pick).assertHasClickAction()
        button(remove).assertIsSelected()

        compose.runOnIdle {
            first.value = CustomEmoji(42L, 33, "🐱", "video/webm", null)
            second.value = CustomEmoji(43L, 33, "🐶", "video/webm", null)
        }
        button(pick).assertDoesNotExist()
        button(remove).assertDoesNotExist()
        button(pick, "🐱").assertHasClickAction().performClick()
        button(remove, "🐶").assertIsSelected().performClick()
        compose.runOnIdle { assertEquals(listOf(42L, 43L), picked) }
    }
}
