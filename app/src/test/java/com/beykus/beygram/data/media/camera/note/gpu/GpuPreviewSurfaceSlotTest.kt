package com.beykus.beygram.data.media.camera.note.gpu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuPreviewSurfaceSlotTest {
    @Test fun attachAndReleaseOwnOnlyThePreviewTarget() {
        val released = mutableListOf<String>()
        val slot = GpuPreviewSurfaceSlot<String, String>(create = { "egl:$it" }, release = released::add)
        val encoderEglSurface = "egl:encoder"

        assertTrue(slot.attach(1, "ui-1"))
        assertEquals("egl:ui-1", slot.current)
        assertTrue(slot.detach(1))
        assertNull(slot.current)
        assertEquals(listOf("egl:ui-1"), released)
        assertFalse(released.contains(encoderEglSurface))
    }

    @Test fun delayedCallbacksFromOldGenerationCannotReplaceOrReleaseNewPreview() {
        val created = mutableListOf<String>()
        val released = mutableListOf<String>()
        val slot = GpuPreviewSurfaceSlot<String, String>(
            create = { "egl:$it".also(created::add) },
            release = released::add
        )

        assertTrue(slot.attach(8, "ui-8"))
        assertTrue(slot.attach(9, "ui-9"))
        assertFalse(slot.attach(8, "late-ui-8"))
        assertFalse(slot.detach(8))
        assertEquals("egl:ui-9", slot.current)
        assertEquals(listOf("egl:ui-8"), released)
        assertEquals(listOf("egl:ui-8", "egl:ui-9"), created)
    }

    @Test fun releaseAndCloseAreIdempotentAndDoNotTouchEncoderOutput() {
        val released = mutableListOf<String>()
        val slot = GpuPreviewSurfaceSlot<String, String>(create = { "egl:$it" }, release = released::add)
        val encoderSurface = "egl:encoder"
        assertTrue(slot.attach(2, "ui-2"))

        assertTrue(slot.detach(2))
        assertTrue(slot.detach(2))
        slot.close()
        slot.close()

        assertEquals(listOf("egl:ui-2"), released)
        assertNull(slot.current)
        assertFalse(released.contains(encoderSurface))
        assertFalse(slot.attach(3, "ui-3"))
    }
}
