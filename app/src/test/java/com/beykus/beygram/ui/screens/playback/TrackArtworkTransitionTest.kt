package com.beykus.beygram.ui.screens.playback

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.beykus.beygram.ui.theme.MinTextContrast
import com.beykus.beygram.ui.theme.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The cover transition rules of the player: what is requested and what is displayed are separate, a late answer never
 * replaces a newer one, and the text keeps its contrast while the surface animates.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrackArtworkTransitionTest {
    private fun bitmap(seed: Int): Bitmap =
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).also { it.eraseColor(seed) }

    private fun state() = TrackArtworkState()

    @Test
    fun aReadyTargetIsShownAndBecomesTheHeldCover() {
        val cover = bitmap(0xFF112233.toInt())
        val state = state()
        val shown = state.visible(ArtworkImage("a|b", cover), "a|b", null, holdPrevious = true)

        assertSame(cover, shown)
        state.held = cover
        assertEquals(cover, state.held)
    }

    @Test
    fun aCoverThatIsAlreadyDecodedWinsOverTheHeldOne() {
        val previous = bitmap(0xFF000000.toInt())
        val cached = bitmap(0xFFFFFFFF.toInt())
        val state = state().apply { held = previous }

        // The key changed and the new cover is known from the peek cache: no frame of the old cover, no placeholder.
        assertSame(cached, state.visible(ArtworkImage("previous|track", previous), "next|track", cached, true))
    }

    @Test
    fun thePreviousCoverStaysUntilTheTargetDecodes() {
        val previous = bitmap(0xFF445566.toInt())
        val state = state().apply { held = previous }

        // A key change keeps the old image in the state; the surface holds it instead of fading through the placeholder.
        assertSame(previous, state.visible(ArtworkImage("old", previous), "new", null, holdPrevious = true))
    }

    @Test
    fun aStaleResultIsNeverShownAsTheNewRequest() {
        val previous = bitmap(0xFF778899.toInt())
        val stale = bitmap(0xFFAABBCC.toInt())
        val state = state().apply { held = previous }

        // A late decode for a track the reader already left must not be drawn as the current one.
        assertSame(previous, state.visible(ArtworkImage("old", stale), "new", null, holdPrevious = true))
    }

    @Test
    fun aListRowNeverHoldsAnotherRowsCover() {
        val previous = bitmap(0xFF123456.toInt())
        val state = state().apply { held = previous }

        assertNull(state.visible(ArtworkImage("old", previous), "new", null, holdPrevious = false))
    }

    @Test
    fun aTrackWithoutCoverFallsBackAfterItResolves() {
        val state = state()
        // Resolved: the request owns the answer, and the answer is "no cover" — the placeholder is correct here.
        assertNull(state.visible(ArtworkImage("track", null), "track", null, holdPrevious = true))
    }

    @Test
    fun theRequestKeyCoversBothSources() {
        assertEquals("|", artworkRequestKey(null, null))
        assertEquals("/art/1.jpg|/audio/1.mp3", artworkRequestKey("/art/1.jpg", "/audio/1.mp3"))
        assertEquals("/art/1.jpg|", artworkRequestKey("/art/1.jpg", null))
    }

    @Test
    fun aCoverSurvivesTheHandoffBetweenTwoSurfacesOfTheSameTrack() {
        val cover = bitmap(0xFF204060.toInt())
        // The preview card decodes the provider file; the committed card asks for the downloaded artwork instead. The
        // occurrence key still yields the cover that was already on screen, so the main card does not blink.
        ArtworkPeek.put("/cache/cover-400.jpg|", cover, trackKey = "occurrence-7")

        val state = state()
        assertSame(cover, state.cached("/files/artwork-7.jpg|", "occurrence-7"))
        assertNull(state.cached("/files/artwork-7.jpg|", "other-occurrence"))
    }

    @Test
    fun aResolvedTintOfAnotherRequestIsIgnored() {
        val held = Color(0xFF335577)
        val stale = Color(0xFF992200)
        val resolution = resolveCoverTint(
            enabled = true,
            requestKey = "new",
            resolvedKey = "old",
            resolvedColor = stale,
            known = null,
            heldColor = held,
            heldReady = true
        )
        assertEquals(held, resolution.color)
        assertTrue(resolution.ready)
    }

    @Test
    fun aKnownTintOfTheRequestIsUsedBeforeTheLookupArrives() {
        val known = CoverTint(Color(0xFF224466))
        val resolution = resolveCoverTint(
            enabled = true,
            requestKey = "track",
            resolvedKey = "",
            resolvedColor = null,
            known = known,
            heldColor = Color(0xFF000000),
            heldReady = true
        )
        assertEquals(Color(0xFF224466), resolution.color)
        assertTrue(resolution.ready)
    }

    @Test
    fun aSurfaceWithNothingShownStartsFromTheTheme() {
        val unresolved = resolveCoverTint(
            enabled = true,
            requestKey = "track",
            resolvedKey = "",
            resolvedColor = null,
            known = null,
            heldColor = null,
            heldReady = false
        )
        assertNull(unresolved.color)
        assertFalse(unresolved.ready)

        // A track without a cover resolves to the accent look; the next request holds that look, not the theme.
        val resolvedWithoutCover = resolveCoverTint(
            enabled = true,
            requestKey = "track",
            resolvedKey = "track",
            resolvedColor = null,
            known = null,
            heldColor = null,
            heldReady = false
        )
        assertNull(resolvedWithoutCover.color)
        assertTrue(resolvedWithoutCover.ready)

        val heldAccent = resolveCoverTint(
            enabled = true,
            requestKey = "next",
            resolvedKey = "track",
            resolvedColor = null,
            known = null,
            heldColor = null,
            heldReady = true
        )
        assertNull(heldAccent.color)
        assertTrue(heldAccent.ready)
    }

    @Test
    fun aHeldTintKeepsTheTrackItCameFrom() {
        val held = Color(0xFF335577)
        val resolution = resolveCoverTint(
            enabled = true,
            requestKey = "new-cover",
            resolvedKey = "old-cover",
            resolvedColor = Color(0xFF992200),
            known = null,
            heldColor = held,
            heldReady = true,
            visualKey = "track-b",
            heldKey = "track-a"
        )
        assertEquals(held, resolution.color)
        assertEquals("track-a", resolution.key)
    }

    @Test
    fun aCachedTintBelongsToTheRequestedTrack() {
        val known = CoverTint(Color(0xFF224466))
        val resolution = resolveCoverTint(
            enabled = true,
            requestKey = "cover",
            resolvedKey = "",
            resolvedColor = null,
            known = known,
            heldColor = Color(0xFF000000),
            heldReady = true,
            visualKey = "track-b",
            heldKey = "track-a"
        )
        assertEquals(Color(0xFF224466), resolution.color)
        assertEquals("track-b", resolution.key)
    }

    @Test
    fun aDisabledPlayerIgnoresEveryCover() {
        val resolution = resolveCoverTint(
            enabled = false,
            requestKey = "track",
            resolvedKey = "track",
            resolvedColor = Color(0xFF00FF00),
            known = null,
            heldColor = Color(0xFF00FF00),
            heldReady = true
        )
        assertNull(resolution.color)
        assertFalse(resolution.ready)
    }

    @Test
    fun textStaysReadableOnEveryFrameOfATintTransition() {
        val base = Color(0xFF101418)
        val themeText = Color(0xFFF2F4F8)
        val themeMuted = Color(0xFF9AA3AD)
        val dark = Color(0xFF0A0C10)
        val light = Color(0xFFF7F3E8)

        // Ink is chosen for the surface that is on screen, so no frame of the animation drops below the theme's floor.
        for (step in 0..10) {
            val surface = androidx.compose.ui.graphics.lerp(dark, light, step / 10f)
            val (text, muted) = coverInkOn(surface, base, themeText, themeMuted)
            assertTrue(
                "text contrast at step $step",
                contrastRatio(text, surface) >= minOf(MinTextContrast, contrastRatio(themeText, base)) - 0.01f
            )
            assertTrue(
                "muted contrast at step $step",
                contrastRatio(muted, surface) >= minOf(MinTextContrast, contrastRatio(themeMuted, base)) - 0.01f
            )
        }
    }

    @Test
    fun theCoverSurfaceKeepsTheThemeTextsWhenTheyStillRead() {
        val base = Color(0xFF101418)
        val surface = coverSurface(
            base = base,
            source = Color(0xFF1B1F26),
            text = Color(0xFFF2F4F8),
            muted = Color(0xFF9AA3AD),
            accent = Color(0xFF6EA8FF),
            maxAmount = 0.4f
        )
        assertEquals(Color(0xFFF2F4F8), surface.text)
        assertEquals(Color(0xFF9AA3AD), surface.muted)
    }
}