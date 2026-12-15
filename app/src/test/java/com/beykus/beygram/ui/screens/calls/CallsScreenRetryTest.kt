package com.beykus.beygram.ui.screens.calls

import android.app.Application
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.CallHistoryPage
import com.beykus.beygram.domain.model.CallRecord
import com.beykus.beygram.domain.model.CallStatus
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class CallsScreenRetryTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun failedRefreshOfCompleteCachedHistoryCanBeRetried() {
        val tabVisit = mutableIntStateOf(0)
        val requests = CopyOnWriteArrayList<String>()
        val firstPage = CallHistoryPage(listOf(call(1L, "Cached call")), "")
        val updatedPage = CallHistoryPage(listOf(call(2L, "Refreshed call")), "")

        compose.setContent {
            BeyGramTheme {
                // Leaving and returning to the tab recreates the composition, but not its ViewModel.
                key(tabVisit.intValue) {
                    CallsScreen(
                        loadCalls = { offset ->
                            requests += offset
                            when (requests.size) {
                                1 -> Result.success(firstPage)
                                2 -> Result.failure(IllegalStateException("Refresh failed"))
                                else -> Result.success(updatedPage)
                            }
                        },
                        observeFile = { MutableStateFlow(MediaFileState(it)) },
                        downloadFile = {}
                    )
                }
            }
        }

        compose.onNodeWithText("Cached call").assertIsDisplayed()
        compose.runOnIdle { tabVisit.intValue++ }
        compose.onNodeWithText("Cached call").assertIsDisplayed()
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.common_retry)).performClick()
        compose.onNodeWithText("Refreshed call").assertIsDisplayed()
        assertEquals(listOf("", "", ""), requests.toList())
    }

    @Test
    fun anEmptyPageWithACursorCanContinueToOlderCalls() {
        val requests = CopyOnWriteArrayList<String>()
        val app = RuntimeEnvironment.getApplication()
        compose.setContent {
            BeyGramTheme {
                CallsScreen(
                    loadCalls = { offset ->
                        requests += offset
                        when (offset) {
                            "" -> Result.success(CallHistoryPage(emptyList(), "older-calls"))
                            "older-calls" -> Result.success(CallHistoryPage(listOf(call(4L, "Older call")), ""))
                            else -> error("Unexpected call-history cursor")
                        }
                    },
                    observeFile = { MutableStateFlow(MediaFileState(it)) },
                    downloadFile = {},
                )
            }
        }

        val more = compose.onNodeWithText(app.getString(R.string.calls_show_more)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.calls_empty)).assertDoesNotExist()
        assertEquals(listOf(""), requests.toList())
        more.performClick()

        compose.onNodeWithText("Older call").assertIsDisplayed()
        more.assertDoesNotExist()
        assertEquals(listOf("", "older-calls"), requests.toList())
    }

    private fun call(id: Long, name: String) = CallRecord(
        messageId = id, chatId = 1L, title = name, photo = null, avatarColorArgb = 0L,
        isVideo = false, isOutgoing = false, status = CallStatus.Answered, durationSeconds = 60,
        dateSeconds = id
    )
}
