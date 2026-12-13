package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.domain.model.ChatSearchFilter
import com.beykus.beygram.domain.repository.ConversationRepository
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatSearchRetryTest {
    @Test
    fun retryOnEmptyFilteredPageKeepsItsCursorQueryAndFilter() = runTest {
        val requests = mutableListOf<List<Any?>>()
        val filter = ChatSearchFilter(fromDateSeconds = 123L)
        val controller = createController(filter, 700L, requests)
        controller.retrySearch()
        runCurrent()

        assertEquals(listOf(listOf(99L, "old", 700L, filter)), requests)
        assertEquals(0, controller.searchRetry)
    }

    @Test
    fun retryWhenFirstPageFailedRestartsTheCurrentCriteria() = runTest {
        val requests = mutableListOf<List<Any?>>()
        val filter = ChatSearchFilter(fromDateSeconds = 123L)
        val controller = createController(filter, 0L, requests)
        controller.retrySearch()
        runCurrent()

        assertEquals(emptyList<List<Any?>>(), requests)
        assertEquals(1, controller.searchRetry)
        assertEquals(filter, controller.searchFilter)
        assertEquals("old", controller.searchQuery)
    }

    private fun TestScope.createController(
        filter: ChatSearchFilter,
        cursor: Long,
        requests: MutableList<List<Any?>>,
    ): ChatSearchController {
        val type = ConversationRepository::class.java
        val repository = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            check(method.name.startsWith("searchMessages"))
            val invocation = checkNotNull(args)
            requests += invocation.take(4)
            // This suspend interface returns Result; resume it normally with a repository error.
            @Suppress("UNCHECKED_CAST")
            (invocation.last() as Continuation<Result<Any?>>)
                .resume(Result.failure(IllegalStateException("Offline")))
            COROUTINE_SUSPENDED
        } as ConversationRepository
        return ChatSearchController(
            chatId = 99L,
            forumTopicId = 0L,
            conversation = repository,
            context = ApplicationProvider.getApplicationContext<Context>(),
            scope = backgroundScope,
            cancelActiveJump = {},
            onJumpToMessage = { _, _ -> },
            onError = {},
            searchingState = mutableStateOf(true),
            searchQueryState = mutableStateOf("old"),
            searchFilterState = mutableStateOf(filter),
            searchResultsState = mutableStateOf(emptyList()),
            searchNextIdState = mutableLongStateOf(cursor),
            searchTotalCountState = mutableIntStateOf(0),
            searchGenerationState = mutableIntStateOf(0),
            searchBusyState = mutableStateOf(false),
            searchErrorState = mutableStateOf("Offline"),
            searchRefreshingState = mutableStateOf(false),
            searchRetryState = mutableIntStateOf(0),
            searchMatchSessionState = mutableStateOf(ChatSearchMatchSession()),
            searchMatchGenerationState = mutableIntStateOf(0),
        )
    }
}
