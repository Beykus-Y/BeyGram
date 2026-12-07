package com.beykus.beygram.data.media

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.media.ExifInterface
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.domain.model.storyCropRect
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class StoryMediaPreparerPhotoTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun earlyRecycleKeepsTheFilteredCropAndItsColorAndAlpha() {
        for ((w, h) in listOf(160 to 90, 90 to 200)) {
            val source = chart(w, h, ColorSpace.get(ColorSpace.Named.DISPLAY_P3), alpha = true)
            val baseline = legacyRaster(source)
            val actual = renderAndConsumeStoryPhotoBitmap(source, 1080, 1920)
            try {
                assertTrue("decoded source should not live until JPEG encoding", source.isRecycled)
                assertEquals(1080, actual.width)
                assertEquals(1920, actual.height)
                assertEquals(baseline.colorSpace, actual.colorSpace)
                assertEquals(baseline.hasAlpha(), actual.hasAlpha())
                assertEquals(baseline.density, actual.density)
                assertTrue("filtered central crop must match the old pixels for ${w}×${h}", baseline.sameAs(actual))
            } finally {
                actual.recycle()
                baseline.recycle()
            }
        }
    }

    @Test fun alreadyTargetSizedImmutableSourceIsNotRecycledAsAnIntermediate() {
        val mutable = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val immutable = try {
            checkNotNull(mutable.copy(Bitmap.Config.ARGB_8888, false))
        } finally {
            mutable.recycle()
        }
        val result = renderAndConsumeStoryPhotoBitmap(immutable, 1080, 1920)
        try {
            assertSame(immutable, result)
            assertTrue("caller still owns the returned bitmap", !result.isRecycled)
        } finally {
            result.recycle()
        }
    }

    @Test fun preparedJpegMatchesTheOldCropAfterExifRotation() = runBlocking {
        val file = folder.newFile("rotated.jpg")
        val original = chart(160, 90, ColorSpace.get(ColorSpace.Named.SRGB), alpha = false)
        try {
            file.outputStream().use { assertTrue(original.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
        } finally {
            original.recycle()
        }
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val oriented = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val expectedBytes = try {
            assertEquals(90, oriented.width)
            assertEquals(160, oriented.height)
            val baseline = legacyRaster(oriented)
            try {
                ByteArrayOutputStream().also {
                    assertTrue(baseline.compress(Bitmap.CompressFormat.JPEG, 90, it))
                }.toByteArray()
            } finally {
                if (baseline !== oriented) baseline.recycle()
            }
        } finally {
            oriented.recycle()
        }

        val result = StoryMediaPreparer(RuntimeEnvironment.getApplication()).prepare(
            OutgoingMedia(path = file.absolutePath, fileName = file.name, mimeType = "image/jpeg", kind = MediaKind.Photo)
        ).media
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
        assertEquals("image/jpeg", result.mimeType)
        assertTrue(result.size in 1L..(10L * 1024 * 1024))
        assertArrayEquals(expectedBytes, java.io.File(result.path).readBytes())
    }

    private fun chart(width: Int, height: Int, colors: ColorSpace, alpha: Boolean): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888, alpha, colors).apply {
            density = 320
            val pixels = IntArray(width * height) { index ->
                val x = index % width
                val y = index / width
                Color.argb(if (alpha) 80 + (x * 11 + y * 7) % 176 else 255,
                    x * 17 % 256, y * 23 % 256, (x * 5 + y * 13) % 256)
            }
            setPixels(pixels, 0, width, 0, 0, width, height)
        }

    private fun legacyRaster(source: Bitmap): Bitmap {
        val crop = storyCropRect(source.width, source.height)
        val middle = Bitmap.createBitmap(source, crop.left, crop.top, crop.width, crop.height)
        val result = Bitmap.createScaledBitmap(middle, 1080, 1920, true)
        if (middle !== source && middle !== result) middle.recycle()
        return result
    }
}
