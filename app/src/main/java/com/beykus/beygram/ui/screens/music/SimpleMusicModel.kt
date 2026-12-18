package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.yandex.YandexAccountIdentity
import com.beykus.beygram.data.music.provider.ProviderTrack

internal enum class MusicHomeMode(val key: String) {
    Advanced("advanced"), Simple("simple");
    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: Advanced
    }
}

/** Real source-bound recording, not an artist/title guess. No audio URLs or portable identifiers. */
internal sealed interface SimpleRecording {
    val id: String
    val title: String
    val artist: String
    val duration: Int
    data class Telegram(val track: PlaylistTrack) : SimpleRecording {
        override val id = track.trackKey
        override val title = track.title
        override val artist = track.performer
        override val duration = track.durationSeconds
    }
    data class Catalog(val track: ProviderTrack, val ownerUid: String?, val ownerGeneration: Long? = null) : SimpleRecording {
        override val id = track.key
        override val title = track.title
        override val artist = track.performer
        override val duration = (track.durationMs / 1000).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    }
}

internal fun simpleRecordings(
    telegramAccount: String, local: Sequence<PlaylistTrack>,
    yandexUid: String?, liked: List<ProviderTrack>, discoveries: List<ProviderTrack>, yandexGeneration: Long? = null,
): List<SimpleRecording> {
    val localRows = local.filter { it.origin?.accountId == telegramAccount }
        .map { SimpleRecording.Telegram(it) }.distinctBy { it.id }.take(40).iterator()
    val likedRows = liked.asSequence().filter {
        !yandexUid.isNullOrBlank() && yandexGeneration != null && it.source == ProviderSource.Yandex && it.trackId.isNotBlank() && it.isAvailable
    }.map { SimpleRecording.Catalog(it, yandexUid, yandexGeneration) }.distinctBy { it.id }.take(24).iterator()
    val exploreRows = discoveries.asSequence().filter {
        it.source == ProviderSource.SoundCloud && it.trackId.isNotBlank() && it.isAvailable
    }.map { SimpleRecording.Catalog(it, null) }.distinctBy { it.id }.take(24).iterator()
    // Interleave three bounded, independently ordered shelves; a large local collection cannot hide another.
    return buildList {
        while (localRows.hasNext() || likedRows.hasNext() || exploreRows.hasNext()) {
            if (localRows.hasNext()) add(localRows.next())
            if (likedRows.hasNext()) add(likedRows.next())
            if (exploreRows.hasNext()) add(exploreRows.next())
        }
    }
}

internal fun SimpleRecording.Catalog.sessionMatches(currentYandexUid: String?, soundCloudAvailable: Boolean, currentGeneration: Long? = null): Boolean =
    track.isAvailable && when (track.source) {
        ProviderSource.Yandex -> !ownerUid.isNullOrBlank() && ownerUid == currentYandexUid && ownerGeneration != null && ownerGeneration == currentGeneration
        ProviderSource.SoundCloud -> ownerUid == null && soundCloudAvailable
    }

internal const val SIMPLE_DISCOVERY_LEAD_TRACKS = 3

/** Local exact-credit matches only. No recommendation endpoint or claim about genre similarity. */
internal fun simpleKnownArtistPicks(
    offered: List<SimpleRecording>,
    familiarTracks: List<PlaylistTrack>,
    heardKeys: Set<String>,
    alreadyVisible: List<SimpleRecording>,
): List<SimpleRecording> {
    fun word(value: String) = value.trim().lowercase(java.util.Locale.ROOT)
    fun songKey(recording: SimpleRecording) = word(recording.title) to word(recording.artist)
    val familiar = familiarTracks.filter { it.performer.isNotBlank() && it.title.isNotBlank() }
        .groupBy { word(it.performer) }
    if (familiar.isEmpty()) return emptyList()
    val excluded = heardKeys + alreadyVisible.map { it.id }
    val usedSongs = alreadyVisible.map(::songKey).toMutableSet()
    val duplicateSongs = offered.groupingBy(::songKey).eachCount().filterValues { it > 1 }.keys
    return offered.asSequence().filter {
        val (title, artist) = songKey(it)
        it.id !in excluded && title.isNotBlank() && (title to artist) !in duplicateSongs &&
            familiar[artist]?.any { anchor -> anchor.trackKey != it.id && word(anchor.title) != title } == true &&
            usedSongs.add(title to artist)
    }.take(2).toList()
}

/** The public discovery UI never interprets a cached title as permission to start Yandex Wave. */
internal fun simpleWaveAccess(identity: YandexAccountIdentity?, state: MusicProviderState): YandexAccountIdentity? =
    identity?.takeIf { login -> (state as? MusicProviderState.SignedIn)?.account?.let {
        it.uid == login.uid && it.hasSubscription
    } == true }
