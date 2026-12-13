package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "ru-rRU-w320dp-h480dp-xhdpi")
class EmojiRecoveryFailureNoticeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun failedRecoveryOffersAnAnnouncedErrorAndAnInlineRetry() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var requests = 0
        compose.setContent {
            BeyGramTheme { EmojiRecoveryFailureNotice(onRetry = { requests++ }) }
        }

        compose.onNodeWithText(app.getString(R.string.emoji_restore_recent_failed)).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithText(app.getString(R.string.common_retry)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }
}
