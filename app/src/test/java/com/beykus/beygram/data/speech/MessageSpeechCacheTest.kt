package com.beykus.beygram.data.speech

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MessageSpeechCacheTest {
    @Test
    fun revokedOwnershipDuringStagingKeepsPreviousTranscript() = runBlocking {
        val cache = MessageSpeechCache(ApplicationProvider.getApplicationContext<Context>())
        val key = MessageSpeechKey("local-test", 2L, 3L, 4, SpeechLanguage("asr", "en"), "test")
        val previous = SpeechTranscript("en", listOf(SpeechWord("previous", 0L, 300L, false)))
        val discarded = SpeechTranscript("en", listOf(SpeechWord("discarded", 0L, 300L, false)))
        cache.save(key, previous)
        assertEquals(previous, cache.read(key))

        var ownershipChecks = 0
        cache.save(key, discarded) { ++ownershipChecks == 1 }

        assertEquals(2, ownershipChecks)
        assertEquals(previous, cache.read(key))
    }
}
