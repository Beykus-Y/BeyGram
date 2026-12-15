package com.beykus.beygram.media.bgmix

import com.beykus.beygram.data.music.provider.ProviderAudioMetadata
import com.beykus.beygram.data.music.provider.ProviderAudioOrigin
import com.beykus.beygram.data.music.provider.ProviderFadeWindow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BgMixSourceCuesTest {
    private val sourcePath = "/cache/music/original-asset.mp3"
    private val metadata = ProviderAudioMetadata(
        fade = ProviderFadeWindow(inStart = 0.0, inStop = 1.0, outStart = 58.2, outStop = 60.2),
        mixFade = ProviderFadeWindow(inStart = 1.25, inStop = 3.25),
        origin = ProviderAudioOrigin.ROTOR,
    )

    @Test
    fun sendsIndependentCuePairsForTheCompletedOriginal() {
        val cues = checkNotNull(resolve())
        assertArrayEquals(
            doubleArrayOf(60.2, 0.0, 1.0, 58.2, 60.2, 1.25, 3.25, -1.0, -1.0),
            cues.toNativeArray(),
            1e-8,
        )
    }

    @Test
    fun rejectsMissingOrChangedCopyEvenForTheSameLogicalTrack() {
        assertNull(resolve(original = null))
        assertNull(resolve(path = "/cache/music/karaoke-asset.mp3"))
        assertNull(resolve(path = "/cache/music/preview-asset.mp3"))
        assertNull(resolve(original = "/cache/music/superseding-original.mp3"))
        assertNull(resolve(key = "ym:another-asset"))
        assertNull(resolve(duration = 61))
    }

    @Test
    fun malformedWindowDoesNotEraseAnIndependentValidWindow() {
        val malformed = metadata.copy(
            fade = ProviderFadeWindow(inStart = Double.NaN, inStop = 1.0, outStart = 58.2, outStop = 70.0),
        )
        val cues = checkNotNull(resolve(value = malformed))
        assertArrayEquals(
            doubleArrayOf(60.2, -1.0, -1.0, -1.0, -1.0, 1.25, 3.25, -1.0, -1.0),
            cues.toNativeArray(),
            1e-8,
        )
        assertNull(resolve(value = malformed.copy(mixFade = ProviderFadeWindow(inStop = 4.0))))
        assertNull(resolve(value = metadata.copy(origin = ProviderAudioOrigin.NONE)))
    }

    private fun resolve(
        key: String = "ym:original",
        path: String = sourcePath,
        original: String? = sourcePath,
        duration: Int = 60,
        value: ProviderAudioMetadata = metadata,
    ) = BgMixSourceCues.forResolvedOriginal(key, path, duration, "ym:original", original, 60_200L, value)
}
