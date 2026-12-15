package com.beykus.beygram.data.speech

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MessageSpeechCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val cache = MessageSpeechCache()
    private val key = MessageSpeechKey(2L, 3L, 4, SpeechLanguage("asr", "en"), "test")
    private val transcript = SpeechTranscript("en", listOf(SpeechWord("previous", 0L, 300L, false)))

    private fun authorize(account: String, owner: Any = Any()): MessageSpeechCache.Session {
        cache.authorized(account, owner)
        return checkNotNull(cache.activeSessions.value[account])
    }

    @Test
    fun laterLoginInSameSlotCannotReadOrPublishOldResult() {
        val first = authorize("legacy")
        cache.save(first, key, transcript) { true }
        assertEquals(transcript, cache.read(first, key))
        cache.revoke("legacy")
        assertFalse(cache.activeSessions.value.containsKey("legacy"))
        val second = authorize("legacy")
        cache.save(first, key, transcript) { fail("revoked session checked commit"); true }
        cache.whileCurrent(first) { fail("revoked session published") }
        assertNull(cache.read(first, key))
        assertNull(cache.read(second, key))
    }

    @Test
    fun removingSecondaryDoesNotEraseOtherAccountsOrRevokeReplacementOwner() {
        val firstOwner = Any()
        val previous = authorize("secondary", firstOwner)
        val primary = authorize("legacy")
        cache.save(previous, key, transcript) { true }
        cache.save(primary, key, transcript) { true }
        cache.revoke("secondary")
        val replacement = authorize("secondary")
        cache.revoke("secondary", firstOwner)
        assertNotSame(previous, replacement)
        assertSame(replacement, cache.activeSessions.value["secondary"])
        assertNull(cache.read(previous, key))
        assertNull(cache.read(replacement, key))
        assertEquals(transcript, cache.read(primary, key))
    }

    @Test
    fun cancelledResultCannotReplaceCacheAndRestartDoesNotRecoverIt() {
        val session = authorize("legacy")
        cache.save(session, key, transcript) { true }
        cache.save(session, key, transcript.copy(words = emptyList())) { false }
        assertEquals(transcript, cache.read(session, key))
        val restarted = MessageSpeechCache()
        restarted.authorized("legacy", Any())
        assertNull(restarted.read(checkNotNull(restarted.activeSessions.value["legacy"]), key))
    }

    @Test
    fun cacheBoundsEntriesAndKeepsRecentlyReadResults() {
        val session = authorize("legacy")
        (1L..32L).forEach { cache.save(session, key.copy(messageId = it), transcript) { true } }
        assertEquals(transcript, cache.read(session, key.copy(messageId = 1)))
        cache.save(session, key.copy(messageId = 33), transcript) { true }
        assertNull(cache.read(session, key.copy(messageId = 2)))
        assertEquals(transcript, cache.read(session, key.copy(messageId = 1)))
        val oversized = transcript.copy(words = listOf(SpeechWord("a".repeat(40_000), 0L, 300L, false)))
        cache.save(session, key.copy(messageId = 34), oversized) { true }
        assertNull(cache.read(session, key.copy(messageId = 34)))
    }

    @Test
    fun purgeRemovesLegacyEntryAndStagingWithoutFollowingLink() {
        val root = folder.newFolder()
        val other = root.resolve("unrelated").apply { mkdir() }
        val sentinel = other.resolve("sentinel").apply { writeText("keep") }
        val obsolete = root.resolve("bg-speech-transcripts-v1").apply { mkdir() }
        obsolete.resolve("transcript.json").writeText("old")
        obsolete.resolve("transcript.json.new").writeText("staged")
        Files.createSymbolicLink(obsolete.resolve("outside").toPath(), other.toPath())
        MessageSpeechCache.purgeLegacy(root)
        assertFalse(obsolete.exists())
        assertEquals("keep", sentinel.readText())
    }
}
