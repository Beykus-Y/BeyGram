package com.beykus.beygram.ui.screens.theme

import android.app.Application
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h570dp-xhdpi")
class AppearancePreviewAccessibilityUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun palettePreviewUsesActionLabelInsteadOfSampleMessages() {
        var opened = 0
        val app = ApplicationProvider.getApplicationContext<Application>()
        compose.setContent {
            BeyGramTheme {
                AppearanceColorsPage(
                    draft = AppearanceConfig(),
                    systemDark = false,
                    onDraftChange = {},
                    onOpenCustomColors = {},
                    onOpenPreview = { opened++ },
                    onResetAll = {}
                )
            }
        }

        val label = app.getString(R.string.appearance_preview_open_description)
        compose.onNode(hasContentDescription(label) and hasClickAction()).performClick()
        compose.onNodeWithText(app.getString(R.string.theme_preview_incoming)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.theme_preview_outgoing)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, opened) }
    }
}
