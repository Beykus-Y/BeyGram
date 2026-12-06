package com.beykus.beygram.ui.screens.contacts

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ContactPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A contact row used to be an unlabelled clickable row with separate text stops. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w320dp-h640dp-xhdpi", application = Application::class)
class ContactRowAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private val contact = ContactPreview(
        userId = 42L,
        title = "Анна Петрова",
        subtitle = "@anya",
        photo = null,
        avatarColorArgb = 0L,
        phone = "+7 (923) 123-45-67"
    )

    @Test
    fun rowIsOneLabelledStopWithItsOwnActions() {
        val moreActions = RuntimeEnvironment.getApplication().getString(R.string.feature_more_actions)
        compose.setContent {
            BeyGramTheme {
                ContactRow(
                    contact = contact,
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                    enabled = true,
                    onClick = {},
                    onEdit = {},
                    onDelete = {},
                    onShare = {},
                    onCopy = {},
                    onCopyUsername = {}
                )
            }
        }

        val node = compose.onNodeWithContentDescription("Анна Петрова, @anya").fetchSemanticsNode()
        val actions = node.config[SemanticsProperties.CustomActions]
        assertTrue(actions.any { it.label == moreActions })
    }
}
