package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import android.view.View
import android.view.WindowManager
import android.widget.Magnifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.BotButton
import com.beykus.beygram.domain.model.BotButtonKind
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.MessageTranslation
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.media.bgwave.BgWaveLink
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import com.github.takahirom.roborazzi.captureRoboImage

/**
 * The context scene through the contract ChatScreen actually uses. Each case renders [MessageContextSceneHost] with a
 * chat and a message, so an eligibility or wiring regression in the chat screen fails here, not only in an isolated
 * popup that was assembled by the test itself.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "en-rUS-w360dp-h780dp-xhdpi",
    application = Application::class,
    shadows = [SceneHostMagnifierShadow::class]
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MessageContextSceneHostTest(private val style: DesignStyle) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = DesignStyle.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createComposeRule()

    private lateinit var quoteLabel: String
    private lateinit var replyLabel: String
    private lateinit var copyTextLabel: String
    private var quote: SelectedMessageQuote? = null
    private var copied: String? = null
    private var closed = false
    private var sourceBubbleBounds: Rect? = null
    private var sourceTimeBounds: Rect? = null
    private var sourceTranslationBounds: Rect? = null
    private val quickReaction = ReactionOption("👍")
    private val editor get() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsActions.SetSelection),
        useUnmergedTree = true
    )

    private fun privateChat() = ChatPreview(
        id = 1L, title = "Аня", initials = "А", lastMessage = UiText.Raw("Привет"),
        lastMessageTime = "18:40", unreadCount = 0, avatarColorArgb = 0xFF3366CC
    )

    private fun groupChat() = privateChat().copy(title = "Команда", isGroup = true)

    private fun channelChat() = privateChat().copy(title = "Канал", isChannel = true)

    private fun savedMessages() = privateChat().copy(title = "Избранное", isSavedMessages = true)

    private fun textMessage(text: String = "Repeat repeat repeat", entities: List<MessageTextEntity> = emptyList()) =
        ChatMessage(id = 1L, chatId = 1L, text = text, time = "18:41", isOutgoing = false, senderId = 1L, entities = entities)

    private fun waveMessage(): ChatMessage {
        val link = BgWaveLink.HTTPS_PREFIX + "abc"
        return textMessage(link).copy(entities = listOf(MessageTextEntity(0, link.length, TextStyleKind.Url, link)))
    }

    /**
     * A private chat is wave *capable*, not a BG Wave card: an ordinary message must still reach the scene. This is the
     * regression that made every one-to-one chat fall back to the compact menu.
     */
    @Test fun anOrdinaryPrivateChatMessageOpensTheScene() {
        assertTrue(isWaveChat(privateChat()))
        open(privateChat(), textMessage())
        editor.assertIsDisplayed()
        compose.onNodeWithText(quoteLabel).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h780dp-xhdpi", fontScale = 1.35f)
    fun anchoredSelectedBubbleKeepsItsNaturalGeometryWithoutInnerScrollingAndDismisses() {
        val text = List(5) { "Selected text wraps on a narrow display" }
            .joinToString("\n")
        open(privateChat(), textMessage(text), captureSourceGeometry = true)

        val sourceBubble = requireNotNull(sourceBubbleBounds)
        val sourceTime = requireNotNull(sourceTimeBounds)
        // This fixture has no composer-limited viewport, so the full measured bubble fits. Keep the normal anchored
        // preview path distinct from the true over-height fallback covered by MessageContextNarrowFallbackReactionTest.
        val popupBubbleMatcher = hasTestTag("message-bubble:1") and hasAnyAncestor(isPopup())
        val popupBubble = compose.onNode(popupBubbleMatcher, useUnmergedTree = true).assertIsDisplayed()
        val popupBounds = popupBubble.fetchSemanticsNode().boundsInRoot
        assertEquals(sourceBubble.width, popupBounds.width, 1f)
        // Text and read-only BasicTextField have a measured 2dp font-metric difference in Robolectric. Keep this
        // tolerance below a line of text; full text semantics, timestamp alignment, and no inner scroll remain strict.
        assertEquals(sourceBubble.height, popupBounds.height, 5f)
        editor.assert(hasText(text))
        val popupTime = compose.onNode(hasText("18:41") and hasAnyAncestor(isPopup()), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(sourceTime.bottom - sourceBubble.top, popupTime.bottom - popupBounds.top, 5f)
        // Source and lifted preview coexist in separate Compose roots while the menu is open.
        // Match the source explicitly, rather than relying on whichever root is enumerated first.
        val outsidePopup = !hasAnyAncestor(isPopup())
        val sourceAfter = compose.onNode(
            hasTestTag("message-bubble:1") and outsidePopup,
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        val timeAfter = compose.onNode(
            hasText("18:41") and outsidePopup,
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        assertEquals(sourceBubble.width, sourceAfter.width, 1f)
        assertEquals(sourceBubble.height, sourceAfter.height, 1f)
        assertEquals(sourceTime.bottom - sourceBubble.top, timeAfter.bottom - sourceAfter.top, 2f)
        compose.onNodeWithText(quoteLabel).assertIsDisplayed()
        val scrollAction = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        // The regression lived on the wrapping Box, not only inside the copied bubble.
        val scrollAroundBubble = scrollAction and hasAnyAncestor(isPopup()) and (
            popupBubbleMatcher or hasAnyAncestor(popupBubbleMatcher) or hasAnyDescendant(popupBubbleMatcher)
        )
        compose.onAllNodes(scrollAroundBubble, useUnmergedTree = true).assertCountEquals(0)
        pressBack()
        compose.waitForIdle()
        compose.onNode(popupBubbleMatcher, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun liftedBotMessageRetainsItsKeyboardRowsWithoutActivatingThem() {
        val first = "First bot action"
        val second = "Second bot action"
        val message = textMessage("A bot message").copy(
            inlineKeyboard = listOf(
                listOf(BotButton(first, BotButtonKind.Callback)),
                listOf(BotButton(second, BotButtonKind.Callback))
            )
        )
        open(privateChat(), message, captureSourceGeometry = true)

        val inPopup = hasAnyAncestor(isPopup())
        val tag = hasTestTag("message-bubble:1")
        val source = compose.onNode(tag and !inPopup, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lifted = compose.onNode(tag and inPopup, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(requireNotNull(sourceBubbleBounds).height, lifted.height, 1f)
        assertEquals(source.width, lifted.width, 1f)
        for (label in listOf(first, second)) {
            val sourceLabel = compose.onNode(hasText(label) and !inPopup)
                .fetchSemanticsNode().boundsInRoot
            val liftedLabel = compose.onNode(hasText(label) and inPopup)
                .assertIsDisplayed().assertIsNotEnabled().fetchSemanticsNode().boundsInRoot
            assertEquals(sourceLabel.height, liftedLabel.height, 1f)
            assertEquals(
                sourceLabel.bottom - source.bottom,
                liftedLabel.bottom - lifted.bottom,
                1f
            )
        }
        compose.onNodeWithText(quoteLabel).assertIsDisplayed()
    }

    @Test fun liftedTranslatedBubbleRetainsTranslationAndTimestampPlacement() {
        val message = textMessage("A long message that wraps across multiple lines in the timeline. ".repeat(3))
            .copy(time = "18:41")
        val translated = "The translated text stays beneath the source in the lifted message."
        val translation = TranslationUiState.Ready(MessageTranslation(translated, "en"))
        open(privateChat(), message, captureSourceGeometry = true, translation = translation)

        val sourceBubble = requireNotNull(sourceBubbleBounds)
        val sourceTime = requireNotNull(sourceTimeBounds)
        val sourceTranslation = requireNotNull(sourceTranslationBounds)
        val inPopup = hasAnyAncestor(isPopup())
        val liftedTranslation = compose.onNode(hasText(translated) and inPopup, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val liftedBubble = compose.onNode(hasTestTag("message-bubble:1") and inPopup, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val liftedTime = compose.onNode(hasText("18:41") and inPopup, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(sourceTranslation.width, liftedTranslation.width, 1f)
        assertEquals(sourceTranslation.height, liftedTranslation.height, 1f)
        // The metadata must still follow the translation, not fall back to the last line of the source.
        assertEquals(sourceTime.bottom - sourceTranslation.bottom, liftedTime.bottom - liftedTranslation.bottom, 1f)
        // The selectable source TextField sits above this part of the bubble. On xhdpi the CI fixture measured
        // a uniform 6 px shift from its text metrics, so bound the whole-block shift to 3 dp, not a whole line.
        assertEquals(
            sourceTime.bottom - sourceBubble.top, liftedTime.bottom - liftedBubble.top,
            with(compose.density) { 3.dp.toPx() },
        )
    }

    @Test fun aVideoNoteKeepsItsSquareFrameWhenLiftedIntoTheContextScene() {
        val note = textMessage("").copy(media = MessageMedia(MediaKind.VideoNote, fileId = 71, durationSeconds = 16))
        open(privateChat(), note)
        val lifted = compose.onNode(
            hasTestTag("message-bubble:1") and hasAnyAncestor(isPopup()),
            useUnmergedTree = true
        )
        lifted.assertIsDisplayed()
        if (java.lang.Boolean.getBoolean("roborazzi.test.compare")) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/context-video-note-${style.name.lowercase()}.png")
        }
        val frame = compose.onNode(
            hasTestTag("video-note-frame:71") and hasAnyAncestor(isPopup()),
            useUnmergedTree = true
        )
        frame.assertIsDisplayed()
        val bounds = frame.fetchSemanticsNode().boundsInRoot
        assertEquals("video note media frame must stay square in the lifted scene", bounds.width, bounds.height, 1f)
    }

    @Test fun longPressingAWordInAPrivateChatQuotesTheExactFragment() {
        open(privateChat(), textMessage())
        editor.performTouchInput { longClick(Offset(9f, center.y)) }
        compose.onNodeWithText(quoteLabel).performTouchInput { click() }
        compose.runOnIdle { assertEquals(SelectedMessageQuote("Repeat", 0), quote) }
        editor.assertDoesNotExist()
    }

    @Test fun theQuotedFragmentCarriesItsEntitiesAndUtf16Offset() {
        val text = "Привет мир, повтор"
        val bold = MessageTextEntity(0, 6, TextStyleKind.Bold)
        open(privateChat(), textMessage(text, listOf(bold)))
        val layout = compose.runOnIdle { editor.fetchSemanticsNode() }
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val read = layout.config[SemanticsActions.GetTextLayoutResult]
        compose.runOnIdle { check(read.action?.invoke(results) == true) }
        val line = results.single()
        val secondWordStart = line.getHorizontalPosition(7, true)
        editor.performTouchInput { longClick(Offset(secondWordStart + 10f, center.y)) }
        compose.onNodeWithText(quoteLabel).performTouchInput { click() }
        compose.runOnIdle {
            val fragment = requireNotNull(quote)
            assertEquals("мир", fragment.text)
            assertEquals(7, fragment.position)
            assertTrue(fragment.entities.isEmpty())
        }
    }

    @Test fun customEmojiSelectionCopiesOriginalUtf16Text() {
        val family = "👨‍👩‍👧‍👦"
        val source = "before $family after"
        val emojiStart = source.indexOf(family)
        val customEmoji = MessageTextEntity(emojiStart, family.length, TextStyleKind.CustomEmoji, "42")
        val message = textMessage(source, listOf(customEmoji))

        open(privateChat(), message)
        selectAllText(source)
        compose.onNodeWithText(copyTextLabel).performClick()
        compose.runOnIdle { assertEquals(source, copied) }
        editor.assertDoesNotExist()
    }

    @Test fun customEmojiSelectionQuotesOriginalUtf16TextAndEntity() {
        val family = "👨‍👩‍👧‍👦"
        val source = "before $family after"
        val emojiStart = source.indexOf(family)
        val customEmoji = MessageTextEntity(emojiStart, family.length, TextStyleKind.CustomEmoji, "42")
        val message = textMessage(source, listOf(customEmoji))

        open(privateChat(), message)
        selectAllText(source)
        compose.onNodeWithText(quoteLabel).performClick()
        compose.runOnIdle {
            val fragment = requireNotNull(quote)
            assertEquals(source, fragment.text)
            assertEquals(0, fragment.position)
            assertEquals(listOf(customEmoji), fragment.entities)
        }
        editor.assertDoesNotExist()
    }

    private fun selectAllText(source: String) {
        editor.performSemanticsAction(SemanticsActions.SetSelection) { setSelection ->
            assertTrue(setSelection(0, source.length, true))
        }
    }

    @Test fun draggingASelectionHandleExtendsTheQuotedRange() {
        open(privateChat(), textMessage())
        editor.performTouchInput { longClick(Offset(9f, center.y)) }
        val endHandle = compose.onNode(
            SemanticsMatcher("native end selection handle") { node ->
                node.config.any { (key, value) ->
                    key.name == "SelectionHandleInfo" && value.toString().contains("SelectionEnd")
                }
            },
            useUnmergedTree = true
        )
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val readLayout = editor.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        compose.runOnIdle { check(readLayout.action?.invoke(results) == true) }
        val layout = results.single()
        val distance = layout.getHorizontalPosition(13, true) - layout.getHorizontalPosition(6, true)
        endHandle.performTouchInput { swipe(center, center + Offset(distance, 0f)) }
        compose.onNodeWithText(quoteLabel).performTouchInput { click() }
        compose.runOnIdle {
            val fragment = requireNotNull(quote)
            assertEquals("Repeat repeat", fragment.text)
            assertEquals(0, fragment.position)
        }
    }

    @Test fun tappingTheMessageBodyKeepsTheSceneOpen() {
        open(privateChat(), textMessage())
        editor.performTouchInput { click() }
        editor.assertIsDisplayed()
        // The passive copy is not a second row: a tap on the bubble must not select, reply or dismiss.
        compose.onNode(hasTestTag("message-bubble:1") and hasAnyAncestor(isPopup()), useUnmergedTree = true)
            .performTouchInput { click(Offset(3f, center.y)) }
        editor.assertIsDisplayed()
    }

    @Test fun tappingOutsideTheMessageAndTheMenuClosesTheScene() {
        open(privateChat(), textMessage())
        val origin = editor.fetchSemanticsNode().boundsInRoot.topLeft
        editor.performTouchInput { click(Offset(4f, 4f) - origin) }
        editor.assertDoesNotExist()
        assertTrue(closed)
    }

    @Test fun aPrivateChatStillQuotesWithAnOutgoingMessage() {
        open(privateChat(), textMessage().copy(isOutgoing = true, senderId = 0L))
        editor.assertIsDisplayed()
        editor.performTouchInput { longClick(Offset(9f, center.y)) }
        compose.onNodeWithText(quoteLabel).performTouchInput { click() }
        compose.runOnIdle { assertEquals("Repeat", requireNotNull(quote).text) }
    }

    @Test
    fun groupsKeepTheScene() {
        open(groupChat(), textMessage())
        editor.assertIsDisplayed()
        compose.onNodeWithText(quoteLabel).assertIsDisplayed()
    }

    @Test
    fun channelsKeepTheScene() {
        open(channelChat(), textMessage())
        editor.assertIsDisplayed()
        compose.onNodeWithText(quoteLabel).assertIsDisplayed()
    }

    @Test
    fun savedMessagesKeepTheScene() {
        open(savedMessages(), textMessage())
        editor.assertIsDisplayed()
        compose.onNodeWithText(quoteLabel).assertIsDisplayed()
    }

    @Test
    fun aSecretChatKeepsTheCompactFallback() {
        open(privateChat().copy(isSecret = true), textMessage())
        editor.assertDoesNotExist()
        compose.onNodeWithText(quoteLabel).assertDoesNotExist()
        compose.onNodeWithText(replyLabel).assertIsDisplayed()
    }

    @Test
    fun aProtectedChatKeepsTheCompactFallback() {
        open(privateChat().copy(hasProtectedContent = true), textMessage())
        editor.assertDoesNotExist()
        compose.onNodeWithText(quoteLabel).assertDoesNotExist()
    }

    @Test fun aWaveCardNeverBecomesSelectableText() {
        assertFalse(messageContextSceneEligible(privateChat(), waveMessage(), capabilities()))
        open(privateChat(), waveMessage())
        editor.assertDoesNotExist()
        // The hidden invitation link must not be duplicated into the scene as plain text.
        compose.onNode(
            hasText(BgWaveLink.HTTPS_PREFIX + "abc") and hasAnyAncestor(isPopup()),
            useUnmergedTree = true
        ).assertDoesNotExist()
    }

    @Test fun viewOnceSpoilerAndSelfDestructingMessagesStayOut() {
        val viewOnce = textMessage().copy(selfDestruct = com.beykus.beygram.domain.model.MessageSelfDestruct.Immediately)
        val spoiler = textMessage().copy(entities = listOf(MessageTextEntity(0, 6, TextStyleKind.Spoiler)))
        val selfDestruct = textMessage().copy(selfDestruct = com.beykus.beygram.domain.model.MessageSelfDestruct.Timer(30))
        listOf(viewOnce, spoiler, selfDestruct).forEach { message ->
            assertFalse(messageContextSceneEligible(privateChat(), message, capabilities()))
        }
    }

    @Test fun mediaDoesNotLiftBeforeALateDenialOrAfterAFailedLookup() {
        val media = textMessage().copy(media = MessageMedia(kind = MediaKind.Photo, fileId = 7))
        val chat = privateChat()
        assertEquals(ContextScenePresentation.AwaitingMediaRights, contextScenePresentation(chat, media, null, false))
        assertEquals(
            ContextScenePresentation.Compact,
            contextScenePresentation(chat, media, capabilities(canCopy = false, canForward = false), false)
        )
        assertEquals(ContextScenePresentation.Compact, contextScenePresentation(chat, media, null, true))
        assertEquals(
            ContextScenePresentation.Compact,
            contextScenePresentation(chat.copy(hasProtectedContent = true), media, null, false)
        )
    }

    @Test fun confirmedAllowedMediaOpensLiftedAndTextDoesNotWaitForMediaRights() {
        val chat = privateChat()
        val message = textMessage()
        val media = message.copy(media = MessageMedia(kind = MediaKind.Photo, fileId = 7))
        assertEquals(ContextScenePresentation.AwaitingMediaRights, contextScenePresentation(chat, media, null, false))
        assertEquals(
            ContextScenePresentation.Lifted,
            contextScenePresentation(chat, media, capabilities(canCopy = false, canForward = true), false)
        )
        assertEquals(
            ContextScenePresentation.Lifted,
            contextScenePresentation(chat, media, capabilities(canCopy = true, canForward = false), false)
        )
        assertEquals(ContextScenePresentation.Lifted, contextScenePresentation(chat, message, null, false))
    }

    @Test fun allowedAfterTheShortWaitUpdatesRightsButDoesNotLiftTheAlreadyVisibleMenu() {
        val chat = privateChat()
        val media = textMessage().copy(media = MessageMedia(kind = MediaKind.Photo, fileId = 7))
        val rights = mutableStateOf<MessageCapabilities?>(null)
        var shown: ContextScenePresentation? = null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val current = rememberContextScenePresentation(chat, media, rights.value, false)
            SideEffect { shown = current }
        }

        compose.runOnIdle { assertEquals(ContextScenePresentation.AwaitingMediaRights, shown) }
        compose.mainClock.advanceTimeBy(MEDIA_CONTEXT_RIGHTS_WAIT_MS + 2 * 16)
        compose.runOnIdle {
            assertEquals(ContextScenePresentation.Compact, shown)
            rights.value = capabilities()
        }
        compose.mainClock.advanceTimeBy(32L)
        compose.runOnIdle { assertEquals(ContextScenePresentation.Compact, shown) }
    }

    @Test fun retryAfterAnErrorDoesNotHideTheCompactMenuWhileWaitingAgain() {
        val chat = privateChat()
        val media = textMessage().copy(media = MessageMedia(kind = MediaKind.Photo, fileId = 7))
        val failed = mutableStateOf(true)
        val rights = mutableStateOf<MessageCapabilities?>(null)
        var shown: ContextScenePresentation? = null
        compose.setContent {
            val current = rememberContextScenePresentation(chat, media, rights.value, failed.value)
            SideEffect { shown = current }
        }

        compose.runOnIdle {
            assertEquals(ContextScenePresentation.Compact, shown)
            failed.value = false
        }
        compose.runOnIdle {
            assertEquals(ContextScenePresentation.Compact, shown)
            rights.value = capabilities()
        }
        compose.runOnIdle { assertEquals(ContextScenePresentation.Compact, shown) }
    }

    @Test fun textWithoutCopyRightsStillOpensTheSceneButCannotSelect() {
        open(privateChat(), textMessage(), capabilities(canCopy = false))
        editor.assertDoesNotExist()
        compose.onNodeWithText(quoteLabel).assertDoesNotExist()
        compose.onNodeWithText(replyLabel).assertIsDisplayed()
    }

    @Test fun passiveContextReactionStaysReadableWithoutADeadButtonAction() {
        val reaction = com.beykus.beygram.domain.model.MessageReaction("👍", 3, isChosen = true)
        val message = textMessage().copy(reactions = listOf(reaction))
        open(privateChat(), message)
        val description = RuntimeEnvironment.getApplication().getString(
            R.string.chat_reaction_description, reaction.emoji, reaction.count
        )
        compose.onNode(
            hasContentDescription(description) and hasAnyAncestor(isPopup()),
            useUnmergedTree = true
        ).assertIsDisplayed()
            .assertIsSelected()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
    }

    @Test fun reactionCatalogSearchAndCollapseKeepTheMessageInTheSameScene() {
        val message = textMessage()
        open(privateChat(), message, withReactionCatalog = true)
        val context = RuntimeEnvironment.getApplication()
        val search = context.getString(R.string.chat_reaction_search)
        compose.onNodeWithContentDescription(context.getString(R.string.message_action_react)).performClick()
        compose.onNode(hasText(message.text) and hasAnyAncestor(isPopup()), useUnmergedTree = true).assertIsDisplayed()

        val allowed = context.getString(R.string.chat_reaction_pick_description, quickReaction.emoji)
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isPopup())).assertDoesNotExist()
        compose.onNodeWithText(search).assertIsDisplayed().performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isPopup())).performTextInput(quickReaction.emoji)
        compose.onAllNodesWithContentDescription(allowed).assertCountEquals(1)

        compose.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        compose.onNodeWithText(search).assertDoesNotExist()
        compose.onNodeWithText(replyLabel).assertIsDisplayed()
        assertFalse(closed)
    }

    private fun capabilities(canCopy: Boolean = true, canForward: Boolean = true) =
        MessageCapabilities(canReply = true, canCopy = canCopy, canForward = canForward)

    private fun reset() {
        quote = null
        copied = null
        closed = false
        sourceBubbleBounds = null
        sourceTimeBounds = null
        sourceTranslationBounds = null
    }

    private fun open(
        chat: ChatPreview,
        message: ChatMessage,
        capabilities: MessageCapabilities? = capabilities(),
        withReactionCatalog: Boolean = false,
        captureSourceGeometry: Boolean = false,
        translation: TranslationUiState? = null
    ) {
        reset()
        val file = MutableStateFlow(MediaFileState(id = 1))
        val emoji = MutableStateFlow<CustomEmoji?>(null)
        compose.setContent {
            var opened by remember { mutableStateOf(false) }
            var reactionsExpanded by remember { mutableStateOf(false) }
            var anchor by remember { mutableStateOf<Rect?>(null) }
            val context = LocalContext.current
            quoteLabel = context.getString(R.string.chat_quote_action)
            replyLabel = context.getString(R.string.message_action_reply)
            copyTextLabel = context.getString(R.string.message_action_copy_text)
            val design = remember { designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned) }
            BeyGramTheme(design = design) {
                Box(Modifier.fillMaxSize().padding(top = 180.dp)) {
                    MessageBubble(
                        message = message,
                        observeFile = { file },
                        onDownloadFile = {},
                        onOpen = {},
                        onReaction = { _, _ -> },
                        observeCustomEmoji = { emoji },
                        // The chat screen passes the account exactly for the chats that can carry a BG Wave card.
                        waveAccountId = "acc".takeIf { isWaveChat(chat) },
                        translation = translation,
                        inlineContent = { InlineBotButtonRows(message, enabled = true) {} },
                        onActions = { opened = true },
                        // Mirror the chat timeline: the scene anchor is the full measured bubble, not the
                        // clipped slice that boundsInWindow() leaves at the history edges.
                        onBubblePositioned = { anchor = it.messageContextAnchorBounds() }
                    )
                    if (opened) MessageContextSceneHost(
                        chat = chat,
                        message = message,
                        translation = translation,
                        isRead = true,
                        senderHeader = false,
                        anchorBounds = anchor,
                        paneBounds = null,
                        composerBounds = null,
                        quoteMaxLength = 1024,
                        observeFile = { file },
                        onDownloadFile = {},
                        observeCustomEmoji = { emoji },
                        onQuoteFragment = { quote = it; opened = false },
                        onCopyFragment = { copied = it; opened = false },
                        onForegroundVisible = {},
                        actions = MessageContextCallbacks(
                            capabilities = capabilities,
                            error = null,
                            reactionOptions = listOf(quickReaction),
                            chosenReactions = emptySet(),
                            canPin = false,
                            isPinned = false,
                            onClose = { closed = true; opened = false },
                            onRetry = {},
                            onReply = {},
                            onCopy = {},
                            onEdit = {},
                            onDelete = {},
                            onTogglePin = {},
                            onQuickReaction = { opened = false },
                            reactionsExpanded = reactionsExpanded,
                            onReactions = if (withReactionCatalog) { { reactionsExpanded = !reactionsExpanded } } else null
                        )
                    )
                }
            }
        }
        compose.waitForIdle()
        if (captureSourceGeometry) {
            sourceBubbleBounds = compose.onNodeWithTag("message-bubble:${message.id}", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            sourceTimeBounds = compose.onNodeWithText(message.time, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            sourceTranslationBounds = (translation as? TranslationUiState.Ready)?.translation?.text?.let { text ->
                compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            }
        }
        val longPressTarget = if (message.inlineKeyboard.isEmpty()) {
            compose.onNode(hasTestTag("message-bubble:1"), useUnmergedTree = true)
        } else {
            // Long press the actual message body, not the interactive bot button beneath it.
            compose.onNodeWithText(message.text, useUnmergedTree = true)
        }
        longPressTarget.performTouchInput { longClick() }
        // Robolectric does not deliver a window-focus callback to attached Popup windows, and a read-only text field
        // opens its selection session only in a focused window.
        compose.runOnIdle { focusPopupWindows() }
    }

    private fun focusPopupWindows() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val shadow = org.robolectric.Shadows.shadowOf(manager) as org.robolectric.shadows.ShadowWindowManagerImpl
        shadow.views.forEach { view ->
            if (view.rootView === view) view.dispatchWindowFocusChanged(true)
        }
    }
}

// Robolectric lacks the native Surface used by Magnifier's separate window.
@Implements(Magnifier::class)
class SceneHostMagnifierShadow {
    @Implementation
    protected fun show(sourceX: Float, sourceY: Float) = Unit

    @Implementation
    protected fun show(sourceX: Float, sourceY: Float, windowX: Float, windowY: Float) = Unit

    @Implementation
    protected fun update() = Unit

    @Implementation
    protected fun dismiss() = Unit
}
