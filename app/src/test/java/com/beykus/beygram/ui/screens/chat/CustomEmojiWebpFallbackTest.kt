package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class CustomEmojiWebpFallbackTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun replacingDecodedWebpWithACorruptAssetKeepsTheEmojiGlyphInsteadOfOldArt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val valid = File.createTempFile("emoji-valid-", ".webp", context.cacheDir)
        val corrupt = File.createTempFile("emoji-corrupt-", ".webp", context.cacheDir)
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val ink = Color.rgb(19, 201, 60)
        try {
            bitmap.eraseColor(ink)
            valid.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it)) }
            corrupt.writeText("not an image")
            val file = MutableStateFlow(MediaFileState(id = 42, localPath = valid.absolutePath))
            val emoji = CustomEmoji(7L, 42, "🙂", WEBP_MIME, null)
            lateinit var source: View
            compose.setContent {
                val view = LocalView.current
                SideEffect { source = view.rootView }
                BeyGramTheme {
                    Box {
                        CustomEmojiImage(emoji, 40.dp, { file }, {}, animated = false) { Text(emoji.emoji) }
                    }
                }
            }

            // Require an actually drawn first image; a permanently empty test fixture must not pass.
            compose.waitUntil(10_000) { fixturePixels(source) >= 64 }
            compose.onNodeWithText(emoji.emoji).assertDoesNotExist()

            compose.runOnIdle { file.value = file.value.copy(localPath = corrupt.absolutePath) }
            compose.waitUntil(10_000) { compose.onAllNodesWithText(emoji.emoji).fetchSemanticsNodes().isNotEmpty() }

            compose.onNodeWithText(emoji.emoji).assertIsDisplayed()
            assertEquals(0, fixturePixels(source))
        } finally {
            bitmap.recycle()
            valid.delete()
            corrupt.delete()
        }
    }

    private fun fixturePixels(source: View): Int = compose.runOnIdle {
        // Draw the real view synchronously. Robolectric cannot satisfy the window capture redraw callback.
        val frame = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            source.draw(Canvas(frame))
            val pixels = IntArray(frame.width * frame.height)
            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
            pixels.count { Color.alpha(it) > 200 && Color.red(it) < 40 && Color.green(it) > 180 && Color.blue(it) < 100 }
        } finally {
            frame.recycle()
        }
    }
}
