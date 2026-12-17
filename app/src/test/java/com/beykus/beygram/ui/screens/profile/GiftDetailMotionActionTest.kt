package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.GiftVisual
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ReceivedGiftItem
import com.beykus.beygram.domain.model.StickerFileFormat
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GiftDetailMotionActionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun reducedMotionRemovesOnlyTheActionAndKeepsTheManualPause() {
        val app = RuntimeEnvironment.getApplication()
        val resolver = app.contentResolver
        val key = Settings.Global.ANIMATOR_DURATION_SCALE
        val before = Settings.Global.getFloat(resolver, key, 1f)
        // The WebP branch does not expose the poster while enabled even if its still image cannot decode.
        // The path is never fetched, and no animation resources are needed for this semantics test.
        val sticker = File.createTempFile("gift-detail-motion-", ".webp", app.cacheDir)
        try {
            Settings.Global.putFloat(resolver, key, 1f)
            val file = MutableStateFlow(MediaFileState(id = 7, localPath = sticker.path))
            val title = "Fixture gift"
            val poster = "★"
            val gift = ReceivedGiftItem(
                id = "fixture",
                senderName = null,
                dateSeconds = 1_732_500_000,
                emoji = poster,
                starCount = 1L,
                name = title,
                text = "",
                isPrivate = false,
                isSaved = false,
                isUpgraded = false,
                wasRefunded = false,
                visual = GiftVisual(7, StickerFileFormat.Webp, null, 10, 10),
            )
            val label = app.getString(R.string.gifts_detail_toggle_animation)
            val artworkLabel = app.getString(R.string.gifts_gift_generic)
            compose.setContent {
                BeyGramTheme {
                    ProvideGiftFileAccess(GiftFileAccess({ file }, { error("Fixture already has its file") })) {
                        GiftDetailSheet(GiftDetailTarget.Received(gift), onDismiss = {})
                    }
                }
            }

            val action = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
            val still = compose.onNodeWithText(poster, useUnmergedTree = true)
            action.assertHasClickAction()
            still.assertDoesNotExist()
            action.performClick() // Explicitly pause while ordinary animations are enabled.
            still.assertExists()

            fun setAnimatorScale(scale: Float) {
                compose.runOnIdle {
                    Settings.Global.putFloat(resolver, key, scale)
                    resolver.notifyChange(Settings.Global.getUriFor(key), null)
                }
                compose.waitForIdle()
            }
            setAnimatorScale(0f)
            action.assertDoesNotExist()
            still.assertExists()
            compose.onNodeWithContentDescription(artworkLabel, useUnmergedTree = true).assertExists()
            compose.onNodeWithText(title).assertExists()

            setAnimatorScale(1f)
            action.assertHasClickAction()
            still.assertExists() // Returning from reduced motion does not clear the user's pause.
            action.performClick()
            still.assertDoesNotExist()
        } finally {
            Settings.Global.putFloat(resolver, key, before)
            sticker.delete()
        }
    }
}
