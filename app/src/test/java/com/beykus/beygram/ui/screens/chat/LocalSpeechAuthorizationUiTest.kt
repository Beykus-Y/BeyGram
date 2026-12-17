package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.data.speech.MessageSpeechCache
import com.beykus.beygram.data.speech.SpeechTranscript
import com.beykus.beygram.data.speech.SpeechWord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalSpeechAuthorizationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun replacingSameSlotWhileCollectionIsStoppedCannotShowOldReadyState() {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        owner.registry.currentState = Lifecycle.State.STARTED
        val cache = MessageSpeechCache()
        cache.authorized("legacy", Any())
        val previous = MutableStateFlow<Map<Long, LocalSpeechState>>(mapOf(7L to
            LocalSpeechState.Ready(SpeechTranscript("en", listOf(SpeechWord("old result", 0L, 300L, false))))))
        val authorization = mutableStateOf(cache.activeSessions.value["legacy"])
        val source = mutableStateOf<StateFlow<Map<Long, LocalSpeechState>>>(previous)
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                val states = collectLocalSpeechStates(authorization.value, source.value)
                Text(if (states.isEmpty()) "no transcript" else "transcript ready")
            }
        }
        compose.onNodeWithText("transcript ready").assertIsDisplayed()

        // Conflate sign-out and new sign-in into one composition, with collection paused.
        compose.runOnIdle {
            owner.registry.currentState = Lifecycle.State.CREATED
            cache.revoke("legacy")
            cache.authorized("legacy", Any())
            authorization.value = cache.activeSessions.value["legacy"]
            source.value = MutableStateFlow(emptyMap())
        }
        compose.onNodeWithText("no transcript").assertIsDisplayed()
        compose.runOnIdle {
            cache.revoke("legacy")
            authorization.value = null
            source.value = previous // No authorized lease: even a populated source reads as empty.
            owner.registry.currentState = Lifecycle.State.STARTED
        }
        compose.onNodeWithText("no transcript").assertIsDisplayed()
    }
}
