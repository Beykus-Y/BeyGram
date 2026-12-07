package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.data.media.CaptureRetryState
import com.beykus.beygram.data.media.OutgoingMediaImporter
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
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
