package com.beykus.beygram.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuVideoNoteCapabilityPolicyTest {
    @Test
    fun supportedExactTupleIsReportedAvailable() {
        val result = GpuVideoNoteCapabilityPolicy.encoderCapability(
            GpuVideoNoteEncoderEvidence("avc-surface", true, "aac-lc", true)
        )
        assertTrue(result.tupleSupported)
    }

    @Test
    fun missingVideoTupleExplainsExactProfile() {
        val result = GpuVideoNoteCapabilityPolicy.encoderCapability(
            GpuVideoNoteEncoderEvidence(null, false, "aac-lc", true)
        )
        assertEquals("No AVC surface encoder supports 480x480@30", result.reason)
    }

    @Test
    fun missingAudioTupleIsNotReportedAsSupported() {
        val result = GpuVideoNoteCapabilityPolicy.encoderCapability(
            GpuVideoNoteEncoderEvidence("avc-surface", true, null, false)
        )
        assertEquals("No AAC-LC encoder supports 48000 Hz mono at 96000 bps", result.reason)
    }
}
