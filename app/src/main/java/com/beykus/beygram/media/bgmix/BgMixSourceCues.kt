package com.beykus.beygram.media.bgmix

import com.beykus.beygram.data.music.provider.ProviderAudioMetadata
import com.beykus.beygram.data.music.provider.ProviderAudioOrigin
import com.beykus.beygram.data.music.provider.ProviderFadeWindow

private data class CueWindow(val start: Double, val stop: Double)

internal class BgMixSourceCues private constructor(
    private val sourceSeconds: Double,
    private val fadeIn: CueWindow?,
    private val fadeOut: CueWindow?,
    private val mixIn: CueWindow?,
    private val mixOut: CueWindow?,
) {
    /** seconds, then the four optional start/stop pairs. Negative values encode absent endpoints. */
    fun toNativeArray(): DoubleArray = doubleArrayOf(
        sourceSeconds,
        fadeIn?.start ?: -1.0, fadeIn?.stop ?: -1.0,
        fadeOut?.start ?: -1.0, fadeOut?.stop ?: -1.0,
        mixIn?.start ?: -1.0, mixIn?.stop ?: -1.0,
        mixOut?.start ?: -1.0, mixOut?.stop ?: -1.0,
    )

    companion object {
        /**
         * Match the completed provider-resolver copy, not a row key alone: the
         * same logical track can play an alternate file under that key. The
         * provider's published original-copy path identifies that asset within
         * the queue. The native planner also verifies the decoded duration.
         */
        fun forResolvedOriginal(
            playbackKey: String,
            playbackPath: String,
            playbackDurationSeconds: Int,
            providerKey: String,
            resolvedOriginalPath: String?,
            sourceDurationMs: Long,
            metadata: ProviderAudioMetadata,
        ): BgMixSourceCues? {
            if (playbackKey != providerKey || playbackPath.isBlank() || playbackPath != resolvedOriginalPath ||
                sourceDurationMs !in 1L..86_400_000L ||
                playbackDurationSeconds.toLong() != sourceDurationMs / 1_000L ||
                metadata.origin == ProviderAudioOrigin.NONE
            ) return null

            val seconds = sourceDurationMs / 1_000.0
            fun window(fade: ProviderFadeWindow?, incoming: Boolean): CueWindow? {
                val start = (if (incoming) fade?.inStart else fade?.outStart) ?: return null
                val stop = (if (incoming) fade?.inStop else fade?.outStop) ?: return null
                if (!start.isFinite() || !stop.isFinite() || start < 0.0 || stop > seconds ||
                    stop <= start || stop - start > 32.0
                ) return null
                return CueWindow(start, stop)
            }
            val fadeIn = window(metadata.fade, incoming = true)
            val fadeOut = window(metadata.fade, incoming = false)
            val mixIn = window(metadata.mixFade, incoming = true)
            val mixOut = window(metadata.mixFade, incoming = false)
            if (fadeIn == null && fadeOut == null && mixIn == null && mixOut == null) return null
            return BgMixSourceCues(seconds, fadeIn, fadeOut, mixIn, mixOut)
        }
    }
}
