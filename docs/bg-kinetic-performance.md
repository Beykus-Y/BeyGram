# BG Kinetic performance audit

Static audit of revision `d192721f1` (Android, DEV base). No frame-rate, jank, CPU, GPU, memory,
energy or audio-underrun number is claimed here: the target device was not available for this pass.

## Per-frame path

While the Lyrics panel is resumed and the track is playing, `rememberLyricsPosition` publishes a
position at the selected 30 or 60 Hz target. The kinetic stage reads that value inside the Canvas
draw lambda, so a position change invalidates drawing only; it does not recompose the stage. The
active line index is a `derivedStateOf`, so recomposition happens only when the line changes.

Within one draw the renderer:

1. Finds the accent cue with one indexed pass and blends the accent colour over 90 ms.
2. Computes the camera pose. Compact compositions use a focus zoom bounded by the current word's
   measured size (at most 1.32), a focus pan with real zoom headroom, a bank and a pull-out; wide
   or asymmetric compositions keep the measured-safe phrase zoom instead of being cropped. Push-in
   and pull-out are derived from the absolute line progress.
3. Optionally draws the outgoing scene and the incoming scene during a 360 ms early-entry montage or
   a 180–380 ms line-start montage. A short inter-line gap reuses the last prepared scene; a long
   pause fades it out in the draw phase.
4. Draws each pre-measured `TextLayoutResult` with translate/rotate/scale. Per-word travel and a
   shared-word carry are pure transforms on the same measured block. A scene with outline typography
   uses a second pre-measured stroke layout, not a per-frame stroke conversion. Tilted rows use
   precomputed row angles and Ransom uses precomputed per-word faces/scales/tilts; no re-layout
   happens per frame.

The frame path no longer creates an `IndexedValue` per glyph or a new center per glyph: both loops
use an index, the draw-scope center is read once, glyph centers and carry keys are cached at
measurement time, and emphasis plus per-word travel are written into reused scratch arrays. Glyph
geometry, fill and outline text layouts, typography styles and the four-scene LRU are prepared on a
serial `Dispatchers.Default` worker. The early-entry index is a `derivedStateOf`, so a position tick
does not recompose the stage; it only changes when the line changes. The LRU itself stays on the
composition thread. Measurement for the previous and next line is prefetched. A line that does not
fit as separate words is re-measured at 0.9 and 0.82 scale before falling back to one wrapped block
with a bounded font reduction on the same worker; these attempts happen only when a scene is
prepared, never on a frame. During a transition at most two scenes are drawn; the scene cache stays
bounded and all transforms are derived from the absolute position, not from an accumulating
animation clock.

## Lifecycle and allocation bounds

- The frame sampler runs inside `repeatOnLifecycle(RESUMED)` and stops when the panel is closed or
  backgrounded.
- Pause, buffering and network wait stop both the Media3 sampler and the BG Mix projection.
- A track, account or queue-index change creates a new occurrence, clock and stage cache.
- The scene cache is bounded to four entries; kinetic cues are limited to 2..12 words and otherwise
  fall back to one measured line.
- A short inter-line gap draws the already prepared outgoing scene without new measurement. The
  long-gap fade is computed inside the draw lambda; only the visible/hidden boolean recomposes.
- A line change is captured once, at the index change. If the incoming scene was not ready, the
  outgoing scene is dropped and the new line uses the plain-text fallback, so a late scene cannot
  replay the old phrase.
- Tilted row angles and Ransom per-word faces/scales/tilts are constants stored with the measured
  glyphs; rotation is a draw matrix, not a new text layout.
- Per-word travel and carry are written into reused float arrays; a carry key is a cached string on
  each glyph, so the draw path does not normalise text or allocate motion objects per frame.
- BG Beat data is copied once per track into flat arrays off the UI thread. A beat pulse is read by
  binary search; no FFT, decoding or analyzer work happens in the draw path.
- Reduced motion and Calm skip all per-glyph motion math and draw only static text with the current
  cue accent.
- The renderer never owns a timer or a thread that outlives the composition.

## Remaining static costs

- Every glyph is a separate `drawText` call. There is no glyph atlas, and very long phrases fall
  back to one line rather than a large layout.
- The camera path allocates a few `Offset` values per frame; they are bounded and not per glyph.
- A position sample is published at the target rate even when the lyric line has no word cues, but
  the Canvas still redraws only the active line.
- The first line of a track is measured on the worker; until it is ready the stage shows the plain
  centered line. Later lines are prefetched.

## Manual measurement on the target device

Target: Samsung Galaxy M21, Android 16. Compare four configurations with the same fixture and
volume: regular BG Lyrics, BG Kinetic 60, BG Kinetic 30, BG Kinetic with power saver. Repeat with
camera and music response on, then with reduce motion.

For each configuration capture:

- frame interval P50/P95/P99 and missed frames from `dumpsys gfxinfo` or a Perfetto/FrameTiming
  trace while a known word-timed fixture plays for at least 60 seconds;
- CPU and GPU time from the same trace, and process RSS before/after;
- battery delta over a fixed 10-minute playback window;
- audio underruns and audible stutters (logcat AudioTrack/MediaCodec counters and listening);
- cold-cache and warm-cache preparation time for the first line;
- seek forward/back, pause/resume, track switch and BG Mix crossfade behaviour.

Acceptance targets are proposals until measured: no audio underrun, no stale word after a seek, no
frame longer than two target intervals at P95, and no visible drift between the highlighted word
and the vocal on the [word-timed set](bg-lyrics-test-tracks.md). Do not mark 60 FPS as achieved
without the trace. The 30/60 settings control the position sampling rate; they do not guarantee
the display refresh rate.