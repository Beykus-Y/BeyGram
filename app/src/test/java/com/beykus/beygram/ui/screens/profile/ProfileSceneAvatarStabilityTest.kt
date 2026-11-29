package com.beykus.beygram.ui.screens.profile

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.domain.model.AvatarPhoto
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.ui.theme.BeyGramTheme
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class ProfileSceneAvatarStabilityTest {
    @get:Rule val compose = createComposeRule()

    private fun solidBitmap(argb: Int, size: Int = 128): ImageBitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(argb)
        return bmp.asImageBitmap()
    }

    private var hostView: View? = null

    private fun sampleCenterPixel(): Int {
        val view = checkNotNull(hostView) { "hostView not attached" }
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(bmp)) }
        return bmp.getPixel(bmp.width / 4, (840 * 38) / 100)
    }

    private fun isRedDominant(argb: Int) =
        AndroidColor.red(argb) > 180 && AndroidColor.green(argb) < 80 && AndroidColor.blue(argb) < 80

    private fun isGreenDominant(argb: Int) =
        AndroidColor.green(argb) > 180 && AndroidColor.red(argb) < 80 && AndroidColor.blue(argb) < 80

    private fun isBlueDominant(argb: Int) =
        AndroidColor.blue(argb) > 180 && AndroidColor.red(argb) < 80 && AndroidColor.green(argb) < 80

    private fun isFallbackMagenta(argb: Int) =
        AndroidColor.red(argb) > 180 && AndroidColor.blue(argb) > 180 && AndroidColor.green(argb) < 80

    private fun fullCoverFrame(): ProfileSceneFrame = ProfileSceneFrame(
        collapse = 0f,
        travelPx = 300f,
        stageHeightPx = 840f,
        stageBottomPx = 840f,
        titleRect = SceneRect(40f, 680f, 680f, 760f),
        statusRect = SceneRect(40f, 768f, 680f, 808f),
        badgesRect = SceneRect(40f, 808f, 680f, 808f),
        photoWidthPx = 720f,
        photoHeightPx = 840f,
        revealEnabled = true,
        canToggleReveal = true,
        avatarRect = SceneRect(0f, 0f, 720f, 840f),
        layerScale = 1f,
        layerSidePx = 840f,
        clipTopPx = 0f,
        parallaxPx = 0f,
        displayedBottomPx = 840f
    )

    @Test
    fun rapidSwipeSequenceWithDelayedDecodeNeverShowsFallbackAndWarmsCache() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pathA = File(context.cacheDir, "a.jpg").apply { writeBytes(byteArrayOf(1)) }.absolutePath
        val pathB = File(context.cacheDir, "b.jpg").apply { writeBytes(byteArrayOf(2)) }.absolutePath
        val pathC = File(context.cacheDir, "c.jpg").apply { writeBytes(byteArrayOf(3)) }.absolutePath

        val files = mapOf(
            1 to MutableStateFlow(MediaFileState(1, localPath = pathA)),
            2 to MutableStateFlow(MediaFileState(2, localPath = pathB)),
            3 to MutableStateFlow(MediaFileState(3, localPath = pathC))
        )
        val photoA = AvatarPhoto(smallFileId = 1, bigFileId = 1, photoId = 101L)
        val photoB = AvatarPhoto(smallFileId = 2, bigFileId = 2, photoId = 102L)
        val photoC = AvatarPhoto(smallFileId = 3, bigFileId = 3, photoId = 103L)

        var currentPhoto by mutableStateOf<AvatarPhoto?>(photoA)
        var currentIndex by mutableIntStateOf(0)
        val decodeCounts = mutableMapOf<String, Int>()
        val deferredB = CompletableDeferred<ImageBitmap?>()
        val deferredC = CompletableDeferred<ImageBitmap?>()

        val decoder: ProfileSceneBitmapDecoder = { path, _ ->
            decodeCounts[path] = (decodeCounts[path] ?: 0) + 1
            when (path) {
                pathA -> solidBitmap(AndroidColor.RED)
                pathB -> deferredB.await()
                pathC -> deferredC.await()
                else -> null
            }
        }

        compose.setContent {
            hostView = LocalView.current
            BeyGramTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    ProfileSceneAvatarLayer(
                        initials = "AB",
                        color = Color.Magenta,
                        photo = currentPhoto,
                        frame = { fullCoverFrame() },
                        reveal = { 1f },
                        visibility = { 1f },
                        loadLargePhoto = true,
                        observeFile = { files.getValue(it) },
                        downloadFile = {},
                        photoCount = 3,
                        photoIndex = currentIndex,
                        accountId = "acc1",
                        profileId = 42L,
                        decoder = decoder,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        compose.waitForIdle()
        assertTrue("Photo A should be displayed", isRedDominant(sampleCenterPixel()))

        // Switch A -> B while B is artificially delayed: A must remain visible, never Magenta fallback.
        compose.runOnIdle {
            currentPhoto = photoB
            currentIndex = 1
        }
        compose.waitForIdle()
        val pixelDuringB = sampleCenterPixel()
        assertFalse("Must never flash Magenta fallback between A and B", isFallbackMagenta(pixelDuringB))
        assertTrue("Previous photo A must stay rendered while B decodes", isRedDominant(pixelDuringB))

        // Complete B -> Green appears.
        deferredB.complete(solidBitmap(AndroidColor.GREEN))
        compose.waitForIdle()
        assertTrue("Photo B should now be displayed", isGreenDominant(sampleCenterPixel()))

        // Switch B -> C while C is delayed -> B remains visible.
        compose.runOnIdle {
            currentPhoto = photoC
            currentIndex = 2
        }
        compose.waitForIdle()
        val pixelDuringC = sampleCenterPixel()
        assertFalse("Must never flash Magenta fallback between B and C", isFallbackMagenta(pixelDuringC))
        assertTrue("Previous photo B must stay rendered while C decodes", isGreenDominant(pixelDuringC))

        // Complete C -> Blue appears.
        deferredC.complete(solidBitmap(AndroidColor.BLUE))
        compose.waitForIdle()
        assertTrue("Photo C should now be displayed", isBlueDominant(sampleCenterPixel()))

        // Return C -> A: warm cache hit, no re-decode of A and immediate Red display.
        val decodesBeforeReturn = decodeCounts[pathA] ?: 0
        compose.runOnIdle {
            currentPhoto = photoA
            currentIndex = 0
        }
        compose.waitForIdle()
        assertTrue("Returning to A must hit warm cache immediately", isRedDominant(sampleCenterPixel()))
        assertEquals("Warm cache should avoid re-decoding A", decodesBeforeReturn, decodeCounts[pathA])
    }

    @Test
    fun staleDecodeResultIsDiscardedOnFastSwitchAndThumbnailUpgradesToFull() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pathBSmall = File(context.cacheDir, "b_small.jpg").apply { writeBytes(byteArrayOf(1)) }.absolutePath
        val pathCSmall = File(context.cacheDir, "c_small.jpg").apply { writeBytes(byteArrayOf(2)) }.absolutePath
        val pathCBig = File(context.cacheDir, "c_big.jpg").apply { writeBytes(byteArrayOf(3)) }.absolutePath

        val files = mapOf(
            1 to MutableStateFlow(MediaFileState(1, localPath = pathBSmall)),
            2 to MutableStateFlow(MediaFileState(2, localPath = pathCSmall)),
            3 to MutableStateFlow(MediaFileState(3, localPath = pathCBig))
        )
        val photoB = AvatarPhoto(smallFileId = 1, bigFileId = 1, photoId = 201L)
        val photoC = AvatarPhoto(smallFileId = 2, bigFileId = 3, photoId = 202L)

        var currentPhoto by mutableStateOf<AvatarPhoto?>(photoB)
        val deferredB = CompletableDeferred<ImageBitmap?>()
        val deferredCBig = CompletableDeferred<ImageBitmap?>()

        val decoder: ProfileSceneBitmapDecoder = { path, _ ->
            when (path) {
                pathBSmall -> deferredB.await()
                pathCSmall -> solidBitmap(AndroidColor.GREEN)
                pathCBig -> deferredCBig.await()
                else -> null
            }
        }

        compose.setContent {
            hostView = LocalView.current
            BeyGramTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    ProfileSceneAvatarLayer(
                        initials = "CD",
                        color = Color.Magenta,
                        photo = currentPhoto,
                        frame = { fullCoverFrame() },
                        reveal = { 1f },
                        visibility = { 1f },
                        loadLargePhoto = true,
                        observeFile = { files.getValue(it) },
                        downloadFile = {},
                        accountId = "acc1",
                        profileId = 77L,
                        decoder = decoder,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        compose.waitForIdle()
        // Quickly switch to C before B finishes.
        compose.runOnIdle { currentPhoto = photoC }
        compose.waitForIdle()
        // C thumbnail (Green) should already be visible.
        assertTrue("Thumbnail for C should render while big C decodes", isGreenDominant(sampleCenterPixel()))

        // Now stale B finishes late (Red) — must NOT overwrite C!
        deferredB.complete(solidBitmap(AndroidColor.RED))
        compose.waitForIdle()
        assertTrue("Stale B result must be discarded", isGreenDominant(sampleCenterPixel()))

        // Now C full-res finishes (Blue) — upgrades smoothly from thumbnail to full.
        deferredCBig.complete(solidBitmap(AndroidColor.BLUE))
        compose.waitForIdle()
        assertTrue("C should upgrade to full-res Blue", isBlueDominant(sampleCenterPixel()))
    }

    @Test
    fun switchingProfileOrAccountImmediatelyClearsHeldBitmapAndHandlesMissingOrBrokenFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pathA = File(context.cacheDir, "p1.jpg").apply { writeBytes(byteArrayOf(1)) }.absolutePath
        val brokenPath = File(context.cacheDir, "broken.jpg").apply { writeBytes(byteArrayOf(9)) }.absolutePath

        val files = mapOf(
            1 to MutableStateFlow(MediaFileState(1, localPath = pathA)),
            2 to MutableStateFlow(MediaFileState(2, localPath = brokenPath)),
            3 to MutableStateFlow(MediaFileState(3, localPath = null))
        )
        var accountId by mutableStateOf("acc1")
        var profileId by mutableStateOf(10L)
        var currentPhoto by mutableStateOf<AvatarPhoto?>(AvatarPhoto(1, 1, 1001L))
        val decodeAttempts = AtomicInteger(0)

        val decoder: ProfileSceneBitmapDecoder = { path, _ ->
            decodeAttempts.incrementAndGet()
            when (path) {
                pathA -> solidBitmap(AndroidColor.RED)
                else -> null // simulate decode failure for brokenPath
            }
        }

        compose.setContent {
            hostView = LocalView.current
            BeyGramTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    ProfileSceneAvatarLayer(
                        initials = "EF",
                        color = Color.Magenta,
                        photo = currentPhoto,
                        frame = { fullCoverFrame() },
                        reveal = { 1f },
                        visibility = { 1f },
                        loadLargePhoto = true,
                        observeFile = { files.getValue(it) },
                        downloadFile = {},
                        accountId = accountId,
                        profileId = profileId,
                        decoder = decoder,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        compose.waitForIdle()
        assertTrue("Profile 10 photo A should render Red", isRedDominant(sampleCenterPixel()))

        // Switch profile to 20 with unready/missing file (localPath = null): must clear held bitmap immediately.
        compose.runOnIdle {
            profileId = 20L
            currentPhoto = AvatarPhoto(3, 3, 2001L)
        }
        compose.waitForIdle()
        assertFalse("Profile 10 bitmap must not leak to Profile 20", isRedDominant(sampleCenterPixel()))
        assertTrue("Profile 20 without ready file should show fallback", isFallbackMagenta(sampleCenterPixel()))

        // Switch back to profile 10 with photo A, then switch account to acc2 with broken file: must clear immediately.
        compose.runOnIdle {
            profileId = 10L
            currentPhoto = AvatarPhoto(1, 1, 1001L)
        }
        compose.waitForIdle()
        assertTrue(isRedDominant(sampleCenterPixel()))

        compose.runOnIdle {
            accountId = "acc2"
            currentPhoto = AvatarPhoto(2, 2, 3001L)
        }
        compose.waitForIdle()
        assertFalse("Account acc1 bitmap must not leak to acc2", isRedDominant(sampleCenterPixel()))
        assertTrue("Broken decode on acc2 should fall back cleanly", isFallbackMagenta(sampleCenterPixel()))
    }
}
