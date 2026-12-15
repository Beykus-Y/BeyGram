package com.beykus.beygram.ui.screens.theme

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.WallpaperSolidChoices
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-xhdpi")
class WallpaperResetSelectionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun resetFromPatternsShowsTheCurrentNoWallpaperChoice() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val initial = ChatWallpaper.Solid(WallpaperSolidChoices.first())
        var config by mutableStateOf(AppearanceConfig(wallpaper = initial))
        compose.setContent {
            BeyGramTheme {
                AppearanceWallpapersPage(
                    draft = config,
                    systemDark = false,
                    onDraftChange = { config = it },
                    onDraftChangeContinuous = { error("Reset is a discrete change") },
                    onOpenPreview = {},
                )
            }
        }

        compose.onNodeWithText(app.getString(R.string.appearance_wallpaper_patterns))
            .performScrollTo().performClick()
        compose.runOnIdle { assertEquals(initial, config.wallpaper) }
        val noneTile = hasText(app.getString(R.string.wallpaper_option_none)) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onNode(noneTile).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.wallpaper_reset)).performScrollTo().performClick()

        compose.onNode(noneTile).performScrollTo().assertIsSelected()
        compose.runOnIdle { assertEquals(ChatWallpaper.None, config.wallpaper) }
    }
}
