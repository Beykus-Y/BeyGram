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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageReaction
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h780dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MessageContextFallbackReactionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun chosenFooterReactionStaysInScrollableFallbackBubbleAt320Dp() {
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

        compose.mainClock.autoAdvance = false
        compose.setContent {
            val density = LocalDensity.current
            var openedState by remember { mutableStateOf(false) }
            var foregroundVisible by remember { mutableStateOf(false) }
            var anchor by remember { mutableStateOf<Rect?>(null) }
            var paneBounds by remember { mutableStateOf<Rect?>(null) }
            val composerBounds = paneBounds?.let { bounds ->
                with(density) { Rect(bounds.left, bounds.top + 360.dp.toPx(), bounds.right, bounds.bottom) }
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
                    LazyColumn(Modifier.fillMaxSize()) {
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
                            onForegroundVisible = { foregroundVisible = it },
                            actions = MessageContextCallbacks(
                                capabilities = MessageCapabilities(canReply = true, canCopy = true, canForward = true),
                                error = null,
                                reactionOptions = emptyList(),
                                chosenReactions = setOf(reaction.option),
                                canPin = false,
                                isPinned = false,
                                onClose = { openedState = false },
                                onRetry = {},
                                onReply = {},
                                onCopy = {},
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
        compose.runOnIdle {
            val composerTop = with(compose.density) { pane.top + 360.dp.toPx() }
            val shortViewport = computeMessageContextViewport(
                pane,
                pane,
                Rect(pane.left, composerTop, pane.right, pane.bottom),
            )
            assertEquals("fixture uses a 320 dp pane", 320f, with(compose.density) { pane.width.toDp().value }, 0f)
            assertTrue("the long source message exceeds the short history area", sourceAnchor.height > shortViewport.height)
            assertNull(
                "the original bubble cannot fit, so the production host must choose its scrollable fallback",
                computeMessageContextScene(sourceAnchor, shortViewport, 280, 140, 248, 8, false),
            )
        }

        val app = RuntimeEnvironment.getApplication()
        val description = app.getString(R.string.chat_reaction_description, "👍", 7)
        // B4 test-only diagnostics: the source row must already carry the chosen reaction, so a later miss can only
        // come from the popup copy or from the matcher scope around it.
        val sourceReaction = hasContentDescription(description) and hasAnyAncestor(hasTestTag("message-bubble:1"))
        val sourceReactionCount = compose.onAllNodes(sourceReaction, useUnmergedTree = true)
            .fetchSemanticsNodes(false).size
        println("B4 fallback reaction: source footer reactions before open = $sourceReactionCount")

        compose.onNode(hasTestTag("message-bubble:1"), useUnmergedTree = true).performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000L)
        compose.runOnIdle { assertTrue(opened) }

        val popupBubble = hasTestTag("message-bubble:1") and hasAnyAncestor(isPopup())
        val footerReaction = hasContentDescription(description) and hasAnyAncestor(popupBubble)

        println(popupReactionDiagnostics(description, sourceReactionCount))
        try {
            compose.onAllNodes(footerReaction, useUnmergedTree = true).assertCountEquals(1)
            compose.onNode(footerReaction, useUnmergedTree = true).assertIsSelected()
            compose.onNode(footerReaction, useUnmergedTree = true).assertIsNotDisplayed()

            val scrollableBubble = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy) and
                hasAnyAncestor(isPopup()) and hasAnyDescendant(hasTestTag("message-bubble:1"))
            compose.onNode(scrollableBubble, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> assertTrue(scroll(0f, 50_000f)) }

            compose.onAllNodes(footerReaction, useUnmergedTree = true).assertCountEquals(1)
            compose.onNode(footerReaction, useUnmergedTree = true).assertIsSelected().assertIsDisplayed()
        } catch (error: AssertionError) {
            // Keep the assertion failure, but attach the merged/unmerged roots, tags and bounds so the CI report
            // says whether the popup drew the reaction at all or the lookup used the wrong scope.
            throw AssertionError(error.message + "\n" + popupReactionDiagnostics(description, sourceReactionCount), error)
        }
    }

    private fun popupReactionDiagnostics(description: String, sourceReactionCount: Int): String = buildString {
        appendLine("B4 popup reaction diagnostics (source reactions before open = $sourceReactionCount)")
        appendLine(
            "counts: roots merged=${countOf(isRoot(), false)} unmerged=${countOf(isRoot(), true)}, " +
                "popups=${countOf(isPopup(), true)}, " +
                "message-bubble:1=${countOf(hasTestTag("message-bubble:1"), true)}, " +
                "expected-description=${countOf(hasContentDescription(description), true)}"
        )
        appendLine("merged roots:")
        appendLine(treeOf(isRoot(), false))
        appendLine("unmerged roots:")
        appendLine(treeOf(isRoot(), true))
        appendLine("unmerged message-bubble:1 subtrees:")
        appendLine(treeOf(hasTestTag("message-bubble:1"), true))
        appendLine("unmerged nodes with the expected reaction description:")
        appendLine(treeOf(hasContentDescription(description), true))
    }

    private fun countOf(matcher: SemanticsMatcher, unmerged: Boolean): Int = runCatching {
        compose.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes(false).size
    }.getOrElse { -1 }

    private fun treeOf(matcher: SemanticsMatcher, unmerged: Boolean): String = runCatching {
        compose.onAllNodes(matcher, useUnmergedTree = unmerged).printToString(Int.MAX_VALUE)
    }.getOrElse { "unavailable: ${it::class.java.simpleName}: ${it.message}" }
}
