package com.beykus.beygram.data.soundcloud

import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCloudApiTest {
    private val transcoding = ScTranscoding("https://example.invalid/synthetic", "aac_96k", "hls", false, 96, "audio/mp4")

    @Test fun extensionlessManifestRetainsExplicitHlsMimeAndTransport() {
        val audio = requireNotNull(soundCloudAudioFromTranscoding(
            transcoding,
            "https://playback.media-streaming.soundcloud.cloud/manifest?fixture=true",
        ))
        assertEquals(ProviderAudioTransport.Hls, audio.transport)
        assertEquals("application/x-mpegURL", audio.mimeType)
    }

    @Test fun fileSuffixNeverOverridesTheTranscodingProtocol() {
        val audio = requireNotNull(soundCloudAudioFromTranscoding(
            transcoding.copy(protocol = "progressive"),
            "https://cf-media.sndcdn.com/progressive.m3u8",
        ))
        assertEquals(ProviderAudioTransport.Progressive, audio.transport)
        assertEquals("audio/mp4", audio.mimeType)
    }

    @Test fun unknownProtocolAndUnknownMediaHostDoNotBecomePlayable() {
        assertNull(soundCloudAudioFromTranscoding(transcoding, "https://example.invalid/manifest"))
        assertNull(soundCloudAudioFromTranscoding(
            transcoding.copy(protocol = "unknown"), "https://cf-hls-media.sndcdn.com/manifest",
        ))
    }
}
