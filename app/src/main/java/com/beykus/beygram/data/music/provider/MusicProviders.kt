package com.beykus.beygram.data.music.provider

import android.content.Context
import com.beykus.beygram.data.soundcloud.SoundCloudMusicProviderFactory
import com.beykus.beygram.data.yandex.YandexMusicProviderFactory

/**
 * Creates a provider implementation, or null when the build cannot offer it (for example, no client config).
 * Availability is determined by provider configuration, not by the release channel.
 */
interface MusicProviderFactory {
    fun create(appContext: Context): MusicProvider?
}

/**
 * Entry point for screens and the player. Returns null when a provider is not configured,
 * so callers hide the provider's UI instead of showing an error.
 */
object MusicProviders {
    @Volatile
    private var yandexProvider: MusicProvider? = null

    @Volatile
    private var yandexLoaded = false

    /** Yandex Music provider, or null when this build does not include it. Created once per process. */
    @Synchronized
    fun yandex(context: Context): MusicProvider? {
        if (!yandexLoaded) {
            yandexLoaded = true
            yandexProvider = YandexMusicProviderFactory().create(context.applicationContext)
        }
        return yandexProvider
    }

    @Volatile
    private var soundCloudProvider: MusicProvider? = null

    @Volatile
    private var soundCloudLoaded = false

    /** SoundCloud provider. It works anonymously and is created once per process. */
    @Synchronized
    fun soundCloud(context: Context): MusicProvider? {
        if (!soundCloudLoaded) {
            soundCloudLoaded = true
            soundCloudProvider = runCatching {
                SoundCloudMusicProviderFactory().create(context.applicationContext)
            }.getOrNull()
        }
        return soundCloudProvider
    }

    /** The provider that owns the key prefix of [key], or null for a key that is not a provider track. */
    fun forKey(context: Context, key: String): MusicProvider? = when (ProviderSource.forKey(key)) {
        ProviderSource.Yandex -> yandex(context)
        ProviderSource.SoundCloud -> soundCloud(context)
        null -> null
    }

}
