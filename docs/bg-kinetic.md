# BG Kinetic

BG Kinetic is an Android lyrics display mode. Enable its experiment, open Lyrics, and select BG Kinetic in the style sheet. Its existing motion choice controls entry intensity. Camera, music response, frame sampling, power saver and reduced motion are independent controls. Color emphasis never flashes: it marks the last cue whose real source timing has started, so it stays on the sung word through short gaps. Reduced motion and Calm stop decorative movement but keep that informative emphasis. Unstarted words stay visible at reduced emphasis so the phrase can be read, while the accent and entry motion begin exactly at the source start and never before it. The existing text size preference also applies, and the canvas exposes the current line to accessibility services.

The renderer operates on the vocal timeline by playback position, so a seek directly selects the corresponding composition and motion phase. Geometry uses measured Compose text, safe rows, and a four-scene LRU. A serial worker typesets the current and following lines while the LRU itself stays on the composition thread, and a cached scene is shown in the same frame as its line. A line whose word layout does not fit is measured again as one wrapped block with a bounded font reduction; a line-only source takes the same path. This keeps long lines on the animated Canvas instead of silently replacing them with static text, without inventing word cues. The plain static text remains only when even the whole-line attempts cannot fit. Long, tightly shaped, and bidirectional phrases retain a complete text run. Space-delimited words (Latin and Cyrillic) split into cues, and adjacent CJK/Hangul segments may split without a space; a syllable split inside a Latin word, an RTL line, or a source that divides a grapheme keeps the full run. The camera blends between the previous and current word and pushes in once per phrase, so it neither jumps between cues nor pumps on every word. A slow position-derived drift keeps long phrases alive; it stops with Calm and reduced motion.

The optional music response uses already-published BG Beat analysis for the same track and account. Only analyzed beats with trusted phase and non-extrapolated events contribute to the pulse. Trusted stable tempo can select a shorter entrance. Existing phrase-loudness samples control the strength of the visual emphasis. The current projection has no dedicated bass or semantic section labels.

Choreography uses a conservative local heuristic instead of pretending to know song metadata. It looks for a repeated block of two to four consecutive vocal lines, needs at least two occurrences, and only applies refrain styling when the repeated lines cover at least 20 percent of the vocal lines. A single repeated line, a block that would include an instrumental line, or a small repeated couplet in a long song stays verse. Documents above 512 lines skip the heuristic and use verse styling. The resulting confidence is written to the debug diagnostics log. Once a refrain is detected, verse lines choose from Hero, Stack and Zigzag and refrain lines choose from Arc, Tower and Hero; a song without a detected refrain keeps all five compositions. The heuristic reads only the loaded lyric document, so it is deterministic and works offline. Additional signals can be consumed when a suitable read-only contract is available. The feature never starts music analysis or alters lyric timestamps.

An optional glyph-hole transition was evaluated and deliberately left out of the base mode. Compose exposes measured text bounds but not a reliable closed counter contour for an arbitrary font, script or fallback glyph; obtaining one would need a native Skia/FreeType outline path, containment tests and a per-font validation pass. Cyrillic, CJK and RTL fonts may have no single counter, and a moving camera through a hole conflicts with reduced motion and with fast phrase cuts. A safe attempt would be a separate experimental branch with per-glyph path extraction, a bounded camera solver and a conventional fallback for every unsupported glyph. Its visual benefit and cost remain unmeasured, so it is not an acceptance criterion for BG Kinetic MVP.

## Deferred for owner review

- A cover-derived dynamic background needs the artwork colour pipeline to be passed into the lyrics
  panel; it is intentionally not guessed from the app theme. The static `beyGramPalette()` remains.
- Semantic word emphasis is not implemented. A fixed keyword or punctuation rule would be
  language-biased and could mislead; it needs a reviewed language-aware contract.
- Line-to-line transitions are a position-exact cut plus the incoming word entry, not a morphed
  camera move. A cross-line morph would need an overlap solver and device review.
- The five compositions plus the verse/refrain pools are the MVP. Adding more layouts is deferred
  until the owner reviews the current set on a real phone.

## Regression note (dev-907)

The first physical review reported that long lines barely animated while one- or two-word lines did. A line
without usable word cues was measured as a single 1.28× line; when it did not fit, the Canvas was replaced by
static text. The adaptive whole-line measurement, the loading/ready/unfit state and the visible whole-line
entrance above are the fix. The existing short-line golden is unchanged; the long-line goldens are recorded on
Linux through the visual workflow. Real-device confirmation is still required.

## Validation

The Roborazzi test uses production Compose, a plain Application and synthetic lyric data. Its golden exercises exact word timing after a backward seek. Geometry fixtures exercise each template, non-overlap, repeatability, RTL and syllable fallback. Motion fixtures cover deterministic entry phases, beat eligibility and sampling choices. Choreography fixtures cover repeated-block eligibility and low-confidence fallback. The [manual checklist](bg-kinetic-manual-test.md), [performance protocol](bg-kinetic-performance.md), [word-timed set](bg-lyrics-test-tracks.md) and [alignment research](bg-lyrics-alignment-research.md) hold the device and research steps that are not automated.

The diagnostics option in debug builds adds a lyric cue log tagged `BgKinetic` with source enum, precision, section and refrain confidence, line index, scene state (loading/ready/unfit), whole-line flag, glyph count, layout attempt, viewport, effective motion options and sampled position. It also labels render passes `BG Kinetic draw` in a system trace. It emits neither lyric content nor account or track metadata.

To measure on the Galaxy M21, compare regular Lyrics, BG Kinetic at 30 FPS, and BG Kinetic at 60 FPS using a cleared fixture with known timing. Capture frame P50/P95/P99, jank, CPU, GPU, memory, battery and native render underruns. Repeat at least for a cold cache, a warm cache, BG Mix crossfade and ExoPlayer playback. Validate seek and resume with the same fixtures, and distinguish renderer scheduling from source alignment and audio-output latency. The 30/60 options are targets for the Media3 sampler. BG Mix exposes native snapshots at a nominal 50 ms interval during playback, so its timeline follows those snapshots without extrapolation. Raising the BG Mix update cadence would require a separately agreed playback contract. Renderer throughput and audio underruns remain unmeasured.
