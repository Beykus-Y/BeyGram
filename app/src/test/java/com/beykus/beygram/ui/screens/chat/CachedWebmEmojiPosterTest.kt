package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.material3.Text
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
}
