package com.beykus.beygram.data.media

import android.app.Application
import android.graphics.Bitmap
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The outgoing-video preview is a one-off frame. The tests pin the proportional size boundary, the
 * previous full-size fallback, cancellation and the ownership rule: every selected frame is recycled,
 * even when writing the JPEG thumbnail fails.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class OutgoingVideoPreviewTest {
    private fun bitmap(): Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

    @Test
    fun `a large video uses the bounded decoder and recycles that frame`() {
        val scaled = bitmap()
        val full = bitmap()
        var fullCalls = 0
        var target: Pair<Int, Int>? = null

        val result = withOutgoingVideoPreviewFrame(
            width = 3_840,
            height = 2_160,
            maxDimension = 640,
            decodeScaled = { width, height -> target = width to height; scaled },
            decodeFullSize = { fullCalls += 1; full },
            consume = { it }
        )

        assertSame(scaled, result)
        assertEquals("the scaled request keeps the landscape aspect ratio", 640 to 360, target)
        assertTrue("bounded frame must be recycled", scaled.isRecycled)
        assertFalse("unused full-size frame stays owned by the test", full.isRecycled)
        assertEquals("full-size decode must not run", 0, fullCalls)
        full.recycle()
    }

    @Test
    fun `a portrait video uses a portrait bounded decoder target`() {
        val scaled = bitmap()
        var target: Pair<Int, Int>? = null

        val result = withOutgoingVideoPreviewFrame(
            width = 2_160,
            height = 3_840,
            maxDimension = 640,
            decodeScaled = { width, height -> target = width to height; scaled },
            decodeFullSize = { error("full-size decode must not run") },
            consume = { it }
        )

        assertSame(scaled, result)
        assertEquals("the scaled request keeps the portrait aspect ratio", 360 to 640, target)
        assertTrue(scaled.isRecycled)
    }

    @Test
    fun `an already small video keeps the previous full-size decoder`() {
        val scaled = bitmap()
        val full = bitmap()
        var scaledCalls = 0

        val result = withOutgoingVideoPreviewFrame(
            width = 640,
            height = 360,
            maxDimension = 640,
            decodeScaled = { _, _ -> scaledCalls += 1; scaled },
            decodeFullSize = { full },
            consume = { it }
        )

        assertSame(full, result)
        assertEquals("no second decode is needed at the boundary", 0, scaledCalls)
        assertTrue(full.isRecycled)
        assertFalse(scaled.isRecycled)
        scaled.recycle()
    }

    @Test
    fun `invalid metadata sides fall back to the previous full-size decoder`() {
        for ((width, height) in listOf(0 to 0, 0 to 3_840, 3_840 to 0, -1 to 3_840)) {
            val full = bitmap()
            var scaledCalls = 0

            val result = withOutgoingVideoPreviewFrame(
                width = width,
                height = height,
                maxDimension = 640,
                decodeScaled = { _, _ -> scaledCalls += 1; bitmap() },
                decodeFullSize = { full },
                consume = { it }
            )

            assertSame("${width}x$height must not ask for a scaled frame", full, result)
            assertEquals("${width}x$height", 0, scaledCalls)
            assertTrue(full.isRecycled)
        }
    }

    @Test
    fun `a null scaled frame falls back to the full-size decoder`() {
        val full = bitmap()
        var scaledCalls = 0

        val result = withOutgoingVideoPreviewFrame(
            width = 1_920,
            height = 1_080,
            maxDimension = 640,
            decodeScaled = { _, _ -> scaledCalls += 1; null },
            decodeFullSize = { full },
            consume = { it }
        )

        assertSame(full, result)
        assertEquals(1, scaledCalls)
        assertTrue(full.isRecycled)
    }

    @Test
    fun `a throwing scaled decoder falls back to the full-size decoder`() {
        val full = bitmap()

        val result = withOutgoingVideoPreviewFrame(
            width = 1_920,
            height = 1_080,
            maxDimension = 640,
            decodeScaled = { _, _ -> throw IllegalArgumentException("scaled frame unavailable") },
            decodeFullSize = { full },
            consume = { it }
        )

        assertSame(full, result)
        assertTrue(full.isRecycled)
    }

    @Test
    fun `a cancelled scaled decode propagates without falling back`() {
        var fullCalls = 0

        assertThrows(CancellationException::class.java) {
            withOutgoingVideoPreviewFrame(
                width = 1_920,
                height = 1_080,
                maxDimension = 640,
                decodeScaled = { _, _ -> throw CancellationException("scaled decode cancelled") },
                decodeFullSize = { fullCalls += 1; bitmap() },
                consume = { it }
            )
            Unit
        }

        assertEquals("cancellation must not start a second decode", 0, fullCalls)
    }

    @Test
    fun `a cancelled full-size decode propagates`() {
        assertThrows(CancellationException::class.java) {
            withOutgoingVideoPreviewFrame(
                width = 640,
                height = 360,
                maxDimension = 640,
                decodeScaled = { _, _ -> error("scaled decode must not run") },
                decodeFullSize = { throw CancellationException("full-size decode cancelled") },
                consume = { it }
            )
            Unit
        }
    }

    @Test
    fun `both decoders failing still produces no thumbnail`() {
        val result = withOutgoingVideoPreviewFrame(
            width = 1_920,
            height = 1_080,
            maxDimension = 640,
            decodeScaled = { _, _ -> null },
            decodeFullSize = { null },
            consume = { it }
        )

        assertNull(result)
    }

    @Test
    fun `a thumbnail write failure still recycles the selected frame`() {
        val frame = bitmap()

        assertThrows(IllegalStateException::class.java) {
            withOutgoingVideoPreviewFrame(
                width = 3_840,
                height = 2_160,
                maxDimension = 640,
                decodeScaled = { _, _ -> frame },
                decodeFullSize = { error("full-size decode must not run") },
                consume = { throw IllegalStateException("JPEG write failed") }
            )
            Unit
        }

        assertTrue(frame.isRecycled)
    }

    @Test
    fun `the bounded frame keeps the previous landscape thumbnail size`() {
        assertEquals(320 to 180, outgoingThumbnailSize(3_840, 2_160))
        assertEquals(320 to 180, outgoingThumbnailSize(640, 360))
        assertEquals(320 to 181, outgoingThumbnailSize(3_840, 2_170))
    }

    @Test
    fun `the bounded frame keeps the previous portrait thumbnail size`() {
        assertEquals(180 to 320, outgoingThumbnailSize(2_160, 3_840))
        assertEquals(180 to 320, outgoingThumbnailSize(360, 640))
        assertEquals(181 to 320, outgoingThumbnailSize(2_170, 3_840))
    }

    @Test
    fun `very narrow portrait and landscape frames keep nonzero sides`() {
        assertEquals(1 to 640, outgoingThumbnailSize(1, 4_000, maxSide = 640))
        assertEquals(640 to 1, outgoingThumbnailSize(4_000, 1, maxSide = 640))
        assertEquals(1 to 320, outgoingThumbnailSize(1, 4_000))
        assertEquals(320 to 1, outgoingThumbnailSize(4_000, 1))
    }

    @Test
    fun `small frames are not upscaled and the long side stays bounded`() {
        assertEquals(100 to 50, outgoingThumbnailSize(100, 50))
        assertEquals(319 to 100, outgoingThumbnailSize(319, 100))
        assertEquals(320 to 240, outgoingThumbnailSize(4_001, 3_000))
        assertEquals(320, maxOf(outgoingThumbnailSize(4_001, 3_000).first, outgoingThumbnailSize(4_001, 3_000).second))
    }
}
