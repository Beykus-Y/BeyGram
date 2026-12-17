package com.beykus.beygram.ui.screens.profile

import com.beykus.beygram.ui.motion.MotionCategory
import com.beykus.beygram.ui.motion.MotionPreset
import com.beykus.beygram.ui.motion.MotionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatProfileCoverMotionTest {
    private fun allowed(
        sdk: Int = 34, hardware: Boolean = true, permitted: Boolean = true,
        focused: Boolean = true, saver: Boolean = false, reduce: Boolean = false,
        motion: MotionSettings = MotionSettings(),
    ) = profileCoverMotionAllowed(sdk, hardware, permitted, focused, saver, reduce, motion)

    @Test
    fun glowRequiresHardwareApi33AndAnExplicitUncoveredHost() {
        assertTrue(allowed())
        assertFalse(allowed(sdk = 32))
        assertFalse(allowed(hardware = false))
        assertFalse(allowed(permitted = false))
        assertFalse(allowed(focused = false))
    }

    @Test
    fun reusesUserMotionAndPowerPolicy() {
        assertFalse(allowed(saver = true))
        assertFalse(allowed(reduce = true))
        assertFalse(allowed(motion = MotionSettings(preset = MotionPreset.Off)))
        assertFalse(allowed(motion = MotionSettings(intensityPercent = 0)))
        assertFalse(allowed(motion = MotionSettings(disabledCategories = setOf(MotionCategory.Chats))))
        assertTrue(allowed(motion = MotionSettings(disabledCategories = setOf(MotionCategory.Media))))
    }

    @Test
    fun clockIsCappedAndNeverCatchesUpAnOldFrame() {
        assertTrue(1000f / PROFILE_COVER_FRAME_DELAY_MILLIS <= 15f)
        assertEquals(0f, advanceProfileCoverPhase(0f, -100L, 1f), 0.0001f)
        assertEquals(0.1f / 9f, advanceProfileCoverPhase(0f, 4_000_000_000L, 1f), 0.0001f)
        assertEquals(0.07f / 18f, advanceProfileCoverPhase(0f, 70_000_000L, 2f), 0.0001f)
        assertTrue(advanceProfileCoverPhase(0.998f, 70_000_000L, 1f) < 0.01f)
    }
}
