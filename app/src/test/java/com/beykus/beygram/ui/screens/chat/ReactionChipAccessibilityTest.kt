package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.domain.model.AvatarPhoto
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageReaction
import com.beykus.beygram.domain.model.ReactionParticipant
import com.beykus.beygram.ui.design.designFor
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
class ReactionChipAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun chipExposesOneLabelAndSupportsTouchAndAccessibilityInAllStyles() {
        val style = mutableStateOf(DesignStyle.Default)
        val showParticipants = mutableStateOf(true)
        val reaction = MessageReaction(
            emoji = "👍", count = 2, isChosen = true,
            recentParticipants = listOf(
                ReactionParticipant("user:1", "Alice", AvatarPhoto(11, 12)),
                ReactionParticipant("user:2", "Bob", AvatarPhoto(21, 22))
            )
        )
        val emoji = MutableStateFlow<CustomEmoji?>(null)
        val downloads = mutableListOf<Int>()
        val actions = mutableListOf<String>()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val description = app.getString(R.string.chat_reaction_description, reaction.emoji, reaction.count)
        val longClickLabel = app.getString(R.string.chat_reaction_participants)
        compose.setContent {
            BeyGramTheme(design = designFor(style.value)) {
                MessageReactionChips(
                    reactions = listOf(reaction),
                    observeCustomEmoji = { emoji },
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = { downloads += it },
                    onToggle = { actions += "toggle" },
                    onViewParticipants = if (showParticipants.value) ({ actions += "participants" }) else null
                )
            }
        }

        for (design in DesignStyle.entries) {
            compose.runOnIdle { style.value = design }
            val chip = compose.onNodeWithContentDescription(description)
            chip.assertIsSelected()
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            assertEquals(longClickLabel, chip.fetchSemanticsNode().config[SemanticsActions.OnLongClick].label)
            chip.performTouchInput { click() }
            chip.performTouchInput { longClick() }
            chip.performSemanticsAction(SemanticsActions.OnClick)
            chip.performSemanticsAction(SemanticsActions.OnLongClick)
        }
        compose.runOnIdle {
            assertEquals(listOf(11, 21), downloads)
            assertEquals(List(DesignStyle.entries.size) { listOf("toggle", "participants", "toggle", "participants") }.flatten(), actions)
            showParticipants.value = false
        }
        compose.onNodeWithContentDescription(description)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
    }

    @Test
    fun passiveContextCopyKeepsReactionReadableWithoutAdvertisingDeadActions() {
        val reaction = MessageReaction(emoji = "👍", count = 3, isChosen = true)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val description = app.getString(R.string.chat_reaction_description, reaction.emoji, reaction.count)
        val emoji = MutableStateFlow<CustomEmoji?>(null)
        val actions = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme(design = designFor(DesignStyle.Default)) {
                MessageReactionChips(
                    reactions = listOf(reaction),
                    observeCustomEmoji = { emoji },
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                    onToggle = { actions += "toggle" },
                    onViewParticipants = { actions += "participants" },
                    interactive = false
                )
            }
        }

        val chip = compose.onNodeWithContentDescription(description)
        chip.assertIsSelected()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
    }
}
