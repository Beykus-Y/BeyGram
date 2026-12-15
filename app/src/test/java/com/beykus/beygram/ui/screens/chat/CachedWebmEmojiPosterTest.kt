package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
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
class CachedWebmEmojiPosterTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun failedLocalPosterDecodePreservesTheExistingEmojiFallback() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val invalidPoster = File.createTempFile("custom-emoji-invalid-poster-", ".webp", app.cacheDir)
        try {
            invalidPoster.writeText("not an image")
            val full = MutableStateFlow(MediaFileState(id = 7))
            val poster = MutableStateFlow(MediaFileState(id = 8, localPath = invalidPoster.path))
            compose.setContent {
                BeyGramTheme {
                    CustomEmojiImage(
                        emoji = CustomEmoji(42L, 7, "◆", WEBM_MIME, 8),
                        size = 28.dp,
                        observeFile = { if (it == 8) poster else full },
                        downloadFile = { error("Neither the video nor the cache path may be downloaded") },
                    ) { Text("◆") }
                }
            }

            // The non-null cached path enters LocalMediaImage, whose worker must fail to decode this file.
            compose.waitUntil(7_000) {
                compose.onAllNodesWithText("◆").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText(app.getString(R.string.media_image_read_failed)).assertDoesNotExist()
        } finally {
            invalidPoster.delete()
        }
    }

    @Test
    fun replacingAValidPosterWithACorruptPathDoesNotHoldTheOldArtwork() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val valid = File.createTempFile("custom-emoji-valid-poster-", ".webp", app.cacheDir)
        val invalid = File.createTempFile("custom-emoji-replacement-", ".webp", app.cacheDir)
        try {
            val sentinel = 0xFFFF00FF.toInt()
            val image = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
            try {
                image.eraseColor(sentinel)
                valid.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it)) }
            } finally {
                image.recycle()
            }
            invalid.writeText("not an image")
            val full = MutableStateFlow(MediaFileState(id = 7))
            val poster = MutableStateFlow(MediaFileState(id = 8, localPath = valid.path))
            lateinit var host: View
            compose.setContent {
                val view = LocalView.current
                SideEffect { host = view }
                BeyGramTheme {
                    CustomEmojiImage(
                        emoji = CustomEmoji(42L, 7, "◆", WEBM_MIME, 8),
                        size = 28.dp,
                        observeFile = { if (it == 8) poster else full },
                        downloadFile = { error("Neither local poster nor the video may be downloaded") },
                    ) { Text("◆") }
                }
            }

            fun hasOldArtwork(): Boolean = compose.runOnIdle {
                if (host.width <= 0 || host.height <= 0) return@runOnIdle false
                val rendered = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
                try {
                    host.draw(Canvas(rendered))
                    val pixels = IntArray(rendered.width * rendered.height)
                    rendered.getPixels(pixels, 0, rendered.width, 0, 0, rendered.width, rendered.height)
                    pixels.count { it == sentinel } >= 16
                } finally {
                    rendered.recycle()
                }
            }

            compose.waitUntil(7_000) { hasOldArtwork() }
            compose.onNodeWithText("◆").assertDoesNotExist()
            // No recreation of the outer cell, same emoji and thumbnail IDs; only the TDLib path updates.
            compose.runOnIdle { poster.value = poster.value.copy(localPath = invalid.path) }
            compose.waitUntil(7_000) {
                compose.onAllNodesWithText("◆").fetchSemanticsNodes().size == 1
            }
            assertFalse("The previous thumbnail must not remain after the replacement failed", hasOldArtwork())
            compose.onNodeWithText(app.getString(R.string.media_image_read_failed)).assertDoesNotExist()
        } finally {
            valid.delete()
            invalid.delete()
        }
    }
}
