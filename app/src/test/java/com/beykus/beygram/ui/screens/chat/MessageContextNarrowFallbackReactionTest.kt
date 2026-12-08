package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageReaction
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * An overheight message must retain its natural LazyColumn bubble when the context menu cannot fit beside a selected
 * copy. The context actions remain available without shrinking the message into a second, internally scrollable bubble.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h780dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MessageContextNarrowFallbackReactionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun overheightMessageKeepsItsNaturalBubbleInTheNarrowContextFallback() =
        assertNarrowContextFallback(composerTopDp = 360, shortCard = false)

    @Test
    fun overheightMessageInShortPaneKeepsReactionAndActionsReachable() =
        assertNarrowContextFallback(composerTopDp = 128, shortCard = true)

    private fun assertNarrowContextFallback(composerTopDp: Int, shortCard: Boolean) {
        val reaction = MessageReaction(emoji = "👍", count = 7, isChosen = true)
        val message = ChatMessage(
            id = 1L,
            chatId = 10L,
            text = List(42) { index ->
                "Selected message line $index keeps wrapping inside the narrow context viewport."
            }.joinToString("\n"),
            time = "18:41",
            isOutgoing = false,
            senderId = 1L,
            reactions = listOf(reaction),
        )
        val chat = ChatPreview(
            id = 10L, title = "Аня", initials = "А", lastMessage = UiText.Raw(""),
            lastMessageTime = "18:40", unreadCount = 0, avatarColorArgb = 0xFF3366CC
        )
        val file = MutableStateFlow(MediaFileState(id = 1))
        val emoji = MutableStateFlow<CustomEmoji?>(null)
        lateinit var sourceAnchor: Rect
        lateinit var pane: Rect
        var opened = false
        var foregroundReported = false
        var copied = false
        var pickedReaction = false

        compose.setContent {
            val density = LocalDensity.current
            var openedState by remember { mutableStateOf(false) }
            var foregroundVisible by remember { mutableStateOf(false) }
            var anchor by remember { mutableStateOf<Rect?>(null) }
            var paneBounds by remember { mutableStateOf<Rect?>(null) }
            val composerBounds = paneBounds?.let { bounds ->
                with(density) { Rect(bounds.left, bounds.top + composerTopDp.dp.toPx(), bounds.right, bounds.bottom) }
            }
            val design = remember { designFor(DesignStyle.Default, GlassQuality.Balanced, NavigationPlacement.Pinned) }
            BeyGramTheme(design = design) {
                Box(
                    Modifier.fillMaxSize().onGloballyPositioned { coordinates ->
                        val bounds = coordinates.mediaScreenBounds()
                        if (bounds != null) {
                            pane = bounds
                            paneBounds = bounds
                        }
                    }
                ) {
                    LazyColumn(Modifier.fillMaxSize().testTag("timeline")) {
                        item {
                            MessageBubble(
                                message = message,
                                observeFile = { file },
                                onDownloadFile = {},
                                onOpen = {},
                                onReaction = { _, _ -> },
                                observeCustomEmoji = { emoji },
                                onActions = { opened = true; openedState = true },
                                hideForContextScene = foregroundVisible,
                                onBubblePositioned = { coordinates ->
                                    coordinates.messageContextAnchorBounds()?.let { bounds ->
                                        sourceAnchor = bounds
                                        anchor = bounds
                                    }
                                },
                            )
                        }
                    }
                    if (openedState) {
                        MessageContextSceneHost(
                            chat = chat,
                            message = message,
                            isRead = true,
                            senderHeader = false,
                            anchorBounds = anchor,
                            paneBounds = paneBounds,
                            composerBounds = composerBounds,
                            quoteMaxLength = 1024,
                            observeFile = { file },
                            onDownloadFile = {},
                            observeCustomEmoji = { emoji },
                            onQuoteFragment = {},
                            onCopyFragment = {},
                            onForegroundVisible = { foregroundVisible = it; foregroundReported = it },
                            actions = MessageContextCallbacks(
                                capabilities = MessageCapabilities(canReply = !shortCard, canCopy = true, canForward = true),
                                error = null,
                                reactionOptions = if (shortCard) listOf(reaction.option) else emptyList(),
                                onQuickReaction = if (shortCard) { _ -> pickedReaction = true } else null,
                                chosenReactions = setOf(reaction.option),
                                canPin = false,
                                isPinned = false,
                                onClose = { opened = false; openedState = false },
                                onRetry = {},
                                onReply = {},
                                onCopy = { copied = true },
                                onEdit = {},
                                onDelete = {},
                                onTogglePin = {},
                            ),
                        )
                    }
                }
            }
        }

        compose.waitForIdle()
        val sourceBounds = compose.onNodeWithTag("message-bubble:1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val sourceTime = compose.onNodeWithText("18:41", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        compose.runOnIdle {
            val composerTop = with(compose.density) { pane.top + composerTopDp.dp.toPx() }
            val viewport = computeMessageContextViewport(
                pane,
                pane,
                Rect(pane.left, composerTop, pane.right, pane.bottom),
            )
            assertEquals("fixture uses a 320 dp pane", 320f, with(compose.density) { pane.width.toDp().value }, 0f)
            assertTrue("the long source message exceeds the shortened history viewport", sourceAnchor.height > viewport.height)
            assertTrue(
                "the whole bubble cannot fit beside the context menu",
                computeMessageContextScene(sourceAnchor, viewport, 280, 140, 248, 8, false) == null,
            )
        }

        compose.onNode(hasTestTag("message-bubble:1"), useUnmergedTree = true).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(opened) }

        assertTrue("an overheight fallback keeps the original timeline row visible", !foregroundReported)
        val popupBubble = hasTestTag("message-bubble:1") and hasAnyAncestor(isPopup())
        compose.onNode(popupBubble, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("message-bubble:1", useUnmergedTree = true).assertIsDisplayed()
        val sourceAfter = compose.onNodeWithTag("message-bubble:1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val timeAfter = compose.onNodeWithText("18:41", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(sourceBounds.height, sourceAfter.height, 1f)
        assertEquals(sourceTime.bottom - sourceBounds.top, timeAfter.bottom - sourceAfter.top, 1f)

        val description = RuntimeEnvironment.getApplication().getString(R.string.chat_reaction_description, "👍", 7)
        val footerReaction = hasContentDescription(description) and hasAnyAncestor(hasTestTag("message-bubble:1"))
        compose.onAllNodes(footerReaction, useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(footerReaction, useUnmergedTree = true)
            .assertIsSelected()

        compose.onAllNodes(footerReaction, useUnmergedTree = true).assertCountEquals(1)
        val copyDescription = RuntimeEnvironment.getApplication().getString(R.string.message_action_copy_text)
        val copyAction = compose.onNode(hasText(copyDescription) and hasAnyAncestor(isPopup()))
        if (shortCard) {
            copyAction.assertIsDisplayed().performClick()
            compose.runOnIdle { assertTrue("The primary action is immediately accessible", copied) }

            val scroller = compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                    hasAnyAncestor(isPopup()),
            )
            val range = scroller.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            val before = range.value()
            scroller.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
                scroll(0f, range.maxValue() - before)
            }
            compose.waitForIdle()
            val after = scroller.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("The compact card, not the message, scrolls: $before to $after", after > before)
            val quickReaction = RuntimeEnvironment.getApplication()
                .getString(R.string.chat_reaction_remove_description, "👍")
            compose.onNode(hasContentDescription(quickReaction) and hasAnyAncestor(isPopup()))
                .assertIsDisplayed().performClick()
            compose.runOnIdle { assertTrue("The quick reaction remains accessible after scrolling", pickedReaction) }
            return
        }
        compose.onNode(hasText(copyDescription) and hasAnyAncestor(isPopup()), useUnmergedTree = true)
            .assertIsDisplayed()

        // This footer lies below the deliberately short history viewport. It remains in the outer timeline row,
        // not an inner bubble scroller; dismiss the modal menu and reach it through normal chat scrolling.
        pressBack()
        compose.waitForIdle()
        compose.onNode(hasText(copyDescription) and hasAnyAncestor(isPopup()), useUnmergedTree = true)
            .assertDoesNotExist()
        compose.onNodeWithTag("timeline").performScrollToNode(footerReaction)
        compose.waitForIdle()
        compose.onNode(footerReaction, useUnmergedTree = true)
            .assertIsSelected()
            .assertIsDisplayed()
    }
}
