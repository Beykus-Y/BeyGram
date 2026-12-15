package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.data.media.CaptureRetryState
import com.beykus.beygram.data.media.OutgoingMediaImporter
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AttachmentDraftBackTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun visualPickerFailureCanReopenThePickerWithoutLosingTheDraftOrOnCancel() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val draft = OutgoingMedia(
            path = "/fixture/draft.jpg", fileName = "draft.jpg",
            mimeType = "image/jpeg", kind = MediaKind.Photo, size = 1L,
        )
        val recovered = draft.copy(path = "/fixture/recovered.jpg", fileName = "recovered.jpg")
        var selections = 0
        var pickerLaunches = 0
        val state = AttachmentState(
            chatId = 1L,
            context = context,
            importer = OutgoingMediaImporter(context, "test"),
            scope = backgroundScope,
            pendingState = mutableStateOf(arrayListOf(draft)),
            errorState = mutableStateOf(null),
            viewOnceState = mutableStateOf(false),
            editorState = mutableStateOf(null),
            captureRetry = mutableStateOf(CaptureRetryState.Empty),
            qualityState = mutableStateOf(hashMapOf()),
            sendMedia = { _, _, _, _ -> error("Reselection must not send") },
            sendSticker = { _, _ -> error("Reselection must not send") },
            sendExtra = { _, _ -> error("Reselection must not send") },
            preparePickerMedia = { _, _ ->
                if (++selections == 1) error("Picker source unavailable")
                recovered
            },
        )
        state.pickPhotos = { pickerLaunches++ }

        state.prepare(listOf(Uri.parse("content://fixture/missing")), asDocument = false, fromVisualPicker = true)
        runCurrent()
        assertFalse(state.importing)
        assertTrue(state.canReselectVisualMedia)
        assertEquals(listOf(draft), state.pending)
        state.reselectVisualMedia()
        assertEquals(1, pickerLaunches)

        state.prepare(emptyList(), asDocument = false, fromVisualPicker = true)
        assertTrue(state.canReselectVisualMedia)
        assertEquals(listOf(draft), state.pending)

        state.prepare(listOf(Uri.parse("content://fixture/next")), asDocument = false, fromVisualPicker = true)
        runCurrent()
        assertFalse(state.importing)
        assertFalse(state.canReselectVisualMedia)
        assertEquals(listOf(draft, recovered), state.pending)
    }

    @Test
    fun backClosesTheMenuThenRequiresConfirmationWithoutLosingStagedFiles() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pending = OutgoingMedia(path = "/fixture/draft.jpg", fileName = "draft.jpg",
            mimeType = "image/jpeg", kind = MediaKind.Photo, size = 1L)
        val state = AttachmentState(
            chatId = 1L,
            context = context,
            importer = OutgoingMediaImporter(context, "test"),
            scope = backgroundScope,
            pendingState = mutableStateOf(arrayListOf(pending)),
            errorState = mutableStateOf(null),
            viewOnceState = mutableStateOf(true),
            editorState = mutableStateOf(null),
            captureRetry = mutableStateOf(CaptureRetryState.Empty),
            qualityState = mutableStateOf(hashMapOf()),
            sendMedia = { _, _, _, _ -> error("Back must not send") },
            sendSticker = { _, _ -> error("Back must not send") },
            sendExtra = { _, _ -> error("Back must not send") },
        )

        state.toggleMenu()
        state.backFromComposer()
        assertFalse(state.menuOpen)
        assertFalse(state.discardConfirmationOpen)
        assertEquals(listOf(pending), state.pending)

        state.backFromComposer()
        assertTrue(state.discardConfirmationOpen)
        assertEquals(listOf(pending), state.pending)
        state.cancelDiscardConfirmation()
        assertFalse(state.discardConfirmationOpen)
        assertEquals(listOf(pending), state.pending)
        assertTrue(state.viewOnce)

        state.backFromComposer()
        state.discardAll()
        assertFalse(state.discardConfirmationOpen)
        assertTrue(state.pending.isEmpty())
    }
}
