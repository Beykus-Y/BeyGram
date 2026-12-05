package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageContactInfo
import com.beykus.beygram.domain.model.MessageLinkPreview
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessageReaction
import com.beykus.beygram.domain.model.MessageSelfDestruct
import com.beykus.beygram.domain.model.MessageSpecialContent
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageContextScenePlacementTest {
    private val viewport = Rect(300f, 20f, 680f, 620f)

    @Test fun passiveMediaAndRichMessagesSupportSceneWhileProtectedContentExcludes() {
        val photo = MessageMedia(MediaKind.Photo, 1)
        val message = ChatMessage(1, 1, "caption", "", false, media = photo)
        assertTrue(message.supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.Video)).supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.Document, fileName = "file.pdf")).supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.Audio)).supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.Voice)).supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.VideoNote)).supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.Sticker)).supportsContextScene())
        assertTrue(message.copy(text = "", media = photo.copy(kind = MediaKind.Animation)).supportsContextScene())
        assertTrue(message.copy(text = "hello", media = null, linkPreview = MessageLinkPreview(url = "https://example.com", displayUrl = "example.com", title = "Example")).supportsContextScene())
        assertTrue(message.copy(text = "hello", media = null, reactions = listOf(MessageReaction("👍", 1, false))).supportsContextScene())
        assertTrue(message.copy(text = "hello", media = null, entities = listOf(MessageTextEntity(0, 5, TextStyleKind.CustomEmoji, argument = "42"))).supportsContextScene())
        assertTrue(message.copy(text = "", media = null, special = MessageSpecialContent.Contact(MessageContactInfo(firstName = "Alice", phone = "+123"))).supportsContextScene())

        assertFalse(message.copy(media = photo.copy(hasSpoiler = true)).supportsContextScene())
        assertFalse(message.copy(media = photo.copy(isSecret = true)).supportsContextScene())
        assertFalse(message.copy(media = photo.copy(isSecretChat = true)).supportsContextScene())
        assertFalse(message.copy(selfDestruct = MessageSelfDestruct.Immediately).supportsContextScene())
        assertFalse(message.copy(effectId = 99L).supportsContextScene())
        assertFalse(message.copy(expiredMediaKind = MediaKind.Photo).supportsContextScene())
        assertFalse(message.copy(serviceText = "Joined").supportsContextScene())
        assertFalse(message.copy(mediaAlbumId = 1L).supportsContextScene())
        assertFalse(message.copy(text = "secret", media = null, entities = listOf(MessageTextEntity(0, 6, TextStyleKind.Spoiler))).supportsContextScene())
    }

    @Test fun keepsTheNearestSideThatFitsTheMenu() {
        val nearTop = Rect(312f, 30f, 530f, 190f)
        val nearBottom = Rect(400f, 435f, 658f, 595f)
        val top = scene(nearTop)
        val bottom = scene(nearBottom)
        assertEquals(nearTop, top.messageBounds)
        assertFalse(top.menu.placedAbove)
        assertEquals(nearBottom, bottom.messageBounds)
        assertTrue(bottom.menu.placedAbove)
    }

    @Test fun keepsTheMessageAnchorAndKeepsTheMenuInsideASplitPane() {
        val message = Rect(480f, 170f, 676f, 470f)
        val result = scene(message)
        assertEquals(message, result.messageBounds)
        assertTrue(result.menu.x >= viewport.left)
        assertTrue(result.menu.x + 248 <= viewport.right)
        assertTrue(result.menu.y + requireNotNull(result.menu.maxHeightPx) <= viewport.bottom)
        assertEquals(message.width, result.messageBounds.width, 0f)
        assertEquals(message.height, result.messageBounds.height, 0f)
    }

    @Test fun letsExistingFallbackHandleLongOrUnreachableMessages() {
        val tall = Rect(320f, 20f, 640f, 590f)
        val offscreen = Rect(310f, 630f, 640f, 690f)
        assertNull(computeMessageContextScene(tall, viewport, 280, 140, 248, 8, false))
        assertNull(computeMessageContextScene(offscreen, viewport, 280, 140, 248, 8, false))
        assertNotNull(computeMessageContextScene(Rect(310f, 120f, 450f, 400f), viewport, 500, 140, 248, 8, false))
    }

    @Test fun reactionsAndMenuUseOppositeSidesOfTheMessage() {
        val message = Rect(400f, 260f, 620f, 420f)
        val result = requireNotNull(computeMessageContextScene(message, viewport, 240, 140, 248, 8, true, 210, 56))
        val reactions = requireNotNull(result.reactionBounds)
        if (result.menu.placedAbove) {
            assertTrue(reactions.top >= result.messageBounds.bottom + 8)
        } else {
            assertTrue(reactions.bottom <= result.messageBounds.top - 8)
        }
        assertTrue(reactions.left >= viewport.left && reactions.right <= viewport.right)
    }

    @Test fun liftedMessageTracksItsAnchorAcrossMenuSideChanges() {
        val shortViewport = Rect(0f, 0f, 400f, 600f)
        val firstAnchor = Rect(20f, 210f, 280f, 390f)
        val nextAnchor = firstAnchor.translate(Offset(0f, 1f))
        val first = requireNotNull(computeMessageContextScene(firstAnchor, shortViewport, 280, 140, 248, 8, false, 200, 56))
        val next = requireNotNull(computeMessageContextScene(nextAnchor, shortViewport, 280, 140, 248, 8, false, 200, 56))

        // A one-pixel anchor move must not snap the lifted copy across the dead zone between the two menu stacks.
        assertEquals(firstAnchor, first.messageBounds)
        assertEquals(nextAnchor, next.messageBounds)
        assertEquals(1f, next.messageBounds.top - first.messageBounds.top, 0f)
    }

    @Test fun shortViewportKeepsMultilineMessageAndPlacesMenuAndReactionWithoutClipping() {
        val shortViewport = Rect(0f, 0f, 360f, 520f)
        val multilineMessageWithReaction = Rect(12f, 170f, 348f, 350f)
        val placement = requireNotNull(
            computeMessageContextScene(multilineMessageWithReaction, shortViewport, 280, 140, 248, 8, false, 208, 56)
        )
        val menuHeight = requireNotNull(placement.menu.maxHeightPx).coerceAtMost(280)

        assertEquals(multilineMessageWithReaction, placement.messageBounds)
        assertTrue(placement.menu.y >= shortViewport.top)
        assertTrue(placement.menu.y + menuHeight <= shortViewport.bottom)
        val reactions = requireNotNull(placement.reactionBounds)
        assertTrue(reactions.left >= shortViewport.left && reactions.right <= shortViewport.right)
        assertTrue(reactions.top >= shortViewport.top && reactions.bottom <= shortViewport.bottom)
        assertTrue(reactions.bottom <= placement.messageBounds.top || reactions.top >= placement.messageBounds.bottom)
        assertTrue(placement.menu.y + menuHeight <= placement.messageBounds.top || placement.menu.y >= placement.messageBounds.bottom)
    }

    @Test fun overheightMultilineMessageUsesAContainedScrollableFallback() {
        val smallViewport = Rect(0f, 0f, 360f, 400f)
        val multilineMessageWithReaction = Rect(12f, 35f, 348f, 365f)

        assertNull(computeMessageContextScene(multilineMessageWithReaction, smallViewport, 280, 140, 248, 8, false, 208, 56))
        // The text-selection fallback gives the full message a scroll viewport; it must not squeeze it into a
        // geometrically distorted bubble or place the menu/reaction strip outside the available window.
        val fallback = requireNotNull(
            computeScrollableMessageContextScene(multilineMessageWithReaction, smallViewport, 280, 140, 248, 8, false, 208, 56)
        )
        assertEquals(multilineMessageWithReaction.width, fallback.messageBounds.width, 0f)
        assertTrue(fallback.messageBounds.height < multilineMessageWithReaction.height)
        assertTrue(fallback.messageBounds.top >= smallViewport.top && fallback.messageBounds.bottom <= smallViewport.bottom)
        assertTrue(fallback.menu.y + requireNotNull(fallback.menu.maxHeightPx) <= smallViewport.bottom)
        fallback.reactionBounds?.let { reactions ->
            assertTrue(reactions.top >= smallViewport.top && reactions.bottom <= smallViewport.bottom)
            assertTrue(reactions.bottom <= fallback.messageBounds.top || reactions.top >= fallback.messageBounds.bottom)
        }
    }

    @Test fun composerIsExcludedFromTheSceneAndClosingMessageHandoff() {
        val window = Rect(0f, 0f, 400f, 800f)
        val composer = Rect(0f, 680f, 400f, 800f)
        val anchor = Rect(100f, 620f, 300f, 670f)

        // Reproduce the reported D2 geometry: using the whole window places the reaction capsule over the composer.
        val oldScene = requireNotNull(computeMessageContextScene(anchor, window, 280, 140, 248, 8, false, 200, 56))
        assertTrue(requireNotNull(oldScene.reactionBounds).bottom > composer.top)

        val viewport = computeMessageContextViewport(window, paneBounds = window, composerBounds = composer)
        assertEquals(Rect(0f, 0f, 400f, 680f), viewport)
        val scene = requireNotNull(computeMessageContextScene(anchor, viewport, 280, 140, 248, 8, false, 200, 56))
        scene.reactionBounds?.let { reactions -> assertTrue(reactions.bottom <= composer.top) }

        // A partially covered source row must not carry the lifted bubble through the composer while closing.
        val partlyCoveredAnchor = Rect(100f, 650f, 300f, 720f)
        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { progress ->
            val frame = computeMessageContextTransitionBounds(partlyCoveredAnchor, scene.messageBounds, viewport, progress)
            assertTrue("frame starts inside viewport at progress=$progress", frame.top >= viewport.top)
            assertTrue("frame ends above composer at progress=$progress", frame.bottom <= composer.top)
        }
    }

    @Test fun contextScrimStopsBeforeTheComposerInsteadOfCuttingThroughItsControls() {
        val root = Rect(0f, 0f, 400f, 800f)
        val composer = Rect(0f, 680f, 400f, 800f)
        val scrim = computeMessageContextScrimBounds(root, composer)

        assertEquals(Rect(0f, 0f, 400f, 680f), scrim)
        assertTrue(scrim.intersect(composer).isEmpty)
    }

    @Test fun popupAndActivityWindowBoundsAreComparedInScreenCoordinates() {
        val popupWindowOrigin = Offset(10f, 24f)
        val activityWindowOrigin = Offset(32f, 48f)
        val popupRootOnScreen = Rect(0f, 0f, 400f, 800f).translate(popupWindowOrigin)
        val paneOnScreen = Rect(0f, 0f, 400f, 800f).translate(activityWindowOrigin)
        val composerOnScreen = Rect(0f, 620f, 400f, 800f).translate(activityWindowOrigin)

        val viewport = computeMessageContextViewport(popupRootOnScreen, paneOnScreen, composerOnScreen)
        assertEquals(Rect(32f, 48f, 410f, 668f), viewport)
        assertEquals(Rect(10f, 24f, 410f, 668f), computeMessageContextScrimBounds(popupRootOnScreen, composerOnScreen))

        // Accidentally passing the activity-local rect directly would cut the popup at y=620 instead of y=668.
        val mixedCoordinates = computeMessageContextViewport(popupRootOnScreen, paneOnScreen, Rect(0f, 620f, 400f, 800f))
        assertEquals(620f, mixedCoordinates.bottom, 0f)
        assertNotEquals(viewport, mixedCoordinates)
    }

    @Test fun hiddenComposerLeavesTheExistingPaneViewportAndVisibleRowsUntouched() {
        val window = Rect(0f, 0f, 400f, 800f)
        val chatPane = Rect(0f, 48f, 400f, 752f)
        val viewportWithoutComposer = computeMessageContextViewport(window, chatPane, composerBounds = null)

        // In read-only/selection states no composer bound is reported. The context scene must not
        // invent a bottom inset or pull the other list rows into a smaller viewport.
        assertEquals(chatPane, viewportWithoutComposer)
        assertEquals(chatPane, computeMessageContextViewport(window, chatPane, Rect(0f, 752f, 400f, 800f)))

        val visibleRow = Rect(24f, 690f, 376f, 744f)
        assertTrue(visibleRow.bottom <= viewportWithoutComposer.bottom)
        assertEquals(visibleRow, visibleRow.intersect(viewportWithoutComposer))
    }

    @Test fun imeResizedViewportStillPlacesSceneAndScrimAboveMeasuredComposer() {
        val window = Rect(0f, 0f, 400f, 800f)
        // Typical adjust-resize frame with IME visible; the measured composer sits above the IME.
        val imeResizedPane = Rect(0f, 24f, 400f, 500f)
        val composer = Rect(0f, 420f, 400f, 500f)
        val viewport = computeMessageContextViewport(window, imeResizedPane, composer)
        assertEquals(Rect(0f, 24f, 400f, 420f), viewport)

        val anchor = Rect(80f, 350f, 280f, 400f)
        val scene = requireNotNull(computeMessageContextScene(anchor, viewport, 180, 96, 248, 8, false, 200, 48))
        scene.reactionBounds?.let { reactions -> assertTrue(reactions.bottom <= composer.top) }
        assertTrue(scene.menu.y + requireNotNull(scene.menu.maxHeightPx) <= composer.top)
        val scrim = computeMessageContextScrimBounds(imeResizedPane, composer)
        assertEquals(Rect(0f, 24f, 400f, 420f), scrim)
        assertTrue(scrim.intersect(composer).isEmpty)
    }

    @Test fun changingComposerHeightRecomputesSceneAndTransitionBoundsWithoutStaleOverlap() {
        val window = Rect(0f, 0f, 400f, 800f)
        val anchor = Rect(90f, 640f, 290f, 670f)
        val unaffectedTimelineRow = Rect(12f, 540f, 388f, 600f)
        val composerTopsDuringResize = listOf(660f, 675f, 700f, 724f)

        composerTopsDuringResize.forEach { composerTop ->
            val composer = Rect(0f, composerTop, 400f, 800f)
            val viewport = computeMessageContextViewport(window, window, composer)
            val scene = requireNotNull(
                computeMessageContextScene(anchor, viewport, 160, 80, 220, 8, false, 180, 44)
            )
            scene.reactionBounds?.let { reactions ->
                assertTrue("reaction clears composer at top=$composerTop", reactions.bottom <= composerTop)
            }
            assertTrue("menu clears composer at top=$composerTop", scene.menu.y + requireNotNull(scene.menu.maxHeightPx) <= composerTop)
            assertEquals("timeline row is not repositioned at top=$composerTop", unaffectedTimelineRow, unaffectedTimelineRow.intersect(window))

            listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { progress ->
                val frame = computeMessageContextTransitionBounds(anchor, scene.messageBounds, viewport, progress)
                assertTrue("handoff clears current composer at top=$composerTop progress=$progress", frame.bottom <= composerTop)
            }
        }
    }

    private fun scene(message: Rect) =
        requireNotNull(computeMessageContextScene(message, viewport, 280, 140, 248, 8, true))
}
