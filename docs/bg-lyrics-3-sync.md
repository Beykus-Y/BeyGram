# BG Lyrics sync

The lyrics panel owns no advancing clock. While the panel is resumed and Media3 is playing, it samples the existing engine controller by media ID at up to 60 samples per second. During BG Mix it uses the position of the master deck already published in `PlaybackState`. That native feed is a sequence of confirmed snapshots at a nominal 50 ms. Between two snapshots the projection advances only from the last confirmation, using the monotonic frame clock and the confirmed playback speed, and never more than 120 ms ahead; a new confirmation is reconciled gradually and never moves the display backwards unless it is a seek or a large discontinuity. Pausing, buffering and network wait freeze the projection, and changing track, account or queue index creates a new clock. The engine still owns the handoff and commits the primary item during crossfade.

Source timing uses inclusive starts and exclusive ends for explicit intervals. At overlaps the latest-starting active line owns the existing list's focus. Plain text does not enter the timeline. Line-only LRC uses the next cue as its display boundary. Enhanced LRC uses the next inline cue as a display boundary when an explicit end is unavailable. Lyricsfile word entries may publish only `start_ms`; those starts are kept as exact evidence and the display end is the next source word start or the explicit line end, exactly as enhanced LRC treats inline cues. No word start is synthesized or estimated from text length. Neither representation estimates word starts from text.

## Measurement

Measure source error against manually annotated vocal starts and ends, then measure scheduling separately with synthetic timestamps. Compare visible cue transitions with the playback position in the same capture. Check pause, seek both ways, silence skips, speed changes, track switches, repeats and renderer handover with BG Mix on and off. BG Mix depends on the cadence of the existing native position snapshots. The Android output route and Bluetooth latency need device measurements. No P95 error target has been verified.

## Forced alignment

Forced alignment is researched separately in [bg-lyrics-alignment-research.md](bg-lyrics-alignment-research.md).
The pinned JamendoLyrics revision covers 118 songs in English, German, Spanish, French, Portuguese
and Italian, with 61 polyphonic, 19 non-lexical and 2 overlapping examples, and has no Russian
subset. Whisper, WhisperX, wav2vec2/XLS-R CTC, torchaudio and MFA are candidate desktop baselines;
aeneas is not acceptable because of AGPL. No model is shipped, no audio is uploaded, and no accuracy
is claimed. A 75 MB or larger model is already a meaningful cost on the Galaxy M21, so any on-device
prototype needs a separate technical and privacy decision. Production integration remains separate
from the deterministic playback projection.
