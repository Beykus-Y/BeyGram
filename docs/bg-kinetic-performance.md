# BG Kinetic performance audit

Static audit of revision `d192721f1` (Android, DEV base). No frame-rate, jank, CPU, GPU, memory,
energy or audio-underrun number is claimed here: the target device was not available for this pass.

## Per-frame path

While the Lyrics panel is resumed and the track is playing, `rememberLyricsPosition` publishes a
position at the selected 30 or 60 Hz target. A visual-phrase timeline is built once per document:
long source lines are grouped into 1–5-word phrases, and line-only words get approximate internal
timings. The stage reads playback position inside the Canvas draw lambdas; active phrase and early
entry are `derivedStateOf`, so a position tick does not recompose the stage. With camera on, a
`derivedStateOf` computes one `KineticCameraPose` per position; all world layers read that pose in
their `graphicsLayer` blocks without recomposition.

Within one frame the renderer:

1. Finds the accent cue with one indexed pass and blends the accent colour over 90 ms.
2. Uses the precomputed camera pose: curved travel from the previous world placement to the current
   focus, focus zoom/reveal, world roll/yaw/pitch and a bounded three-phrase layer window. The
   current phrase stays upright; previous/next layers get relative perspective.
3. Draws the outgoing phrase, following phrase and current phrase in at most three full-screen
   `graphicsLayer` canvases. The previous layer fades after the current phrase starts; the next is
   pre-visible at low alpha. A short inter-phrase gap reuses the prepared scene; a long pause fades
   it in the draw phase.
4. Draws each pre-measured `TextLayoutResult` with translate/rotate/scale, per-cue entry arcs,
   cue-dependent durations, a small overshoot and a one-to-one shared-word carry. A scene with outline
   typography uses a second pre-measured stroke layout; Tilted/Ransom geometry is precomputed. No text
   measurement or layout happens in a frame.

The frame path creates no `FloatArray` inside `drawKineticScene`: each Canvas owns a
`KineticDrawScratch` reused for emphasis and word motion. Glyph centers and carry keys are cached at
measurement time; carry pairs and world-space carry offsets are computed once per phrase, not per
frame. World placements are built once per document/viewport. The two parallax background blobs
are plain circles with no bitmap or shader allocation. Glyph geometry, fill/outline layouts,
typography styles and the four-phrase LRU are prepared on a serial `Dispatchers.Default` worker. The
early-entry index and camera pose are derived state, so a position tick does not recompose the
stage. The LRU stays on the composition thread. Measurement for the previous and next phrase is
prefetched. A phrase that does not fit as separate words is re-measured at 0.9 and 0.82 scale before
one wrapped block with bounded reduction; these attempts never run on a frame. At most three scene
layers plus one background are drawn, and all transforms come from absolute playback position, not
an accumulating clock.

## Lifecycle and allocation bounds

- The frame sampler runs inside `repeatOnLifecycle(RESUMED)` and stops when the panel is closed or
  backgrounded.
- Pause, buffering and network wait stop both the Media3 sampler and the BG Mix projection.
- A track, account or queue-index change creates a new occurrence, clock and stage cache.
- The scene cache is bounded to four visual phrases; each phrase is 1..5 words. Longer source lines
  are split before measurement, so the old 12-cue whole-line cap is no longer the layout path.
- The phrase timeline, pseudo timings and world placements are built once per document/viewport.
  They allocate only phrase metadata, not an unbounded list of rendered scenes.
- A short inter-phrase gap draws the prepared outgoing scene without new measurement. The
  long-gap fade is computed inside the draw lambda; only the visible/hidden boolean recomposes.
- A phrase change is captured once, at the index change. If the incoming scene was not ready, the
  outgoing scene is dropped and the new phrase uses the plain-text fallback, so a late scene cannot
  replay the old phrase.
- The previous/next layer fade is applied in `graphicsLayer` from playback position; it does not
  recompose the stage or allocate a new scene.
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

- Every glyph is a separate `drawText` call. There is no glyph atlas; at most three 1–5-word lyric
  layers are drawn, plus twelve low-alpha background circles.
- One camera-pose value is created per position tick and shared by all layers. Layer transforms are
  scalar assignments in `graphicsLayer`, not per-layer data objects.
- The following phrase can be composed at low alpha while it is still off-screen; it is bounded to
  one layer and clipped by the stage.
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