package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderTrack
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Constants of the radio («Моя волна») requests. */
internal object YandexWave {
    /** Seed of the personal wave. */
    const val MY_WAVE_SEED = "user:onyourwave"

    /** Seed of a wave built from one track; the id is the service's track id. Format not yet checked on the live API. */
    fun trackSeed(trackId: String): String = "track:$trackId"

    /** Seed of a wave built from one artist. Format not yet checked on the live API. */
    fun artistSeed(artistId: String): String = "artist:$artistId"

    /** Seed of a wave built from one album. Format not yet checked on the live API. */
    fun albumSeed(albumId: String): String = "album:$albumId"

    /** Seed of a wave built from one playlist: owner uid and kind. Format not yet checked on the live API. */
    fun playlistSeed(ownerUid: String, kind: String): String = "playlist:${ownerUid}_$kind"

    /**
     * Diversity setting of the personal wave, sent as an extra seed. Seed format not yet checked on the live API:
     * unverified on device, so a wrong value must not break the wave (the seed is simply left out by [seedsFor]).
     */
    enum class Diversity(val seed: String?) {
        DEFAULT(null),
        DISCOVER("settingDiversity:discover"),
        POPULAR("settingDiversity:popular"),
    }

    /** The seeds of a wave that starts from [base] with the chosen [diversity]. */
    fun seedsFor(base: String, diversity: Diversity): List<String> = listOfNotNull(base, diversity.seed)

    /**
     * The body of `/rotor/session/new`. [includeWaveModel] asks for the wave object (name, description, type) and the
     * interactive mode a Q2V session answers with; the ordinary wave and its settings leave both off.
     */
    fun startBody(seeds: List<String>, queue: List<String>, includeWaveModel: Boolean = false): JSONObject {
        val body = JSONObject()
            .put("seeds", JSONArray(seeds))
            .put("includeTracksInResponse", true)
        if (includeWaveModel) body.put("includeWaveModel", true).put("interactive", true)
        if (queue.isNotEmpty()) body.put("queue", JSONArray(queue.takeLast(QUEUE_HINT)))
        return body
    }

    /** How many of the last given tracks are sent back, so the service does not repeat them. */
    const val QUEUE_HINT = 50

    /**
     * How many given tracks the session remembers for de-duplication. A listener plays about one track per three
     * minutes, so 1000 tracks is roughly two days of one endless wave; a much older repeat may come back, which is
     * acceptable. Only the in-memory set is bounded: the request still sends the last [QUEUE_HINT] tracks.
     */
    const val MAX_GIVEN = 1000

    /**
     * How many tracks keep their session and batch for feedback and Previous. 400 tracks is about 20 hours of listening.
     * A like or skip on an older track finds no origin and is dropped; such a track is far outside the Previous window.
     */
    const val MAX_ORIGINS = 400

    /** How many empty or failed batches in a row end the attempt; the player asks again later. */
    const val MAX_EMPTY_BATCHES = 2

    /** Where the radio was started from, as the official mobile client reports it for the personal wave. */
    const val FROM = "radio-mobile-user-onyourwave"
}

/** One feedback event of a radio session. [timestampMs] is wall-clock time. */
internal data class YandexWaveEvent(
    val type: String,
    val timestampMs: Long,
    /** `id:albumId`; null only for [RADIO_STARTED]. */
    val trackId: String? = null,
    val playedSeconds: Double? = null,
) {
    fun toJson(): JSONObject {
        val json = JSONObject().put("type", type).put("timestamp", isoTimestamp(timestampMs))
        if (trackId != null) json.put("trackId", trackId)
        if (playedSeconds != null) json.put("totalPlayedSeconds", playedSeconds)
        return json
    }

    companion object {
        const val RADIO_STARTED = "radioStarted"
        const val TRACK_STARTED = "trackStarted"
        const val TRACK_FINISHED = "trackFinished"
        const val SKIP = "skip"
        const val LIKE = "like"
        const val UNLIKE = "unlike"

        /** ISO 8601 in UTC with milliseconds, such as `2024-01-01T12:00:00.000Z`. */
        fun isoTimestamp(ms: Long): String {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date(ms))
        }
    }
}

/** A next-batch request failed; the player keeps the queue and tries again after a pause. */
internal class YandexWaveException(val failure: MusicProviderFailure) : IOException("wave batch failed: $failure")

