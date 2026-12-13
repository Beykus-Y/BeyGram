package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.data.media.CaptureRetryState
import com.beykus.beygram.data.media.OutgoingMediaImporter
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AttachmentVisualPickerRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun failedFirstPhotoShowsRetryInThePanelWithoutActivatingTheAttachmentComposer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var pickerLaunches = 0
        lateinit var state: AttachmentState
        compose.setContent {
            val scope = rememberCoroutineScope()
            state = remember {
                AttachmentState(
                    chatId = 1L,
                    context = context,
                    importer = OutgoingMediaImporter(context, "test"),
                    scope = scope,
                    pendingState = mutableStateOf(arrayListOf()),
                    errorState = mutableStateOf(null),
                    viewOnceState = mutableStateOf(false),
                    editorState = mutableStateOf(null),
                    captureRetry = mutableStateOf(CaptureRetryState.Empty),
                    qualityState = mutableStateOf(hashMapOf()),
                    sendMedia = { _, _, _, _ -> error("Recovery must not send") },
                    sendSticker = { _, _ -> error("Recovery must not send") },
                    sendExtra = { _, _ -> error("Recovery must not send") },
                    preparePickerMedia = { _, _ -> error("Fixture photo unavailable") },
                ).also { it.pickPhotos = { pickerLaunches++ } }
            }
            BeyGramTheme {
                AttachmentPanel(
                    state = state,
                    observeFile = { id -> MutableStateFlow(MediaFileState(id = id)) },
                    onDownloadFile = {},
                    allowViewOnce = false,
                    embedded = false,
                )
            }
        }
        val retry = compose.onNodeWithText(context.getString(R.string.common_retry))
        retry.assertDoesNotExist()
        compose.runOnIdle {
            state.prepare(listOf(Uri.parse("content://fixture/missing")), asDocument = false, fromVisualPicker = true)
        }
        compose.waitForIdle()
        retry.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(state.pending.isEmpty())
            assertFalse(state.active)
            assertFalse(state.importing)
            assertEquals(1, pickerLaunches)
        }
    }
}
