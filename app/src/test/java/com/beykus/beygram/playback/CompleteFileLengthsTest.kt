package com.beykus.beygram.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompleteFileLengthsTest {
    @Test fun matchingVersionIsRememberedWithoutAnotherDiskRead() {
        var reads = 0
        val lengths = CompleteFileLengths {
            reads++
            10L
        }

        assertEquals(10L, lengths.lengthFor("/music/song.mp3", 10L, refreshReplaced = false))
        assertEquals(10L, lengths.lengthFor("/music/song.mp3", 10L, refreshReplaced = true))
        assertEquals(1, reads)
    }

    @Test fun replacedPathIsRejectedOnPlaybackAndAdmittedOnceAtItsNewLength() {
        var diskLength = 10L
        var reads = 0
        val lengths = CompleteFileLengths {
            reads++
            diskLength
        }
        assertEquals(10L, lengths.lengthFor("/music/song.mp3", 10L, refreshReplaced = true))

        // Playback asks for the new message size while the remembered version is still the old one. It must not read
        // the disk here; the background admission path owns the fresh check.
        assertNull(lengths.lengthFor("/music/song.mp3", 20L, refreshReplaced = false))
        assertEquals(1, reads)

        // The same path now holds the replaced complete file. Admission checks it once and remembers the new version.
        diskLength = 20L
        assertEquals(20L, lengths.lengthFor("/music/song.mp3", 20L, refreshReplaced = true))
        assertEquals(2, reads)
        assertEquals(20L, lengths.lengthFor("/music/song.mp3", 20L, refreshReplaced = true))
        assertEquals(2, reads)
    }

    @Test fun partialReplacementIsNotRemembered() {
        var diskLength = 4L
        var reads = 0
        val lengths = CompleteFileLengths {
            reads++
            diskLength
        }

        assertNull(lengths.lengthFor("/music/song.mp3", 20L, refreshReplaced = true))
        assertNull(lengths.lengthFor("/music/song.mp3", 20L, refreshReplaced = true))
        assertEquals(2, reads)

        diskLength = 20L
        assertEquals(20L, lengths.lengthFor("/music/song.mp3", 20L, refreshReplaced = true))
    }
}
