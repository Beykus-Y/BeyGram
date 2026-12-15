package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.graphics.Rect
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoNoteFrameClipTest {
    @get:Rule val compose = createComposeRule()

    @Test fun frameClipsAtTheAndroidViewBoundary() {
        compose.setContent {
            Box(Modifier.size(120.dp).testTag("clip-host").background(Color.Green)) {
                Box(Modifier.fillMaxSize().videoNoteFrameClip().background(Color.Red))
            }
        }
        // Capturing and pixel-reading a synthetic frame is an explicit local/CI review mode. Normal verify mode
        // must not create an unreviewed golden just to inspect the rendered pixels.
        if (!java.lang.Boolean.getBoolean("roborazzi.test.compare")) return
        val capturePath = "build/outputs/roborazzi/video-note-frame-clip.png"
        val imageFile = File("build/outputs/roborazzi/video-note-frame-clip_actual.png")
        imageFile.parentFile?.mkdirs()
        compose.onNodeWithTag("clip-host").captureRoboImage(capturePath)
        val bitmap = requireNotNull(BitmapFactory.decodeFile(imageFile.absolutePath))
        assertEquals(Color.Green.toArgb(), bitmap.getPixel(0, 0))
        assertEquals(Color.Green.toArgb(), bitmap.getPixel(bitmap.width - 1, 0))
        assertEquals(Color.Red.toArgb(), bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
    }

    @Test fun productionTextureViewUsesNativeCircularOutlineAcrossSizeChanges() {
        var textureView: TextureView? = null
        lateinit var dimensions: androidx.compose.runtime.MutableState<Pair<Int, Int>>
        compose.setContent {
            dimensions = remember { mutableStateOf(120 to 90) }
            val (width, height) = dimensions.value
            AndroidView(
                factory = { context ->
                    configureVideoNotePlaybackTextureView(TextureView(context)).also { textureView = it }
                },
                update = { configureVideoNotePlaybackTextureView(it) },
                modifier = Modifier.size(width.dp, height.dp).videoNoteFrameClip().testTag("native-video-note")
            )
        }
        compose.onNodeWithTag("native-video-note").assertExists()

        val view = requireNotNull(textureView)
        val initialWidthPx = with(compose.density) { 120.dp.roundToPx() }
        val initialHeightPx = with(compose.density) { 90.dp.roundToPx() }
        assertTrue("Playback TextureView must use native outline clipping", view.clipToOutline)
        assertSame(CircularVideoNoteOutlineProvider, view.outlineProvider)
        assertEquals(initialWidthPx, view.width)
        assertEquals(initialHeightPx, view.height)
        val initialInset = (initialWidthPx - minOf(initialWidthPx, initialHeightPx)) / 2
        assertNativeCircleOutline(view, expected = Rect(initialInset, 0, initialInset + initialHeightPx, initialHeightPx))

        compose.runOnIdle { dimensions.value = 160 to 80 }
        compose.waitForIdle()
        val resizedWidthPx = with(compose.density) { 160.dp.roundToPx() }
        val resizedHeightPx = with(compose.density) { 80.dp.roundToPx() }
        assertEquals(resizedWidthPx, view.width)
        assertEquals(resizedHeightPx, view.height)
        val resizedInset = (resizedWidthPx - minOf(resizedWidthPx, resizedHeightPx)) / 2
        assertNativeCircleOutline(view, expected = Rect(resizedInset, 0, resizedInset + resizedHeightPx, resizedHeightPx))
    }

    private fun assertNativeCircleOutline(view: TextureView, expected: Rect) {
        val outline = Outline()
        view.outlineProvider.getOutline(view, outline)
        assertTrue("Circular outline must be eligible for native clipping", outline.canClip())
        val actual = Rect()
        assertTrue("Expected an oval outline", outline.getRect(actual))
        assertEquals(expected, actual)
    }
}
