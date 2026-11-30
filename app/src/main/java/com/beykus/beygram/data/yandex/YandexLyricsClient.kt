package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderResult
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.GeneralSecurityException

private const val LYRICS_FORMAT_LRC = "LRC"
private const val LYRICS_FORMAT_TEXT = "TEXT"

/**
 * Signed lyrics requests and their redacted reports. [key] is the lyrics signing key; blank means lyrics are
 * unavailable and nothing is sent. Moved out of [YandexApi] unchanged, so the request sequence and reports are the same.
 */
internal class YandexLyricsClient(
    private val http: YandexHttp,
    /** Clock for the lyrics timeStamp, in milliseconds. */
    private val clock: () -> Long,
) {
    /**
     * Lyrics as a link to a file. The request is signed (see [YandexSigning.lyricsSign]) with the SIGN_KEY secret; without
     * the key nothing is sent. LRC is asked first. When the service has no synced lyrics (404, a 2xx without a link, or a
     * file with no time-tagged line) one TEXT request follows. Track ids of the form "id:albumId" use the id only.
     * The file is fetched without the token. Returns the result and a redacted report: format, status codes, key names,
     * value types and line counts. No token, sign, link, lyrics text or track id goes into the report.
     */
    fun lyricsWithReport(token: String, trackId: String, key: String): Pair<ProviderResult<ProviderLyrics>, String> {
        if (key.isBlank()) return ProviderResult.Failure(MusicProviderFailure.Unavailable) to "lyrics.sign=missing"
        val id = trackId.substringBefore(':')
        val synced = fetchLyrics(token, id, key, LYRICS_FORMAT_LRC)
        if (!synced.fallback) return synced.result to synced.report
        val text = fetchLyrics(token, id, key, LYRICS_FORMAT_TEXT)
        // Plain text found: use it. When the TEXT request only has no lyrics either (NotFound), the LRC outcome stands.
        // Any other TEXT failure (auth, network, server) is the real answer and must not be hidden behind that NotFound.
        val textFailure = (text.result as? ProviderResult.Failure)?.failure
        val result = if (textFailure == MusicProviderFailure.NotFound) synced.result else text.result
        return result to "${synced.report}; fallback=TEXT; ${text.report}"
    }

    /** One lyrics request in one format. [fallback] is set on an LRC attempt that found no synced text. */
    private class LyricsAttempt(val result: ProviderResult<ProviderLyrics>, val report: String, val fallback: Boolean)

    private fun fetchLyrics(token: String, trackId: String, key: String, format: String): LyricsAttempt {
        val prefix = "lyrics.format=$format"
        val timeStamp = (clock() / 1_000L).toString()
        val sign = try {
            YandexSigning.lyricsSign(trackId, timeStamp, key)
        } catch (e: GeneralSecurityException) {
            return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.Unknown), "$prefix; lyrics.sign=error", false)
        }
        val url = YandexConfig.API_BASE + "/tracks/$trackId/lyrics" +
            "?format=$format&timeStamp=$timeStamp&sign=${encode(sign)}"
        val response = try {
            http.get(url, token)
        } catch (e: IOException) {
            return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.Network), "$prefix; lyrics.api=network", false)
        }
        val root = try { JSONObject(response.body) } catch (e: JSONException) { null }
        val head = "$prefix; lyrics.api=${response.code}; " +
            (root?.let { shapeSummary(it) } ?: "body is not JSON (${response.body.length} chars)")
        if (response.code == 404) {
            return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.NotFound), head, fallback = true)
        }
        if (response.code !in 200..299) {
            return LyricsAttempt(ProviderResult.Failure(YandexAuth.failureForCode(response.code)), head, fallback = false)
        }
        val info = root?.optJSONObject("result")
            ?: return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.ServiceChanged), head, fallback = format == LYRICS_FORMAT_LRC)
        val link = info.optString("downloadUrl").takeIf { it.isNotBlank() }
            ?: return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.ServiceChanged), head, fallback = format == LYRICS_FORMAT_LRC)
        val holder = info.optJSONObject("major")?.optString("name")?.takeIf { it.isNotBlank() }
        val file = try {
            http.get(link)
        } catch (e: IOException) {
            return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.Network), "$head; lyrics.file=network", fallback = false)
        }
        val fileHead = "$head; lyrics.file=${file.code}"
        if (file.code !in 200..299) {
            return LyricsAttempt(ProviderResult.Failure(YandexAuth.failureForCode(file.code)), fileHead, fallback = false)
        }
        val nonEmpty = file.body.lineSequence().count { it.isNotBlank() }
        val tagged = file.body.lineSequence().count {
            val line = it.trim()
            line.startsWith("[") && line.getOrNull(1)?.isDigit() == true
        }
        val report = "$fileHead, lines=$nonEmpty, timeTagged=$tagged"
        if (format == LYRICS_FORMAT_LRC) {
            val lines = YandexSigning.parseLrc(file.body)
            return if (lines.isNotEmpty()) {
                LyricsAttempt(ProviderResult.Success(ProviderLyrics(lines, null, holder)), report, fallback = false)
            } else {
                LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.NotFound), report, fallback = true)
            }
        }
        val plain = YandexSigning.plainLyricsText(file.body)
            ?: return LyricsAttempt(ProviderResult.Failure(MusicProviderFailure.NotFound), report, fallback = false)
        return LyricsAttempt(ProviderResult.Success(ProviderLyrics(emptyList(), plain, holder)), report, fallback = false)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
