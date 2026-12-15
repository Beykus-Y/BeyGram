package com.beykus.beygram.ui.screens.playback

import android.graphics.Bitmap
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArtworkPeekIdentityTest {
    @Test
    fun onlyReturnsAlreadyCachedBitmapWhenRequestAndOccurrenceStillAgree() {
        val first = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val second = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val request = "visual-scene-request-first-${System.nanoTime()}|"
        val replacementRequest = "visual-scene-request-second-${System.nanoTime()}|"
        val occurrence = "visual-scene-occurrence-${System.nanoTime()}"

        ArtworkPeek.put(request, first, occurrence)
        assertSame(first, cachedArtworkForRequestAndTrack(request, occurrence))

        // A newer artwork for the same playing occurrence replaces the request/occurrence pairing.
        ArtworkPeek.put(replacementRequest, second, occurrence)
        assertNull(cachedArtworkForRequestAndTrack(request, occurrence))
        assertSame(second, cachedArtworkForRequestAndTrack(replacementRequest, occurrence))
        assertNull(cachedArtworkForRequestAndTrack(replacementRequest, "another-occurrence"))
        assertNull(cachedArtworkForRequestAndTrack("missing-request-${System.nanoTime()}|", occurrence))
    }
}
