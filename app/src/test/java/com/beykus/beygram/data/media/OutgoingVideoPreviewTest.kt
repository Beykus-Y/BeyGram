package com.beykus.beygram.data.media

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The outgoing-video preview is a one-off frame. The tests pin the size boundary, the previous
 * full-size fallback and the ownership rule: every selected frame is recycled, even when writing
 * the JPEG thumbnail fails.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OutgoingVideoPreviewTest {
    private fun bitmap(): Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

    @Test
    fun `a large video uses the bounded decoder and recycles that frame`() {
        val scaled = bitmap()
        val full = bitmap()
        var fullCalls = 0

        val result = withOutgoingVideoPreviewFrame(
            width = 3_840,
            height = 2_160,
            maxDimension = 640,
            decodeScaled = { scaled },
            decodeFullSize = { fullCalls += 1; full },
            consume = { it }
        )

        assertSame(scaled, result)
        assertTrue("bounded frame must be recycled", scaled.isRecycled)
        assertFalse("unused full-size frame stays owned by the test", full.isRecycled)
        assertEquals("full-size decode must not run", 0, fullCalls)
        full.recycle()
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
            decodeScaled = { scaledCalls += 1; scaled },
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
    fun `missing metadata falls back to the previous full-size decoder`() {
        val full = bitmap()
        var scaledCalls = 0

        val result = withOutgoingVideoPreviewFrame(
            width = 0,
            height = 0,
            maxDimension = 640,
            decodeScaled = { scaledCalls += 1; bitmap() },
            decodeFullSize = { full },
            consume = { it }
        )

        assertSame(full, result)
        assertEquals(0, scaledCalls)
        assertTrue(full.isRecycled)
    }

    @Test
    fun `a null scaled frame falls back to the full-size decoder`() {
        val full = bitmap()
        var scaledCalls = 0

        val result = withOutgoingVideoPreviewFrame(
            width = 1_920,
            height = 1_080,
            maxDimension = 640,
            decodeScaled = { scaledCalls += 1; null },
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
            decodeScaled = { throw IllegalArgumentException("scaled frame unavailable") },
            decodeFullSize = { full },
            consume = { it }
        )

        assertSame(full, result)
        assertTrue(full.isRecycled)
    }

    @Test
    fun `both decoders failing still produces no thumbnail`() {
        val result = withOutgoingVideoPreviewFrame(
            width = 1_920,
            height = 1_080,
            maxDimension = 640,
            decodeScaled = { null },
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
                decodeScaled = { frame },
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
    }

    @Test
    fun `the bounded frame keeps the previous portrait thumbnail size`() {
        assertEquals(180 to 320, outgoingThumbnailSize(2_160, 3_840))
        assertEquals(180 to 320, outgoingThumbnailSize(360, 640))
    }

    @Test
    fun `small frames are not upscaled and thin frames keep a nonzero side`() {
        assertEquals(100 to 50, outgoingThumbnailSize(100, 50))
        assertEquals(1 to 320, outgoingThumbnailSize(1, 4_000))
    }
}
