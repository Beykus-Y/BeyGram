package com.beykus.beygram.ui.screens.chat

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ComposerStickerSuggestionsTest {
    @Test
    fun keepsCompleteEmojiGraphemes() {
        listOf("👩🏽‍💻", "🇫🇷", "1️⃣", "❤️").forEach { emoji ->
            assertEquals(emoji, composerStickerEmoji(" $emoji "))
        }
    }

    @Test
    fun rejectsOrdinaryInputAndMultipleEmoji() {
        listOf("", "hello", "1", "🏽", "👋🙂", "👋 hello", "A️").forEach { text ->
            assertNull(composerStickerEmoji(text))
        }
    }
}
