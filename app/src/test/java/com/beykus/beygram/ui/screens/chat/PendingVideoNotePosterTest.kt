package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class PendingVideoNotePosterTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun missingRawAndAReusedPendingRowDoNotShowAnEarlierFrame() {
        val note = mutableStateOf(pending("A"))
        val lateFrame = CompletableDeferred<ImageBitmap?>()
        compose.setContent {
            BeyGramTheme {
                PendingVideoNoteBubble(note.value) { path ->
                    when (path) {
                        "A" -> ImageBitmap(2, 2)
                        "C" -> withContext(NonCancellable) { lateFrame.await() }
                        else -> null // raw disappeared, or the reader could not decode it
                    }
                }
            }
        }

        val poster = compose.onNodeWithTag("pending-video-note-poster")
        poster.assertExists()
        compose.runOnIdle { note.value = pending("B") }
        poster.assertDoesNotExist()
        compose.runOnIdle { note.value = pending("C") }
        poster.assertDoesNotExist()
        // The row leaves processing before C's decode returns.
        compose.runOnIdle { note.value = pending("C").copy(processing = false, rawPreviewPath = null) }
        compose.runOnIdle { lateFrame.complete(ImageBitmap(2, 2)) }
        poster.assertDoesNotExist()
    }

    private fun pending(session: String) = PendingVideoNote(
        chatId = 1L,
        sessionName = session,
        processing = true,
        rawPreviewPath = session,
    )
}
