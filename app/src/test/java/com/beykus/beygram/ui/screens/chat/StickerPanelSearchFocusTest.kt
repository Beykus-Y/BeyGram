package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-xhdpi")
class StickerPanelSearchFocusTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun leavingSearchReturnsFocusToTheSearchButton() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            BeyGramTheme {
                var view by remember { mutableStateOf(StickerPanelView().showFavorites()) }
                StickerPanelNavigationHeader(
                    view = view,
                    placeholder = "Search",
                    onQueryChange = { view = view.updateQuery(it) },
                    onBack = { view = checkNotNull(view.back()) },
                    onSearch = { view = view.openSearch() },
                    onClose = { error("Back from search must not close the picker") },
                    onSelectTab = { view = view.switchTab(it) },
                )
            }
        }

        val search = compose.onNodeWithContentDescription(app.getString(R.string.sticker_panel_search))
        search.performClick()
        val field = compose.onNode(hasSetTextAction())
        field.assertIsFocused().performTextInput("cat")
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        field.assertDoesNotExist()
        search.assertIsFocused()
        // The Favorites layer is still present: it can next return to the panel root.
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).assertExists()
    }
}
