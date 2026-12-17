package com.beykus.beygram.data.soundcloud

import com.beykus.beygram.data.music.provider.LyricLine
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.domain.lyrics.EnhancedLrcParser
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.regex.Pattern

/**
 * Lyrics of a SoundCloud track from the public LRCLIB database (`https://lrclib.net`). SoundCloud titles are often
 * noisy (`prod. by ...`, `[Official Audio]`, `(Slowed + Reverb)`), so the search normalizes the title and tries the
 * loader name as the artist when the title carries no performer.
 */
internal class SoundCloudLyricsClient(
    private val http: SoundCloudHttp = SoundCloudHttp(userAgent = LRCLIB_USER_AGENT),
) {
    fun fetch(track: ScTrack): ProviderResult<ProviderLyrics> {
        val names = candidateNames(track)
        val durationSeconds = (track.durationMs / 1_000L).takeIf { it > 0L }?.toInt()

        // 1. Exact lookup with the raw title and each candidate artist.
        for ((title, artist) in names) {
            val url = buildUrl("/api/get", mapOf(
                "track_name" to title,
                "artist_name" to artist,
            ) + (durationSeconds?.let { mapOf("duration" to it.toString()) } ?: emptyMap()))
            val response = http.get(url, LRCLIB_HEADERS) ?: return ProviderResult.Failure(MusicProviderFailure.Network)
            if (response.code == 429) return ProviderResult.Failure(MusicProviderFailure.RateLimited)
            if (response.code in 200..299) {
                val obj = runCatching { JSONObject(response.body) }.getOrNull()
                parseRecord(obj)?.let { return ProviderResult.Success(it) }
            }
        }

        // 2. Search by the normalized title and artist; pick a candidate with close duration when possible.
        for ((title, artist) in names) {
            val url = buildUrl("/api/search", mapOf(
                "track_name" to normalizeTitle(title),
                "artist_name" to artist,
            ))
            val response = http.get(url, LRCLIB_HEADERS)
            if (response != null && response.code == 429) return ProviderResult.Failure(MusicProviderFailure.RateLimited)
            if (response != null && response.code in 200..299) {
                val array = runCatching { JSONArray(response.body) }.getOrNull()
                parseBest(array, track.durationMs)?.let { return ProviderResult.Success(it) }
            }
        }

        // 3. Last resort: a free-text query.
        val first = names.firstOrNull()
        if (first != null) {
            val url = buildUrl("/api/search", mapOf("q" to "${normalizeTitle(first.first)} ${first.second}".trim()))
            val response = http.get(url, LRCLIB_HEADERS)
            if (response != null && response.code in 200..299) {
                val array = runCatching { JSONArray(response.body) }.getOrNull()
                parseBest(array, track.durationMs)?.let { return ProviderResult.Success(it) }
            }
        }
        return ProviderResult.Failure(MusicProviderFailure.NotFound)
    }

    /** (title, artist) pairs to try, most likely first. */
    internal fun candidateNames(track: ScTrack): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        val rawTitle = track.title.trim()
        val uploader = track.artist.trim()
        val split = splitArtistTitle(rawTitle)
        if (split != null) {
            result += split.second to split.first
            result += normalizeTitle(split.second) to split.first
        }
        if (uploader.isNotBlank()) {
            result += rawTitle to uploader
            result += normalizeTitle(rawTitle) to uploader
        }
        if (split != null && uploader.isNotBlank() && split.first != uploader) {
            result += normalizeTitle(split.second) to split.first
            result += normalizeTitle(split.second) to uploader
        }
        return result.distinct().filter { it.first.isNotBlank() && it.second.isNotBlank() }
    }

    internal fun splitArtistTitle(title: String): Pair<String, String>? {
        val dash = title.indexOf(" - ")
        if (dash <= 0 || dash >= title.length - 3) return null
        val artist = title.substring(0, dash).trim()
        val name = title.substring(dash + 3).trim()
        if (artist.isBlank() || name.isBlank()) return null
        return artist to name
    }

    internal fun normalizeTitle(title: String): String {
        var text = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        // Drop bracketed decorations first, including nested ones.
        var previous: String
        do {
            previous = text
            text = BRACKETS.matcher(text).replaceAll(" ")
        } while (text != previous)
        val cut = NOISE_MARKERS.map { text.indexOf(it) }.filter { it >= 0 }.minOrNull()
        if (cut != null) text = text.substring(0, cut)
        text = text.replace('_', ' ')
        text = text.replace(Regex("\\s+"), " ").trim()
        text = text.trim('-', ' ', '|')
        return text.ifBlank { title.trim() }
    }

    private fun parseBest(array: JSONArray?, durationMs: Long): ProviderLyrics? {
        if (array == null) return null
        var best: Pair<ProviderLyrics, Long>? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val lyrics = parseRecord(obj) ?: continue
            val duration = (obj.optDouble("duration", 0.0) * 1_000.0).toLong()
            val diff = if (duration > 0L && durationMs > 0L) kotlin.math.abs(duration - durationMs) else 0L
            // A candidate far longer or shorter than the track is another recording or another song entirely.
            if (duration > 0L && durationMs > 0L && diff > MAX_DURATION_DIFF_MS) continue
            if (best == null || diff < best.second) best = lyrics to diff
        }
        return best?.first
    }

    private fun parseRecord(obj: JSONObject?): ProviderLyrics? {
        if (obj == null) return null
        val synced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced != null) {
            val (mode, rich) = EnhancedLrcParser.parse(synced)
            if (mode != LyricsSyncMode.Plain && rich.isNotEmpty()) {
                val lines = rich.map { LyricLine(timeMs = (it.startMs ?: 0L).coerceAtLeast(0L), text = it.text) }
                if (lines.any { it.text.isNotBlank() }) {
                    return ProviderLyrics(lines = lines, plainText = plain, copyrightHolder = null)
                }
            }
        }
        if (plain != null) {
            return ProviderLyrics(lines = emptyList(), plainText = plain, copyrightHolder = "LRCLIB")
        }
        return null
    }

    private fun buildUrl(path: String, query: Map<String, String>): String {
        val builder = okhttp3.HttpUrl.Builder().scheme("https").host("lrclib.net")
        path.split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build().toString()
    }

    companion object {
        /** Candidates whose length differs by more than 10 seconds are not the same recording. */
        private const val MAX_DURATION_DIFF_MS = 10_000L
        private const val LRCLIB_USER_AGENT = "BeyGram/Android (https://github.com/Beykus-Y/BeyGram)"
        private val LRCLIB_HEADERS = mapOf(
            "User-Agent" to LRCLIB_USER_AGENT,
            "Accept" to "application/json",
        )
        private val BRACKETS = Pattern.compile("\\([^()]*\\)|\\[[^\\[\\]]*\\]|\\{[^{}]*\\}")
        private val NOISE_MARKERS = listOf(
            "prod. by", "prod by", "produced by", "official audio", "official video", "lyrics",
            "slowed", "reverb", "sped up", "speed up", "nightcore", "remaster", "out now",
            "free download", "download", "(mp3)", "(wav)",
        )
    }
}
