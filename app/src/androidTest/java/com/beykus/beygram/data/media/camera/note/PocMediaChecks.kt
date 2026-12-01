package com.beykus.beygram.data.media.camera.note

import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal data class PocTrackTiming(val firstUs: Long, val lastUs: Long, val frames: Int, val maxGapUs: Long)
internal data class PocTrackReport(val video: PocTrackTiming, val audio: PocTrackTiming) {
    val offsetUs get() = audio.firstUs - video.firstUs
    val driftUs get() = (audio.lastUs - video.lastUs) - offsetUs
}

internal fun checkPocTracks(file: File, expectedFrames: Int? = null): PocTrackReport {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        assertEquals(2, extractor.trackCount)
        val tracks = (0 until extractor.trackCount).associateBy {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
        }
        val videoIndex = tracks.getValue(MediaFormat.MIMETYPE_VIDEO_AVC)
        val audioIndex = tracks.getValue(MediaFormat.MIMETYPE_AUDIO_AAC)
        val format = extractor.getTrackFormat(videoIndex)
        assertEquals(480, format.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(480, format.getInteger(MediaFormat.KEY_HEIGHT))
        if (format.containsKey(MediaFormat.KEY_ROTATION)) assertEquals(0, format.getInteger(MediaFormat.KEY_ROTATION))
        extractor.selectTrack(videoIndex)
        assertTrue("First AVC sample must be sync", extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
        val video = checkPocTiming(extractor, expectedFrames)
        extractor.unselectTrack(videoIndex)
        extractor.selectTrack(audioIndex)
        extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        return PocTrackReport(video, checkPocTiming(extractor, null))
    } finally {
        extractor.release()
    }
}

private fun checkPocTiming(extractor: MediaExtractor, expectedFrames: Int?): PocTrackTiming {
    val first = extractor.sampleTime
    assertTrue(first >= 0)
    var previous = first - 1
    var frames = 0
    var maxGap = 0L
    while (extractor.sampleTrackIndex >= 0) {
        val time = extractor.sampleTime
        assertTrue("Non-increasing PTS at sample $frames", time > previous)
        if (frames > 0) maxGap = maxOf(maxGap, time - previous)
        if (expectedFrames != null) {
            val expected = frames.toLong() * 1_000_000L / GpuNotePoc.FPS
            assertTrue("PTS $time deviates from ideal $expected", abs(time - expected) <= 1000)
        }
        previous = time
        frames++
        if (!extractor.advance()) break
    }
    if (expectedFrames != null) assertEquals(expectedFrames, frames)
    assertTrue(frames > 0)
    return PocTrackTiming(first, previous, frames, maxGap)
}

internal fun checkPocMask(file: File, timesUs: List<Long>, synthetic: Boolean) {
    MediaMetadataRetriever().use { retriever ->
        retriever.setDataSource(file.absolutePath)
        for (timeUs in timesUs) {
            val frame = checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST))
            try {
                assertEquals(480, frame.width)
                assertEquals(480, frame.height)
                if (synthetic) assertTrue(Color.red(frame.getPixel(240, 240)) > 120)
                // Inspect every outside pixel at each timestamp, including the circular boundary.
                val pixels = IntArray(frame.width * frame.height)
                frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
                for (y in 0 until frame.height) {
                    for (x in 0 until frame.width) {
                        val dx = x - 239.5
                        val dy = y - 239.5
                        if (dx * dx + dy * dy < 240 * 240) continue
                        val color = pixels[y * frame.width + x]
                        if (maxOf(Color.red(color), Color.green(color), Color.blue(color)) > 24) {
                            throw AssertionError("Unmasked output at ($x, $y), t=$timeUs")
                        }
                    }
                }
            } finally {
                frame.recycle()
            }
        }
    }
}

/** Decode the complete AAC track and check the programmed tone/silence pattern near both ends. */
internal fun checkPocDecodedTone(file: File, durationUs: Long) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
        }
        extractor.selectTrack(track)
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(extractor.getTrackFormat(track), null, null, 0)
            codec.start()
            verifyDecodedTone(extractor, codec, durationUs)
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}

private fun verifyDecodedTone(extractor: MediaExtractor, codec: MediaCodec, durationUs: Long) {
    val info = MediaCodec.BufferInfo()
    var inputDone = false
    var outputDone = false
    var samples = 0L
    var firstTone = 0
    var silence = 0
    var lastTone = 0
    val deadline = SystemClock.elapsedRealtime() + 30_000L
    val lastSecond = (durationUs - 1L) / 1_000_000L
    while (!outputDone) {
        check(SystemClock.elapsedRealtime() < deadline) { "AAC decoder EOS timed out" }
        if (!inputDone) {
            val input = codec.dequeueInputBuffer(1000)
            if (input >= 0) {
                val buffer = checkNotNull(codec.getInputBuffer(input))
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    codec.queueInputBuffer(input, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }
        val index = codec.dequeueOutputBuffer(info, 2000)
        if (index >= 0) {
            try {
                val pcm = checkNotNull(codec.getOutputBuffer(index)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                pcm.position(info.offset)
                pcm.limit(info.offset + info.size)
                var sample = 0L
                while (pcm.remaining() >= 2) {
                    val time = info.presentationTimeUs + sample++ * 1_000_000L / POC_SAMPLE_RATE
                    val value = abs(pcm.short.toInt())
                    if (time in 20_000L..75_000L) firstTone = maxOf(firstTone, value)
                    if (time in 250_000L..600_000L) silence = maxOf(silence, value)
                    if (time in (lastSecond * 1_000_000L + 20_000L)..(lastSecond * 1_000_000L + 75_000L)) {
                        lastTone = maxOf(lastTone, value)
                    }
                }
                samples += sample
                outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            } finally {
                codec.releaseOutputBuffer(index, false)
            }
        }
    }
    assertTrue("Expected audible tones, peaks $firstTone and $lastTone", firstTone > 3000 && lastTone > 3000)
    assertTrue("Unexpected signal in silent region: $silence", silence < 300)
    assertTrue("Wrong decoded audio sample count: $samples",
        abs(samples - durationUs * POC_SAMPLE_RATE / 1_000_000L) <= 2048)
}
