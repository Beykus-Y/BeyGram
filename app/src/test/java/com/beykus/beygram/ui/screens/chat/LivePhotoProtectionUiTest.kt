package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.R
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LivePhotoProtectionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun protectedMessageHasNoCompanionAccessAndUpdatedRightsAreObserved() {
        val chat = ChatPreview(1, "chat", "c", UiText.Raw(""), "", 0, 0)
        val media = MessageMedia(MediaKind.Photo, 1, mimeType = "image/jpeg", livePhotoVideoFileId = 7)
        var message by mutableStateOf(ChatMessage(20, 1, "", "", isOutgoing = false, media = media, canBeSaved = false))
        val observed = mutableListOf<Int>()
        val downloaded = mutableListOf<Int>()
        val label = RuntimeEnvironment.getApplication().getString(R.string.media_live_photo_play)
        compose.setContent {
            BeyGramTheme {
                val item = MediaViewerItem(message.id, media, chatId = chat.id,
                    livePhotoAllowed = message.allowsIncomingLivePhotoIn(chat))
                MediaViewer(pages = listOf(item), selectedId = message.id, onSelect = {},
                    observeFile = { id -> observed.add(id); MutableStateFlow(MediaFileState(id)) },
                    downloadFile = { downloaded.add(it) }, onViewed = {}, onClose = {})
            }
        }
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { assertFalse(7 in observed); assertFalse(7 in downloaded) }
        compose.runOnIdle { message = message.copy(canBeSaved = true) }
        compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, downloaded.count { it == 7 }) }
        compose.runOnIdle { message = message.copy(canBeSaved = false) }
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, downloaded.count { it == 7 }) }
    }
}
