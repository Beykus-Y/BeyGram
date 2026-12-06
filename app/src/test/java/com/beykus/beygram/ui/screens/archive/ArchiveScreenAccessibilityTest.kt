package com.beykus.beygram.ui.screens.archive

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.beykus.beygram.R
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ArchiveSettings
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w320dp-h640dp-xhdpi", application = Application::class)
class ArchiveScreenAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private val chat = ChatPreview(
        id = 7L,
        title = "Архивный чат",
        initials = "А",
        lastMessage = UiText.Raw("Привет"),
        lastMessageTime = "12:00",
        unreadCount = 2,
        avatarColorArgb = 0L,
        archiveOrder = 10L
    )

    @Test
    fun archivedRowOffersUnarchiveAndReadToTalkBack() {
        val context = RuntimeEnvironment.getApplication()
        val unarchiveLabel = context.getString(R.string.archive_action_unarchive)
        val readLabel = context.getString(R.string.archive_action_read)
        var unarchived = false
        var read = false

        compose.setContent {
            BeyGramTheme {
                ArchiveScreen(
                    chats = listOf(chat),
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                    onMarkRead = { read = true; true },
                    onUnarchive = { unarchived = true; true },
                    onBack = {},
                    onChatClick = {},
                    settings = ArchiveSettings(),
                    onSettingsChange = {}
                )
            }
        }
        compose.waitForIdle()

        val actions = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.CustomActions))
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.CustomActions] }

        assertTrue("unarchive must be reachable without dragging", actions.any { it.label == unarchiveLabel })
        assertTrue("mark read must be reachable without dragging", actions.any { it.label == readLabel })

        compose.runOnIdle { actions.first { it.label == unarchiveLabel }.action() }
        compose.waitForIdle()
        assertTrue(unarchived)

        compose.runOnIdle { actions.first { it.label == readLabel }.action() }
        compose.waitForIdle()
        assertTrue(read)
    }

    @Test
    fun tappingTheSettingLabelTogglesTheWholeRow() {
        val context = RuntimeEnvironment.getApplication()
        val settings = mutableStateOf(ArchiveSettings())

        compose.setContent {
            BeyGramTheme {
                ArchiveScreen(
                    chats = emptyList(),
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                    onMarkRead = { true },
                    onUnarchive = { true },
                    onBack = {},
                    onChatClick = {},
                    settings = settings.value,
                    onSettingsChange = { settings.value = it }
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.archive_setting_sound)).performScrollTo().performClick()
        compose.runOnIdle { assertTrue(settings.value.archiveSound) }
    }
}
