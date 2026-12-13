package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageCapabilities
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Diagnostic only. Exercise the same source alpha and production popup as ChatScreen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class ContextEmojiHandoffQaTest {
    @get:Rule val compose = createComposeRule()

    @Test fun closeAndReopenKeepsExactlyOneRenderedCopyOfTheCustomEmoji() {
        val app = RuntimeEnvironment.getApplication()
        val asset = File.createTempFile("a3-synthetic-", ".webp", app.cacheDir)
        val graphic = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        graphic.eraseColor(0xFFFF00FF.toInt())
        try {
            asset.outputStream().use { assertTrue(graphic.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it)) }
        } finally {
            graphic.recycle()
        }
        try {
            checkHandoff(asset)
        } finally {
            asset.delete()
        }
    }

    private fun checkHandoff(asset: File) {
        val emoji = MutableStateFlow<CustomEmoji?>(CustomEmoji(42L, 7, "◆", "image/webp", null))
        val media = MutableStateFlow(MediaFileState(id = 7, localPath = asset.path))
        val chat = ChatPreview(
            id = 1L, title = "Fixture", initials = "F", lastMessage = UiText.Raw("Fixture"),
            lastMessageTime = "18:40", unreadCount = 0, avatarColorArgb = 0xFF3366CC
        )
        val message = ChatMessage(
            id = 42L, chatId = chat.id, text = "A ◆ B", time = "18:41", isOutgoing = false, senderId = 1L,
            entities = listOf(MessageTextEntity(2, 1, TextStyleKind.CustomEmoji, "42"))
        )
        val roots = RuntimeEnvironment.getApplication().getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val windowManager = shadowOf(roots) as ShadowWindowManagerImpl
        lateinit var source: View
        compose.setContent {
            var opened by remember { mutableStateOf(false) }
            var hideSource by remember { mutableStateOf(false) }
            var anchor by remember { mutableStateOf<Rect?>(null) }
            val view = LocalView.current
            SideEffect { source = view.rootView }
            BeyGramTheme(design = remember { designFor(DesignStyle.Default, GlassQuality.Balanced, NavigationPlacement.Pinned) }) {
                Box(Modifier.fillMaxSize().padding(top = 180.dp)) {
                    MessageBubble(
                        message = message,
                        observeFile = { media },
                        onDownloadFile = {},
                        onOpen = {},
                        onReaction = { _, _ -> },
                        observeCustomEmoji = { emoji },
                        onActions = { opened = true },
                        onBubblePositioned = { anchor = it.messageContextAnchorBounds() },
                        hideForContextScene = hideSource
                    )
                    if (opened) MessageContextSceneHost(
                        chat = chat,
                        message = message,
                        isRead = true,
                        senderHeader = false,
                        anchorBounds = anchor,
                        paneBounds = null,
                        composerBounds = null,
                        quoteMaxLength = 1024,
                        observeFile = { media },
                        onDownloadFile = {},
                        observeCustomEmoji = { emoji },
                        onQuoteFragment = {},
                        onCopyFragment = {},
                        onForegroundVisible = { hideSource = it },
                        actions = MessageContextCallbacks(
                            capabilities = MessageCapabilities(canCopy = true, canReply = true),
                            error = null,
                            reactionOptions = emptyList(),
                            chosenReactions = emptySet(),
                            canPin = false,
                            isPinned = false,
                            onClose = { opened = false },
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

        val dir = File("build/outputs/roborazzi/review").apply { mkdirs() }
        fun popups() = windowManager.views.filter { v ->
            v !== source && v.rootView === v && v.isAttachedToWindow && v.width > 0 && v.height > 0
        }.distinct()

        fun snapshot(view: View): Bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            .also { view.draw(Canvas(it)) }

        // The bottom of this full-screen fixture is outside the foreground bubble and action menu.
        fun quietBackdropAlpha(): Int = compose.runOnIdle {
            val view = popups().single()
            val bmp = snapshot(view)
            try {
                bmp.getPixel(bmp.width / 2, bmp.height - 48) ushr 24
            } finally {
                bmp.recycle()
            }
        }

        fun frame(label: String? = null): Pair<Int, Int> = compose.runOnIdle {
            fun render(view: View, layer: String): Int {
                val bmp = snapshot(view)
                try {
                    val pixels = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    if (label != null) File(dir, "context-emoji-a3-$label-$layer.png").outputStream().use {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    return pixels.count { argb ->
                        (argb ushr 24) > 200 && (argb ushr 16 and 255) > 220 &&
                            (argb ushr 8 and 255) < 70 && (argb and 255) > 220
                    }
                } finally {
                    bmp.recycle()
                }
            }
            render(source, "source") to popups().mapIndexed { i, popup -> render(popup, "popup-$i") }.sum()
        }

        val popupBubbleTag = hasTestTag("message-bubble:42") and hasAnyAncestor(isPopup())
        compose.onNodeWithTag("message-bubble:42", useUnmergedTree = true).assertExists()
        compose.waitUntil(7_000) { frame().first >= 64 }
        val timeline = frame("timeline")
        assertTrue("Timeline asset must be decoded in the real renderer: $timeline", timeline.first >= 64)
        assertEquals(0, timeline.second)

        fun openMenu() {
            compose.onNodeWithTag("message-bubble:42", useUnmergedTree = true)
                .performTouchInput { longClick() }
            compose.runOnIdle { popups().forEach { it.dispatchWindowFocusChanged(true) } }
            compose.onNode(popupBubbleTag, useUnmergedTree = true).assertExists()
        }

        openMenu()
        compose.waitUntil(7_000) { frame().second >= 64 }
        val open = frame("close-00")
        assertEquals("Visible source must not duplicate the lifted emoji", 0, open.first)
        assertTrue(open.second >= 64)

        val openAlpha = quietBackdropAlpha()
        assertTrue("Background dim must settle before measuring dismissal: $openAlpha", openAlpha > 32)
        val popup = compose.onNode(popupBubbleTag, useUnmergedTree = true)
        val popupBounds = compose.runOnIdle { popups().single().let { Offset(it.width / 2f, it.height - 48f) } }
        val origin = popup.fetchSemanticsNode().boundsInRoot.topLeft

        compose.mainClock.autoAdvance = false
        popup.performTouchInput { click(popupBounds - origin) }
        compose.mainClock.advanceTimeBy(130)
        popup.assertExists()
        val middle = frame("close-50")
        val fadingAlpha = quietBackdropAlpha()
        assertTrue("Dismissal must actually start: dim alpha $openAlpha -> $fadingAlpha", fadingAlpha in 1 until openAlpha)
        assertEquals("Live source must remain hidden before popup goes away", 0, middle.first)
        assertTrue("Synthetic emoji missing midway through dismissal (dim alpha $openAlpha -> $fadingAlpha): $middle", middle.second >= 64)

        compose.mainClock.advanceTimeBy(240)
        compose.mainClock.autoAdvance = true
        // A launched-effect delay and a rendered animation do not share one guaranteed test clock.
        compose.waitUntil(7_000) { frame().let { it.first >= 64 && it.second == 0 } }
        popup.assertDoesNotExist()
        val dismissed = frame("close-100")
        assertEquals("No outgoing popup artwork after dismissal", 0, dismissed.second)
        assertTrue("Original artwork missing after handoff: $dismissed", dismissed.first >= 64)
        openMenu()
        compose.waitUntil(7_000) { frame().second >= 64 }
        val reopened = frame("reopen")
        assertEquals("Visible source must not duplicate the reopened popup emoji", 0, reopened.first)
        assertTrue(reopened.second >= 64)
        println("BEYGRAM_CONTEXT_EMOJI_A3_PIXEL_PROBE_PASSED timeline=$timeline opened=$open middle=$middle dismissed=$dismissed reopened=$reopened")
    }
}
