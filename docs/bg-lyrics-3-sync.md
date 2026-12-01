# BG Lyrics sync

The lyrics panel owns no advancing clock. While the panel is resumed and Media3 is playing, it samples the existing engine controller by media ID at up to 60 samples per second. During BG Mix it uses the position of the master deck already published in `PlaybackState`. That native feed is a sequence of confirmed snapshots at a nominal 50 ms. Between two snapshots the projection advances only from the last confirmation, using the monotonic frame clock and the confirmed playback speed, and never more than 120 ms ahead; a new confirmation is reconciled gradually and never moves the display backwards unless it is a seek or a large discontinuity. Pausing, buffering and network wait freeze the projection, and changing track, account or queue index creates a new clock. The engine still owns the handoff and commits the primary item during crossfade.

Source timing uses inclusive starts and exclusive ends for explicit intervals. At overlaps the latest-starting active line owns the existing list's focus. Plain text does not enter the timeline. Line-only LRC uses the next cue as its display boundary. Enhanced LRC uses the next inline cue as a display boundary when an explicit end is unavailable. Lyricsfile word entries may publish only `start_ms`; those starts are kept as exact evidence and the display end is the next source word start or the explicit line end, exactly as enhanced LRC treats inline cues. No word start is synthesized or estimated from text length. Neither representation estimates word starts from text.

## Measurement

Measure source error against manually annotated vocal starts and ends, then measure scheduling separately with synthetic timestamps. Compare visible cue transitions with the playback position in the same capture. Check pause, seek both ways, silence skips, speed changes, track switches, repeats and renderer handover with BG Mix on and off. BG Mix depends on the cadence of the existing native position snapshots. The Android output route and Bluetooth latency need device measurements. No P95 error target has been verified.

## Forced alignment

[Singing-trained CTC with phonemes](https://dafx.de/paper-archive/details/o-wYFu7sQFE_GuYrAHxIHA) and [multilingual contrastive alignment](https://arxiv.org/abs/2306.07744) are candidates for an offline comparison. The [JamendoLyrics benchmark](https://huggingface.co/datasets/jamendolyrics/jamendolyrics) supplies word starts and ends for English, French, German and Spanish. A separate cleared corpus is needed for Russian and CJK, including dense accompaniment, rap, repeated lines and sustained vowels.

A local experiment can constrain an aligner to the known lyric and compare mixture and vocal stem results. Record onset and endpoint error, missed/repeated words, runtime, memory and battery. Published dataset metrics do not establish accuracy on the Samsung M21. Production integration remains separate from the deterministic playback projection.
