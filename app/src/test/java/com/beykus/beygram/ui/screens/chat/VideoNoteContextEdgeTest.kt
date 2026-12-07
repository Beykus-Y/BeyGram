package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * C1/C2 at the edges of the history.
 *
 * The timeline clips a partially scrolled row, and `LayoutCoordinates.boundsInWindow()` reports only
 * the visible slice. The context scene sizes its lifted copy from the anchor, so using that slice
 * shortens the copy and turns a square video note into a flatter, differently framed shape. This
 * test measures the production bubble through a clipped viewport, feeds the same anchor contract the
 * chat uses and checks that the lifted frame keeps the full square size of the source.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "en-rUS-w360dp-h780dp-xhdpi",
    application = Application::class,
    shadows = [SceneHostMagnifierShadow::class]
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoNoteContextEdgeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aVideoNoteClippedByTheHistoryEdgeKeepsItsFullSquareFramingWhenLifted() {
        val chat = ChatPreview(
            id = 1L, title = "Аня", initials = "А", lastMessage = UiText.Raw(""),
            lastMessageTime = "18:40", unreadCount = 0, avatarColorArgb = 0xFF3366CC
        )
        val note = ChatMessage(
            id = 1L, chatId = 1L, text = "", time = "18:41", isOutgoing = false, senderId = 1L,
            media = MessageMedia(MediaKind.VideoNote, fileId = 71, durationSeconds = 16)
        )
        val file = MutableStateFlow(MediaFileState(id = 1))
        val emoji = MutableStateFlow<CustomEmoji?>(null)
        val opened = mutableStateOf(false)
        var anchor: Rect? = null
        var clippedAnchor: Rect? = null
        var sourceSize = IntSize.Zero

        compose.setContent {
            val design = designFor(DesignStyle.Default, GlassQuality.Balanced, NavigationPlacement.Pinned)
            BeyGramTheme(design = design) {
                Box(Modifier.fillMaxSize().padding(top = 200.dp)) {
                    ClippedTimelineRow(clipAbove = 100.dp) {
                        MessageBubble(
                            message = note,
                            observeFile = { file },
                            onDownloadFile = {},
                            onOpen = {},
                            onReaction = { _, _ -> },
                            observeCustomEmoji = { emoji },
                            onBubblePositioned = { coordinates ->
                                sourceSize = coordinates.size
                                clippedAnchor = coordinates.boundsInWindow()
                                anchor = coordinates.messageContextAnchorBounds()
                            }
                        )
                    }
                    if (opened.value) {
                        MessageContextSceneHost(
                            chat = chat,
                            message = note,
                            isRead = true,
                            senderHeader = false,
                            anchorBounds = anchor,
                            paneBounds = null,
                            composerBounds = null,
                            quoteMaxLength = 1024,
                            observeFile = { file },
                            onDownloadFile = {},
                            observeCustomEmoji = { emoji },
                            onQuoteFragment = { _ -> },
                            onCopyFragment = { _ -> },
                            onForegroundVisible = {},
                            actions = MessageContextCallbacks(
                                capabilities = MessageCapabilities(canReply = true, canCopy = true, canForward = true),
                                error = null,
                                reactionOptions = emptyList(),
                                chosenReactions = emptySet(),
                                canPin = false,
                                isPinned = false,
                                onClose = { opened.value = false },
                                onRetry = {},
                                onReply = {},
                                onCopy = {},
                                onEdit = {},
                                onDelete = {},
                                onTogglePin = {}
                            )
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val full = requireNotNull(anchor)
            val clipped = requireNotNull(clippedAnchor)
            // The scenario only proves anything while the timeline really clips the row.
            assertTrue("source row must be clipped by the history edge", clipped.height < full.height - 1f)
            assertEquals("the scene anchor must keep the full measured height", sourceSize.height.toFloat(), full.height, 1f)
            assertEquals("the scene anchor must keep the full measured width", sourceSize.width.toFloat(), full.width, 1f)
            opened.value = true
        }
        compose.waitForIdle()

        val lifted = compose.onNode(
            hasTestTag("video-note-frame:71") and hasAnyAncestor(isPopup()),
            useUnmergedTree = true
        )
        lifted.assertIsDisplayed()
        // Semantics bounds are clipped by the scene's foreground viewport, exactly like the drawn copy.
        // A short anchor therefore shows up here as a shorter (flatter) rectangle, not as a stale square.
        val liftedBounds = lifted.fetchSemanticsNode().boundsInRoot
        val sourceWidth = sourceSize.width.toFloat()
        assertEquals("lifted note keeps the source diameter", sourceWidth, liftedBounds.width, 1.5f)
        assertEquals("lifted note stays a circle, not a flattened oval", liftedBounds.width, liftedBounds.height, 1.5f)

        val indicator = compose.onNode(
            hasTestTag("video-note-muted:71") and hasAnyAncestor(isPopup()),
            useUnmergedTree = true
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val radius = liftedBounds.width / 2f
        val dx = maxOf(kotlin.math.abs(indicator.left - liftedBounds.center.x), kotlin.math.abs(indicator.right - liftedBounds.center.x))
        val dy = maxOf(kotlin.math.abs(indicator.top - liftedBounds.center.y), kotlin.math.abs(indicator.bottom - liftedBounds.center.y))
        assertTrue("the whole mute indicator must stay inside the circular clip: $indicator / $liftedBounds",
            dx * dx + dy * dy <= radius * radius)
    }
}

/**
 * A row measured at its natural height but placed partly above a clipped viewport, as a lazy history
 * does for a message that is scrolled past the top edge.
 */
@Composable
private fun ClippedTimelineRow(clipAbove: Dp, content: @Composable () -> Unit) {
    val clipPx = with(LocalDensity.current) { clipAbove.roundToPx() }
    Layout(
        content = content,
        modifier = Modifier.fillMaxWidth().height(120.dp).clipToBounds()
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(
            constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeRelative(0, -clipPx)
        }
    }
}
