package com.beykus.beygram.data.soundcloud

import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

// Media URLs only. An official gateway must handle any upstream authentication and return a permitted CDN URL.
private val mediaHosts = setOf(
    "playback.media-streaming.soundcloud.cloud",
    "cf-hls-media.sndcdn.com",
    "cf-media.sndcdn.com",
)

internal const val MAX_SOUNDCLOUD_RETRY_AFTER_MS = 24 * 60 * 60 * 1_000L

internal fun isSoundCloudMediaUrl(url: HttpUrl): Boolean =
    url.isHttps && url.port == 443 && url.host in mediaHosts &&
        url.username.isEmpty() && url.password.isEmpty() && url.fragment == null

/** Both legal Retry-After forms become a duration; never retain or log the raw header. */
internal fun soundCloudRetryAfterMs(header: String?, wallMs: Long = System.currentTimeMillis()): Long? {
    val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (value.all { it in '0'..'9' }) {
        val maxSeconds = MAX_SOUNDCLOUD_RETRY_AFTER_MS / 1_000L
        return (value.toLongOrNull() ?: maxSeconds).coerceAtMost(maxSeconds) * 1_000L
    }
    return runCatching {
        (ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - wallMs)
            .coerceIn(0, MAX_SOUNDCLOUD_RETRY_AFTER_MS)
    }.getOrNull()
}

internal class SoundCloudMediaRejected : IOException("Unsupported SoundCloud media destination")

/**
 * OkHttp automatic redirects are disabled in the client using this application interceptor. Never allow OkHttp
 * to resolve/connect to a Location until it has passed the same policy as the original manifest or segment URL.
 * Preserve only non-credential media headers. The redirect's URL supplies its own query, never copied headers.
 */
internal class SoundCloudMediaRedirects : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.method != "GET" && original.method != "HEAD") throw SoundCloudMediaRejected()
        var destination = original.url
        for (hop in 0..MAX_REDIRECTS) {
            if (!isSoundCloudMediaUrl(destination)) throw SoundCloudMediaRejected()
            val request = Request.Builder().url(destination).method(original.method, null).apply {
                for (name in MEDIA_HEADERS) {
                    original.header(name)?.let { header(name, it) }
                }
            }.build()
            val response = chain.proceed(request)
            if (response.code !in REDIRECT_CODES) return response
            destination = response.use {
                if (hop >= MAX_REDIRECTS) throw SoundCloudMediaRejected()
                val location = it.header("Location")?.takeIf(String::isNotBlank) ?: throw SoundCloudMediaRejected()
                destination.resolve(location) ?: throw SoundCloudMediaRejected()
            }
        }
        throw SoundCloudMediaRejected()
    }

    private companion object {
        const val MAX_REDIRECTS = 3
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        val MEDIA_HEADERS = listOf("Range", "Accept", "Accept-Encoding", "User-Agent")
    }
}

internal val soundCloudMediaClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .authenticator(Authenticator.NONE)
        .proxyAuthenticator(Authenticator.NONE)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .addInterceptor(SoundCloudMediaRedirects())
        .build()
}
