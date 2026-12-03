package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import org.json.JSONException
import org.json.JSONObject

/**
 * A special audio resource the service may hold for a track. Both are separate mixed files, not ranges of the
 * original: [KARAOKE] is a ready instrumental version of the same length, [SMART_PREVIEW] a short clip with its own
 * fades. The flags in `specialAudioResources` say only that the resource may exist; the answer of `/get-file-info`
 * decides whether it is really delivered (see [parseFileInfo]).
 */
internal enum class YandexSpecialAudio(val flag: String, val quality: String) {
    KARAOKE(flag = "karaoke", quality = "karaoke"),
    SMART_PREVIEW(flag = "smart_preview", quality = "smart_preview"),
    ;

    companion object {
        /** The resources named in `specialAudioResources`; unknown entries are ignored. */
        fun fromFlags(values: Collection<String>): Set<ProviderSpecialAudio> = entries.mapNotNullTo(LinkedHashSet()) { kind ->
            when {
                kind.flag !in values -> null
                kind == KARAOKE -> ProviderSpecialAudio.KARAOKE
                else -> ProviderSpecialAudio.SMART_PREVIEW
            }
        }

        /** The service quality that asks for [kind]. */
        fun qualityOf(kind: ProviderSpecialAudio): String = when (kind) {
            ProviderSpecialAudio.KARAOKE -> KARAOKE.quality
            ProviderSpecialAudio.SMART_PREVIEW -> SMART_PREVIEW.quality
        }
    }
}

/** One downloadable file answered by `/get-file-info`. [quality] is what the service actually returned. */
internal data class YandexFileInfo(
    /** Short-lived signed link. Never logged or stored. */
    val url: String,
    val codec: String,
    val bitrateKbps: Int,
    val quality: String,
    val durationMs: Long? = null,
)

/** What `/tracks/{id}/trailer` says about a short preview: its length, when the service reports one. */
internal data class YandexTrailer(val durationMs: Long?)

/** Codecs asked for both special resources: the profile the service serves them in. */
internal const val SPECIAL_AUDIO_CODECS = "mp3,aac,he-aac"

/**
 * `/get-file-info` (the legacy authorized path the Android client uses) and `/tracks/{id}/trailer`. No DRM is
 * bypassed: an encrypted or otherwise protected answer is rejected, and the caller never receives a signed URL it did
 * not ask for.
 */
internal object YandexSpecialAudioApi {
    private const val TRANSPORT = "raw"

    fun fileInfo(
        http: YandexHttp,
        token: String,
        trackId: String,
        quality: String,
        timeStamp: String,
        signKey: String,
    ): ProviderResult<YandexFileInfo> {
        if (signKey.isBlank()) return ProviderResult.Failure(MusicProviderFailure.Unavailable)
        val id = trackId.substringBefore(':').takeIf { it.isNotBlank() }
            ?: return ProviderResult.Failure(MusicProviderFailure.NotFound)
        val sign = try {
            YandexSigning.fileInfoSign(id, timeStamp, quality, SPECIAL_AUDIO_CODECS, TRANSPORT, signKey)
        } catch (e: java.security.GeneralSecurityException) {
            return ProviderResult.Failure(MusicProviderFailure.Unknown)
        }
        val url = YandexConfig.API_BASE + "/get-file-info" +
            "?ts=$timeStamp&trackId=${encode(id)}&quality=${encode(quality)}" +
            "&codecs=${encode(SPECIAL_AUDIO_CODECS)}&transports=$TRANSPORT&sign=${encode(sign)}"
        val response = try {
            http.get(url, token)
        } catch (e: IOException) {
            return ProviderResult.Failure(MusicProviderFailure.Network)
        }
        if (response.code !in 200..299) {
            return ProviderResult.Failure(YandexAuth.failureForCode(response.code))
        }
        val root = try {
            JSONObject(response.body)
        } catch (e: JSONException) {
            return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        }
        return parseFileInfo(root, requestedQuality = quality)
    }

    fun trailer(http: YandexHttp, token: String, trackId: String): ProviderResult<YandexTrailer> {
        val id = trackId.substringBefore(':').takeIf { it.isNotBlank() }
            ?: return ProviderResult.Failure(MusicProviderFailure.NotFound)
        val response = try {
            http.get(YandexConfig.API_BASE + "/tracks/${encode(id)}/trailer", token)
        } catch (e: IOException) {
            return ProviderResult.Failure(MusicProviderFailure.Network)
        }
        if (response.code == 404) return ProviderResult.Failure(MusicProviderFailure.NotFound)
        if (response.code !in 200..299) {
            return ProviderResult.Failure(YandexAuth.failureForCode(response.code))
        }
        val root = try {
            JSONObject(response.body)
        } catch (e: JSONException) {
            return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        }
        val result = root.optJSONObject("result") ?: root
        val params = result.optJSONObject("smartPreviewParams") ?: result
        val duration = params.optLong("durationMs", 0L).takeIf { it > 0L }
        return ProviderResult.Success(YandexTrailer(durationMs = duration))
    }

    /**
     * Reads the answer. The service silently serves the original (quality `nq`) when it has no special resource, so
     * only an answer whose `quality` is the requested one is a special file. Encrypted or protected answers are
     * rejected, as is a link that is not an HTTPS Yandex host.
     */
    fun parseFileInfo(root: JSONObject, requestedQuality: String): ProviderResult<YandexFileInfo> {
        val info = root.optJSONObject("result")?.optJSONObject("downloadInfo")
            ?: root.optJSONObject("downloadInfo")
            ?: return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        val codec = info.optString("codec").lowercase().takeIf { it.isNotBlank() }
            ?: return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        if (info.optBoolean("preview") || info.optBoolean("encrypted") || hasValue(info, "key") || hasValue(info, "encryptionKey")) {
            return ProviderResult.Failure(MusicProviderFailure.Unavailable)
        }
        if (codec !in ALLOWED_CODECS) return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        val quality = info.optString("quality").takeIf { it.isNotBlank() }
            ?: return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        if (!quality.equals(requestedQuality, ignoreCase = true)) {
            // The original came back instead of the special file: the resource is not available for this account.
            return ProviderResult.Failure(MusicProviderFailure.NotFound)
        }
        val url = info.optString("url").takeIf { it.isNotBlank() }
            ?: info.optJSONArray("urls")?.let { array ->
                (0 until array.length()).firstNotNullOfOrNull { index ->
                    (array.opt(index) as? String)?.takeIf { it.isNotBlank() }
                }
            }
            ?: return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        if (!isYandexHttps(url)) return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        val bitrate = info.optInt("bitrateInKbps", 0).takeIf { it > 0 }
            ?: (info.optInt("bitrate", 0) / 1_000).takeIf { it > 0 }
            ?: 0
        val duration = info.optLong("durationMs", 0L).takeIf { it > 0L }
        return ProviderResult.Success(YandexFileInfo(url, codec, bitrate, quality, duration))
    }

    private val ALLOWED_CODECS = setOf("mp3", "aac", "he-aac", "heaac")

    private fun hasValue(obj: JSONObject, key: String): Boolean = obj.has(key) && !obj.isNull(key)

    /** Only an HTTPS link to a Yandex storage host is played; anything else is a changed service answer. */
    fun isYandexHttps(url: String): Boolean = try {
        val uri = URI(url)
        val host = uri.host.orEmpty().lowercase()
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.userInfo == null &&
            uri.fragment == null &&
            (host == "yandex.net" || host.endsWith(".yandex.net") ||
                host == "yandex.ru" || host.endsWith(".yandex.ru"))
    } catch (_: Exception) {
        false
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}