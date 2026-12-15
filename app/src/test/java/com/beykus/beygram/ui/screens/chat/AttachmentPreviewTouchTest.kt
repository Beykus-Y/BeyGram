package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.media.CaptureRetryState
import com.beykus.beygram.data.media.OutgoingMediaImporter
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.ui.theme.BeyGramTheme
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
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class AttachmentPreviewTouchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun previewCenterOpensPhotoInsteadOfRemovingIt() = verifyPreviewTap(LayoutDirection.Ltr)

    @Test fun previewCenterIsAlsoSafeWhenRemoveIsMirrored() = verifyPreviewTap(LayoutDirection.Rtl)

    private fun verifyPreviewTap(direction: LayoutDirection) {
        val context = RuntimeEnvironment.getApplication()
        val photo = OutgoingMedia(
            path = "/fixture/attachment-photo.jpg",
            fileName = "attachment-photo.jpg",
            mimeType = "image/jpeg",
            kind = MediaKind.Photo,
            size = 1L,
        )
        lateinit var attachments: AttachmentState
        compose.setContent {
            BeyGramTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    val scope = rememberCoroutineScope()
                    attachments = androidx.compose.runtime.remember {
                        AttachmentState(
                            chatId = 1L,
                            context = context,
                            importer = OutgoingMediaImporter(context, "test"),
                            scope = scope,
                            pendingState = mutableStateOf(arrayListOf(photo)),
                            errorState = mutableStateOf(null),
                            viewOnceState = mutableStateOf(false),
                            editorState = mutableStateOf(null),
                            captureRetry = mutableStateOf(CaptureRetryState.Empty),
                            qualityState = mutableStateOf(hashMapOf()),
                            sendMedia = { _, _, _, _ -> error("A preview must not send") },
                            sendSticker = { _, _ -> error("A preview must not send") },
                            sendExtra = { _, _ -> error("A preview must not send") },
                        )
                    }
                    AttachmentPanel(attachments, { MutableStateFlow(MediaFileState(it)) }, {})
                }
            }
        }

        // A semantic click bypasses the corner target; real pointer dispatch exposes the overlap.
        compose.onNodeWithContentDescription(context.getString(R.string.composer_edit_photo_named, photo.fileName))
            .performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(listOf(photo), attachments.pending)
            assertEquals(photo, attachments.editor?.replaceItem)
            attachments.cancelPhotoEditor()
        }
        compose.onNodeWithContentDescription(context.getString(R.string.composer_remove_attachment_named, photo.fileName))
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
            .performTouchInput { click(center) }
        compose.runOnIdle { assertTrue(attachments.pending.isEmpty()) }
    }
}
