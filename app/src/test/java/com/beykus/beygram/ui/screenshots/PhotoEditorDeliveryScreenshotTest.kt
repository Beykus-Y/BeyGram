package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.beykus.beygram.data.media.NormalizedCrop
import com.beykus.beygram.data.media.PhotoExportQuality
import com.beykus.beygram.data.media.PhotoRotation
import com.beykus.beygram.ui.screens.chat.PhotoEditorScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class PhotoEditorDeliveryScreenshotTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun distinguishesOptimizedCameraPhotoFromTheOriginalFile() {
        val source = temp.newFile("capture.jpg")
        val bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.rgb(85, 130, 170))
            source.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        } finally {
            bitmap.recycle()
        }
        var optimizedClicks = 0
        compose.setContent {
            PhotoEditorScreen(
                sourcePath = source.absolutePath,
                saving = false,
                error = null,
                canUseOptimizedPhoto = true,
                initialRotation = PhotoRotation.None,
                initialCrop = NormalizedCrop(),
                initialQuality = PhotoExportQuality.Balanced,
                initialKeepOriginal = false,
                onDraftChange = { _, _, _, _ -> },
                onCancel = {},
                onUseOptimizedPhoto = { optimizedClicks++ },
                onSave = { _, _, _, _ -> error("The optimized action must skip editor export") }
            )
        }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Done") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("The original will be sent as a separate file.").assertExists()
        compose.onNodeWithText("Skips editor adjustments and compresses the photo.").assertExists()
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage("src/test/screenshots/camera_photo_editor_delivery.png")
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/camera_photo_editor_delivery.png")
        }
        compose.onNodeWithText("Add optimized photo").assertIsEnabled().performClick()
        assertEquals(1, optimizedClicks)
    }
}