/**
 * Where a track of the radio came from: the session and the batch that gave it. The feedback of the track belongs to
 * that session even after the radio moved on to another one, so a settings change or a replaced session does not
 * re-address it.
 */
internal data class WaveTrackOrigin(
    /** The radio's `id:albumId`, as the feedback names the track. */
    val queueId: String,
    /** The session that gave the track; null when it is unknown (a wave restored from a save) or already gone. */
    val sessionId: String?,
    /** The batch that gave the track, when the session reported one. */
    val batchId: String?,
)

/**
 * One listening of a radio: the first batch, then the next ones on request. When the service forgets the session or
 * ends it, a new session with the same seeds continues from the tracks already given, so the queue never breaks.
 * Requests are serialized; the player never asks for two batches at once, but a stale caller must not interleave.
 */
internal class YandexWaveSession(
    private val seeds: List<String>,
    private val start: suspend (seeds: List<String>, queue: List<String>) -> ProviderResult<YandexWaveBatch>,
    private val next: suspend (sessionId: String, queue: List<String>) -> ProviderResult<YandexWaveBatch>,
    /** Tracks given before a restart, as `id:albumId`, so the wave does not repeat them. */
    initialGiven: Collection<String> = emptyList(),
    /**
     * The tracks a previous session of the same radio gave, with the session and batch of each: their feedback keeps
     * going to the session that gave them after the radio is swapped to new seeds.
     */
    initialOrigins: Map<String, WaveTrackOrigin> = emptyMap(),
) {
    private val lock = Mutex()
    private var sessionId: String? = null

    /**
     * Tracks the session gave, as `id:albumId`, oldest first, bounded by [YandexWave.MAX_GIVEN]. Also used to drop
     * repeats. It is also the monitor that guards [byKey].
     */
    private val given = LinkedHashSet<String>(initialGiven)

    /**
     * Per player key: the track, the session that gave it and its batch, for feedback. Insertion order, oldest first,
     * bounded by [YandexWave.MAX_ORIGINS]. Guarded by the monitor of [given].
     */
    private val byKey = LinkedHashMap<String, WaveTrackOrigin>(initialOrigins)

    init {
        synchronized(given) {
            trimGiven()
            trimOrigins()
        }
    }

    /**
     * The session feedback goes to: the session currently serving the queue. Null while no session is open (a wave
     * restored from a save) or when the service forgot or ended the last one; a missing target drops the feedback.
     */
    @Volatile
    var currentSessionId: String? = null
        private set

    /** The radio's `id:albumId` and batch of a player key, or null when this session did not give that track. */
    fun trackOf(key: String): Pair<String, String?>? = synchronized(given) {
        byKey[key]?.let { it.queueId to it.batchId }
    }

    /**
     * The answer that opened this session: its wave name, description and accepted seeds. Kept after [first] so a
     * caller can confirm what the service made of its seeds (a text wave) without a second request.
     */
    @Volatile
    var firstBatch: YandexWaveBatch? = null
        private set

    /** The session and batch a player key came from, or null when this wave did not give that track. */
    fun originOf(key: String): WaveTrackOrigin? = synchronized(given) { byKey[key] }

    /**
     * The session and batch of a track id the wave gave, for like events. Scans at most [YandexWave.MAX_ORIGINS]
     * entries; the newest match wins, since a track can come back in a later batch.
     */
    fun originOfTrackId(trackId: String): WaveTrackOrigin? {
        val albumQueueIdPrefix = "$trackId:"
        return synchronized(given) {
            byKey.values.lastOrNull { it.queueId == trackId || it.queueId.startsWith(albumQueueIdPrefix) }
        }
    }

    /**
     * The tracks given so far with their sessions and batches, oldest first, at most [YandexWave.MAX_ORIGINS]. For the
     * next session of the same radio.
     */
    fun origins(): Map<String, WaveTrackOrigin> = synchronized(given) { byKey.toMap() }

    /** Opens the session. The tracks of the first batch, or the failure the UI shows. */
    suspend fun first(): ProviderResult<List<ProviderTrack>> = lock.withLock {
        when (val batch = start(seeds, emptyList())) {
            is ProviderResult.Failure -> batch
            is ProviderResult.Success -> {
                // A session the service already ended or does not know can take neither a next request nor feedback.
                val live = batch.value.sessionId.takeIf { !batch.value.unknownSession && !batch.value.terminated }
                firstBatch = batch.value
                sessionId = live
                currentSessionId = live
                // Without a session its batch cannot be named in feedback either.
                ProviderResult.Success(accept(batch.value.tracks, batch.value.batchId.takeIf { live != null }, live))
            }
        }
    }

    /**
     * The next tracks for the player. Throws [YandexWaveException] on a failed request, so the player retries later;
     * returns an empty list when the service has nothing new right now.
     */
    suspend fun more(): List<ProviderTrack> = lock.withLock {
        repeat(YandexWave.MAX_EMPTY_BATCHES) {
            val id = sessionId
            val hint = queueHint()
            val result = if (id == null) start(seeds, hint) else next(id, hint)
            val batch = when (result) {
                is ProviderResult.Failure -> throw YandexWaveException(result.failure)
                is ProviderResult.Success -> result.value
            }
            if (batch.unknownSession || batch.terminated) {
                // The tracks of an ended session may still be fine, but neither the next request nor feedback may go to
                // a session the service forgot or ended: the next request opens a new one.
                sessionId = null
                currentSessionId = null
                // Its batch cannot be named in feedback to another session either.
                val fresh = accept(batch.tracks, batchId = null, sessionId = null)
                if (fresh.isNotEmpty()) return@withLock fresh
                return@repeat
            }
            sessionId = batch.sessionId
            currentSessionId = batch.sessionId
            val fresh = accept(batch.tracks, batch.batchId, batch.sessionId)
            if (fresh.isNotEmpty()) return@withLock fresh
        }
        // Reset the exhausted session so the next recovery attempt opens a fresh session with the latest queue hint.
        sessionId = null
        emptyList()
    }

    /** Most recent [YandexWave.QUEUE_HINT] track IDs, so the service avoids repeats without unbounded request payloads. */
    private fun queueHint(): List<String> = synchronized(given) {
        val size = given.size
        if (size <= YandexWave.QUEUE_HINT) {
            given.toList()
        } else {
            val iterator = given.iterator()
            repeat(size - YandexWave.QUEUE_HINT) { iterator.next() }
            ArrayList<String>(YandexWave.QUEUE_HINT).apply {
                repeat(YandexWave.QUEUE_HINT) { add(iterator.next()) }
            }
        }
    }

    /** The tracks given so far, as `id:albumId`, oldest first, for saving the wave. */
    fun givenIds(): List<String> = synchronized(given) { given.toList() }

    /** Marks a track restored from a saved wave as given and known, so its feedback has a key. */
    fun seed(track: ProviderTrack) {
        val id = queueId(track)
        synchronized(given) {
            given.add(id)
            trimGiven()
            // The session that gave it ended with the previous process, so nothing may be reported to a new one on its behalf.
            remember(track.key, WaveTrackOrigin(id, sessionId = null, batchId = null))
        }
    }

    /** Keeps the tracks the session has not given before, and remembers them with the session and batch that gave them. */
    private fun accept(tracks: List<ProviderTrack>, batchId: String?, sessionId: String?): List<ProviderTrack> =
        tracks.filter { track ->
            val id = queueId(track)
            synchronized(given) {
                val fresh = given.add(id)
                if (fresh) {
                    trimGiven()
                    remember(track.key, WaveTrackOrigin(id, sessionId, batchId))
                }
                fresh
            }
        }

    /** Drops the oldest given tracks beyond [YandexWave.MAX_GIVEN]. Call only while holding the monitor of [given]. */
    private fun trimGiven() {
        while (given.size > YandexWave.MAX_GIVEN) given.remove(given.first())
    }

    /** Stores the origin of a player key as the newest entry. Call only while holding the monitor of [given]. */
    private fun remember(key: String, origin: WaveTrackOrigin) {
        byKey.remove(key)
        byKey[key] = origin
        trimOrigins()
    }

    /** Drops the oldest origins beyond [YandexWave.MAX_ORIGINS]. Call only while holding the monitor of [given]. */
    private fun trimOrigins() {
        while (byKey.size > YandexWave.MAX_ORIGINS) byKey.remove(byKey.keys.first())
    }

    companion object {
        /** A track as the radio requests name it: `id:albumId`, or the bare id when the track has no album. */
        fun queueId(track: ProviderTrack): String =
            track.albumId?.takeIf { it.isNotBlank() }?.let { "${track.trackId}:$it" } ?: track.trackId
    }
}
