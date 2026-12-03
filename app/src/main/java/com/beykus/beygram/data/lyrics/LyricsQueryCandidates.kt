package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.music.TrackIdentity
import java.io.File
import java.util.Locale

/** A source that can perform one bounded alternate metadata query. */
interface AlternateLyricsSource {
    suspend fun fetchAlternative(identity: TrackIdentity): com.beykus.beygram.domain.lyrics.LyricsFetchResult
}

/** Deterministic query variants; the caller must exhaust the original lookup first. */
internal object LyricsQueryCandidates {
    private val extension = Regex("(?i)\\.(mp3|m4a|aac|ogg|opus|flac|wav|wma)$")
    private val versions = Regex("(?i)\\s*[\\[(]\\s*(?:(?:slowed|speed(?:ed)?\\s*up|sped\\s*up|reverb|nightcore)\\s*(?:[+&,/-]\\s*)?)+[\\])]\\s*$")
    private val bareVersion = Regex("(?i)\\s+(?:-\\s*)?(?:(?:slowed|speed(?:ed)?\\s*up|sped\\s*up|reverb|nightcore)(?:\\s*[+&,/]\\s*|\\s*$))+$")
    private val technical = Regex("(?i)\\s*[\\[(]\\s*(?:\\d{2,4}\\s*kbps|mp3|flac|aac|opus)\\s*[\\])]\\s*$")
    private val separator = Regex("\\s*[-–—_]+\\s*")
    private val whitespace = Regex("\\s+")
    private val privateTokens = Regex("(?i)(?<![\\p{L}\\p{N}])(?:@[^\\s]+|https?://[^\\s]+|t\\.me/[^\\s]+)")

    fun generate(identity: TrackIdentity): List<TrackIdentity> {
        val result = mutableListOf<TrackIdentity>()
        val seen = mutableSetOf(key(identity.artist.trim(), identity.title.trim()))
        fun add(artist: String, title: String) {
            val a = clean(artist)
            val t = clean(title)
            if (t.isBlank() || !seen.add(key(a, t))) return
            result += identity.copy(artist = a, title = t)
        }
        val artist = clean(identity.artist)
        val title = clean(identity.title)
        add(artist, title)
        add(artist, stripVersion(title))
        if (artist.isNotBlank()) add(title, artist)
        val fields = listOf(title, artist, identity.localFilePath?.let { File(it).name }.orEmpty())
        for (field in fields) {
            val value = stripVersion(clean(field))
            val pieces = value.split(separator).filter { it.isNotBlank() }.take(16)
            if (pieces.size > 1) {
                for (i in 1 until pieces.size) {
                    val left = pieces.take(i).joinToString(" ")
                    val right = pieces.drop(i).joinToString(" ")
                    add(left, right)
                    add(right, left)
                }
            } else {
                val words = value.split(' ').filter { it.isNotBlank() }.take(16)
                for (i in 1 until words.size) {
                    val left = words.take(i).joinToString(" ")
                    val right = words.drop(i).joinToString(" ")
                    add(left, right)
                    add(right, left)
                }
            }
        }
        if (artist.isBlank()) add("", stripVersion(title))
        return result
    }

    private fun clean(value: String): String {
        var current = value.take(512).replace(privateTokens, " ").replace(Regex("[‐‑‒–—−]"), "-").trim()
            .replace(extension, "").replace(whitespace, " ")
        var previous: String
        do {
            previous = current
            current = current.replace(technical, "").trim()
        } while (current != previous)
        return current
    }

    private fun stripVersion(value: String): String = value.replace(versions, "").replace(bareVersion, "").trim()
    private fun key(artist: String, title: String): String =
        "${artist.lowercase(Locale.ROOT)}\u0000${title.lowercase(Locale.ROOT)}"
}
