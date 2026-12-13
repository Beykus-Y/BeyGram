package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.model.GiftVisual
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.StickerFileFormat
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GiftReducedMotionPreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun systemReducedMotionShowsTheSamePosterAsExplicitStaticAndTakesNoSlot() {
        val app = RuntimeEnvironment.getApplication()
        val key = Settings.Global.ANIMATOR_DURATION_SCALE
        val before = Settings.Global.getFloat(app.contentResolver, key, 1f)
        val sticker = File.createTempFile("gift-reduced-motion-", ".webp", app.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(0xFFFF00FF.toInt())
                sticker.outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
            Settings.Global.putFloat(app.contentResolver, key, 0f)
            val file = MutableStateFlow(MediaFileState(id = 7, localPath = sticker.path))
            val visual = GiftVisual(7, StickerFileFormat.Webp, null, 10, 10)
            lateinit var budget: GiftAnimationBudget

            compose.setContent {
                BeyGramTheme {
                    ProvideGiftFileAccess(GiftFileAccess({ file }, { error("Fixture already has its file") })) {
                        ProvideGiftAnimationBudget(maxActive = 1) {
                            val current = checkNotNull(LocalGiftAnimationBudget.current)
                            SideEffect { budget = current }
                            androidx.compose.foundation.layout.Column {
                                GiftVisualImage(visual, 64.dp) { Text("Reduced-motion poster") }
                                GiftVisualImage(visual, 64.dp, staticOnly = true) { Text("Explicit static poster") }
                            }
                        }
                    }
                }
            }

            // Even a downloaded WebP must use the existing fallback, just like explicitly static artwork.
            compose.onNodeWithText("Reduced-motion poster").assertExists()
            compose.onNodeWithText("Explicit static poster").assertExists()
            compose.runOnIdle { assertEquals(0, budget.activeCount) }
        } finally {
            Settings.Global.putFloat(app.contentResolver, key, before)
            sticker.delete()
        }
    }
}
