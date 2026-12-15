package com.beykus.beygram.data.media

/**
 * Evidence about one encoded sample at a prospective segment boundary.
 *
 * [codecSyncFlag] is only the encoder/container's sync flag. It is deliberately not treated as
 * proof of random access. [independentDecodeConfirmedAtUs] must come from a separate bitstream or
 * decoder check that confirmed this sample can be decoded without prior segment state.
 */
internal data class VideoNoteBoundaryEvidence(
    val presentationTimeUs: Long,
    val codecSyncFlag: Boolean,
    val independentDecodeConfirmedAtUs: Long?
)

/**
 * Chooses the earliest safe sample at or after a sync request, strictly before its hard deadline.
 * Returns null when the request was late/ignored or there is no independently confirmed point.
 * This is a pure policy prototype; production recording/segmentation does not call it.
 */
internal fun selectConfirmedVideoNoteBoundaryUs(
    requestAtUs: Long,
    hardDeadlineUs: Long,
    evidence: Iterable<VideoNoteBoundaryEvidence>
): Long? {
    if (hardDeadlineUs <= requestAtUs) return null

    return evidence.asSequence()
        .filter { sample ->
            sample.presentationTimeUs >= requestAtUs &&
                sample.presentationTimeUs < hardDeadlineUs &&
                sample.codecSyncFlag
        }
        .filter { sample ->
            val confirmedAtUs = sample.independentDecodeConfirmedAtUs ?: return@filter false
            confirmedAtUs >= sample.presentationTimeUs && confirmedAtUs < hardDeadlineUs
        }
        .minOfOrNull(VideoNoteBoundaryEvidence::presentationTimeUs)
}
