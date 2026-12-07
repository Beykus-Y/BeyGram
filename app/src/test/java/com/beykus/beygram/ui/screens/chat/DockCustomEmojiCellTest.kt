package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DockCustomEmojiCellTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun customEmojiKeepsItsNameWhenArtworkReplacesTheFallback() {
        val emoji = CustomEmoji(7L, 42, "🙂", "image/webp", null)
        val current = MutableStateFlow<CustomEmoji?>(emoji)
        val file = MutableStateFlow(MediaFileState(id = 42, isDownloading = true))
        val picked = mutableListOf<Long>()
        val dock = DockCustomEmoji(
            packs = emptyList(),
            installedIds = emptySet(),
            locked = true,
            busyPacks = emptySet(),
            failedPacks = emptySet(),
            changeInstallation = { _, _ -> },
            dynamicOrder = false,
            onPackOrder = {},
            reorderBusy = false,
            reorder = {},
            rows = emptyList(),
            recentIds = emptyList(),
            loadPack = {},
            failed = false,
            retry = {},
            observeCustomEmoji = { current },
            observeFile = { file },
            downloadFile = { error("The fixture must not start a download") },
            onPick = { picked += it.customEmojiId },
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val premium = context.getString(R.string.sticker_panel_premium_badge)

        compose.setContent {
            BeyGramTheme { DockCustomEmojiCell(emoji.customEmojiId, dock, animated = false) }
        }
        val cell = compose.onNodeWithContentDescription(emoji.emoji)
        cell.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, premium))

        // A non-null local path selects the decorative artwork path, rather than the fallback Text.
        compose.runOnIdle {
            file.value = MediaFileState(id = 42, localPath = context.cacheDir.resolve("fixture.webp").path)
        }
        cell.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, premium)).performClick()
        compose.runOnIdle { assertEquals(listOf(emoji.customEmojiId), picked) }
    }
}
