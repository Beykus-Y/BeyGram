package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.vpn.MihomoProxyClient
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URL
import java.net.URLEncoder
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val HTTP_TOO_MANY_REQUESTS = 429

/** Raw result of one request. The body is never logged. */
internal class YandexResponse(val code: Int, val body: String, val retryAfterMs: Long?)

/**
 * The only path to Yandex. Requests go directly, not through the local proxy (the service answers "unavailable"
 * outside its regions), in one queue with a fixed gap between requests. A 429 pauses the whole queue.
 */
internal open class YandexHttp(
    private val now: () -> Long = { System.currentTimeMillis() },
    private val pause: (Long) -> Unit = { ms -> Thread.sleep(ms) },
) {
    private val lock = ReentrantLock()
    private var nextAllowedAt = 0L
    private val blockedUntil = AtomicLong(0L)

    /**
     * Throws [IOException] when the network is unreachable. [paced] false skips the gap between requests: it is for
     * helper files on the storage hosts (the download XML of a track), which are not API calls. A 429 pause still applies.
     */
    open fun get(url: String, token: String? = null, paced: Boolean = true): YandexResponse =
        send("GET", url, token, null, paced)

    fun post(url: String, form: Map<String, String>, token: String? = null): YandexResponse {
        val payload = form.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
        return send("POST", url, token, Body(payload.toByteArray(Charsets.UTF_8), "application/x-www-form-urlencoded"), paced = true)
    }

    /** POST without a body or query parameters. */
    open fun postEmpty(url: String, token: String? = null): YandexResponse =
        send("POST", url, token, null, paced = true)

    /** PUT without a body. */
    open fun putEmpty(url: String, token: String? = null): YandexResponse =
        send("PUT", url, token, null, paced = true)

    /** POST with a JSON body, as the radio (rotor) endpoints expect. */
    fun postJson(
        url: String,
        json: String,
        token: String? = null,
        headers: Map<String, String> = emptyMap(),
        clientHeader: String = YandexConfig.CLIENT_HEADER,
    ): YandexResponse =
        send(
            "POST", url, token,
            Body(json.toByteArray(Charsets.UTF_8), "application/json; charset=utf-8"),
            paced = true, headers = headers, clientHeader = clientHeader,
        )

    /** PUT with a JSON body for statically confirmed Yandex room operations. */
    open fun putJson(url: String, json: String, token: String? = null): YandexResponse =
        send(
            "PUT", url, token,
            Body(json.toByteArray(Charsets.UTF_8), "application/json; charset=utf-8"),
            paced = true,
        )

    private class Body(val bytes: ByteArray, val contentType: String)

    private fun send(
        method: String,
        url: String,
        token: String?,
        body: Body?,
        paced: Boolean,
        headers: Map<String, String> = emptyMap(),
        clientHeader: String = YandexConfig.CLIENT_HEADER,
    ): YandexResponse {
        val tokenForCancellation = lyricsCancellation.get()
        lock.withLyricsCancellation {
            var wait = (if (paced) maxOf(nextAllowedAt, blockedUntil.get()) else blockedUntil.get()) - now()
            if (tokenForCancellation == null) {
                if (wait > 0) pause(wait)
            } else {
                while (wait > 0) {
                    tokenForCancellation.throwIfCancelled()
                    pause(minOf(wait, 50L))
                    wait = (if (paced) maxOf(nextAllowedAt, blockedUntil.get()) else blockedUntil.get()) - now()
                }
                tokenForCancellation.throwIfCancelled()
            }
            if (paced) nextAllowedAt = now() + YandexConfig.MIN_REQUEST_GAP_MS
        }
        if (tokenForCancellation != null) {
            return sendCancellable(method, url, token, body, headers, clientHeader, tokenForCancellation)
        }
        val connection = MihomoProxyClient.openConnection(URL(url), proxy = null)
        // A response read to the end and closed leaves the connection in the pool, so the next request to the same host
        // skips the TCP and TLS handshake. Only a request that failed half-way is disconnected.
        var reusable = false
        try {
            connection.requestMethod = method
            connection.connectTimeout = YandexConfig.CONNECT_TIMEOUT_MS
            connection.readTimeout = YandexConfig.READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", YandexConfig.USER_AGENT)
            connection.setRequestProperty("X-Yandex-Music-Client", clientHeader)
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            connection.setRequestProperty("Accept", "application/json")
            if (token != null) connection.setRequestProperty("Authorization", "OAuth $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", body.contentType)
                connection.setFixedLengthStreamingMode(body.bytes.size)
                connection.outputStream.use { it.write(body.bytes) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..399) connection.inputStream else connection.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            reusable = true
            val retryAfter = if (code == HTTP_TOO_MANY_REQUESTS) {
                val seconds = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                val ms = seconds?.times(1_000L) ?: YandexConfig.DEFAULT_RETRY_AFTER_MS
                lock.withLyricsCancellation { blockedUntil.set(now() + ms) }
                ms
            } else {
                null
            }
            return YandexResponse(code, body, retryAfter)
        } finally {
            if (!reusable) connection.disconnect()
        }
    }

    private fun sendCancellable(
        method: String, url: String, token: String?, body: Body?, headers: Map<String, String>,
        clientHeader: String, cancellation: YandexLyricsCancellation,
    ): YandexResponse {
        cancellation.throwIfCancelled()
        val request = Request.Builder().url(url)
            .header("User-Agent", YandexConfig.USER_AGENT)
            .header("X-Yandex-Music-Client", clientHeader)
            .header("Accept", "application/json")
        headers.forEach { (name, value) -> request.header(name, value) }
        if (token != null) request.header("Authorization", "OAuth $token")
        val requestBody = body?.bytes?.toRequestBody(body.contentType.toMediaType())
        request.method(method, requestBody)
        val call = cancellableClient.newCall(request.build())
        val registration = cancellation.register { call.cancel() }
        try {
            call.execute().use { response ->
                // Preserve a received 429 even if the caller cancels during body reading.
                val retryAfter = if (response.code == HTTP_TOO_MANY_REQUESTS) {
                    val seconds = response.header("Retry-After")?.trim()?.toLongOrNull()
                    val ms = seconds?.times(1_000L) ?: YandexConfig.DEFAULT_RETRY_AFTER_MS
                    blockedUntil.updateAndGet { current -> maxOf(current, now() + ms) }
                    ms
                } else null
                cancellation.throwIfCancelled()
                val responseBody = response.body?.byteStream()?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                cancellation.throwIfCancelled()
                return YandexResponse(response.code, responseBody, retryAfter)
            }
        } catch (e: IOException) {
            cancellation.throwIfCancelled()
            throw e
        } finally {
            registration.close()
        }
    }

    private companion object {
        val cancellableClient = OkHttpClient.Builder()
            .connectTimeout(YandexConfig.CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(YandexConfig.READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .followSslRedirects(false)
            .build()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
