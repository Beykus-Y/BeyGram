package com.beykus.beygram.data.music.provider

/**
 * Small bounded cache for confirmed provider BPM priors. A sparse later catalogue model must not discard a Rotor
 * prior already associated with the same original-track key; non-Rotor values are never admitted here.
 */
internal class ProviderTempoPriorCache(private val maxEntries: Int) {
    private val values = LinkedHashMap<String, Double>()

    init {
        require(maxEntries > 0)
    }

    @Synchronized
    fun remember(track: ProviderTrack) {
        val prior = track.audioMetadata
            ?.takeIf { it.origin == ProviderAudioOrigin.ROTOR }
            ?.tempoPrior
            ?: return
        values.remove(track.key)
        values[track.key] = prior
        while (values.size > maxEntries) {
            values.remove(values.keys.first())
        }
    }

    @Synchronized
    fun byKey(key: String): Double? = values[key]
}
