package com.beykus.beygram.data.speech

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class SpeechDownloadRecoveryTest {
    @Test fun brokenReadRechecksTheUpdatedNetworkBeforeShowingGenericFailure() {
        for (blockedReason in listOf(SpeechError.Network, SpeechError.MeteredNetwork)) {
            var networkFailure: SpeechError? = null
            val error = assertThrows(SpeechException::class.java) {
                readSpeechDownloadArtifact(checkCurrentNetwork = {
                    networkFailure?.let { throw SpeechException(it) }
                }) {
                    networkFailure = blockedReason
                    throw IOException("read broke before progress")
                }
            }
            assertEquals(blockedReason, error.reason)
        }
    }

    @Test fun healthyNetworkKeepsTheOriginalFailureAsTheCause() {
        val io = IOException("endpoint timed out")
        val error = assertThrows(SpeechException::class.java) {
            readSpeechDownloadArtifact(checkCurrentNetwork = {}) { throw io }
        }
        assertEquals(SpeechError.Download, error.reason)
        assertSame(io, error.cause)
    }

    @Test fun diskWriteFailureDoesNotReadTheChangedNetworkState() {
        var networkFailure: SpeechError? = null
        val diskIo = IOException("staging write failed")
        val error = assertThrows(SpeechException::class.java) {
            readSpeechDownloadArtifact(checkCurrentNetwork = {
                networkFailure?.let { throw SpeechException(it) }
            }) {
                writeSpeechStaging {
                    networkFailure = SpeechError.MeteredNetwork
                    throw diskIo
                }
            }
        }
        assertEquals(SpeechError.Storage, error.reason)
        assertSame(diskIo, error.cause)
    }

    @Test fun cancellationAndIntegrityAreNotReclassified() {
        val cancel = CancellationException()
        val integrity = SpeechException(SpeechError.Integrity)
        assertSame(cancel, assertThrows(CancellationException::class.java) {
            readSpeechDownloadArtifact(checkCurrentNetwork = { error("must not recheck") }) { throw cancel }
        })
        assertSame(integrity, assertThrows(SpeechException::class.java) {
            readSpeechDownloadArtifact(checkCurrentNetwork = { error("must not recheck") }) { throw integrity }
        })
    }
}
