# BG Kinetic

BG Kinetic is an Android lyrics display mode. Enable its experiment, open Lyrics, and select BG Kinetic in the style sheet. Its existing motion choice controls entry intensity. Camera, music response, frame sampling, power saver and reduced motion are independent controls. Color emphasis never flashes. The existing text size preference also applies, and the canvas exposes the current line to accessibility services.

The renderer operates on the vocal timeline by playback position, so a seek directly selects the corresponding composition and motion phase. Geometry uses measured Compose text, safe rows, and a four-scene LRU. A serial worker typesets the current and following lines. Long, tightly shaped, and bidirectional phrases retain a complete text run. Line-only lyrics present a whole phrase and plain lyrics remain in the regular reader.

The optional music response uses already-published BG Beat analysis for the same track and account. Only analyzed beats with trusted phase and non-extrapolated events contribute to the pulse. Trusted stable tempo can select a shorter entrance. Existing phrase-loudness samples control the strength of the visual emphasis. The current projection has no dedicated bass or semantic section labels. Additional signals can be consumed when a suitable read-only contract is available. The feature never starts music analysis or alters lyric timestamps.

An optional glyph-hole transition would need a closed counter contour from the shaped layout plus a verified safe camera path, with a conventional transition for fonts or scripts without counters. Automatic detection and cost remain unmeasured.

## Validation

The Roborazzi test uses production Compose, a plain Application and synthetic lyric data. Its golden exercises exact word timing after a backward seek. Geometry fixtures exercise each template, non-overlap, repeatability, RTL and syllable fallback. Motion fixtures cover deterministic entry phases, beat eligibility and sampling choices.

The diagnostics option in debug builds adds a lyric cue log tagged `BgKinetic` with source enum, precision, line index and sampled position. It also labels render passes `BG Kinetic draw` in a system trace. It emits neither lyric content nor account or track metadata.

To measure on the Galaxy M21, compare regular Lyrics, BG Kinetic at 30 FPS, and BG Kinetic at 60 FPS using a cleared fixture with known timing. Capture frame P50/P95/P99, jank, CPU, GPU, memory, battery and native render underruns. Repeat at least for a cold cache, a warm cache, BG Mix crossfade and ExoPlayer playback. Validate seek and resume with the same fixtures, and distinguish renderer scheduling from source alignment and audio-output latency. The 30/60 options are targets for the Media3 sampler. BG Mix exposes native snapshots at a nominal 50 ms interval during playback, so its timeline follows those snapshots without extrapolation. Raising the BG Mix update cadence would require a separately agreed playback contract. Renderer throughput and audio underruns remain unmeasured.
