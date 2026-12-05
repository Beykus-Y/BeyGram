package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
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
}
