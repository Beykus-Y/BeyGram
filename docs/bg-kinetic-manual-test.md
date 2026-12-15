# BG Kinetic manual test checklist

Use a DEV prerelease from the DEV channel (tag `dev-*`) on the target phone. Do not install it over
a production package. Report each row as pass, fail or not tested; attach a screen recording for
sync failures and a logcat excerpt with the `BgKinetic` tag for diagnostics.

## Setup

- [ ] Use the dev-907 reproduction settings once: visual style Focus, motion Smooth, camera and music response on, reduce motion off, 60 FPS, Compact text, left alignment.
- [ ] Re-check «Терминал» by LILDRUGHILL and ROCKET (161 s): LRCLIB text must appear again after the coverage fix, with no privacy change.
- [ ] Enable the BG Kinetic experiment in lyrics display settings.
- [ ] Enable external lyric lookup (needed for the LRCLIB word-timed set).
- [ ] Open a track whose duration matches the record and select BG Kinetic.
- [ ] Set Motion to Smooth, then Dynamic, then Calm.
- [ ] Turn Camera and Music response on, then off.
- [ ] Test 60 FPS, then 30 FPS, then power saver.
- [ ] Enable system reduce-motion / remove animations and repeat the emphasis check.
- [ ] With debug diagnostics on, a long line logs `state=ready` and a `layout=whole-line-*` attempt; `state=unfit` means the static fallback was used.

## Word timing

Use at least one record from [bg-lyrics-test-tracks.md](bg-lyrics-test-tracks.md) in each group:
English, Russian and CJK.

- [ ] The accented word changes at the vocal start, not at the start of the line.
- [ ] The accent stays on the last sung word through a short gap and does not jump ahead.
- [ ] A long line-only phrase is still animated as one readable block, not replaced by static text.
- [ ] A long line with more than 12 word segments is animated at line timing without fake word cues.
- [ ] A one- or two-word line and a long line both show visible motion in Smooth; Dynamic is stronger.
- [ ] A line-only source shows the whole line without a fake per-word accent.
- [ ] A plain-text source stays in the ordinary reader.
- [ ] Switching sources does not lose the current position or flash an old line.
- [ ] A wrong-duration version of the same title does not silently use another record's word timing.
- [ ] Cyrillic and Japanese/Chinese text is readable and does not lose characters.
- [ ] A right-to-left line falls back to a whole-line layout and remains readable.
- [ ] On Compact, Normal and Large text the long-line fallback stays inside the safe area.

## Choreography and camera

- [ ] A 3–5 phrase recording shows a connected montage, not only a cut to a new layout.
- [ ] A 15–25 word line becomes several visual phrases (2–5 words each), not one static block.
- [ ] A line-only source gets approximate word movement, while a word-timed source keeps its real timings.
- [ ] At least five different transitions/angles are visible across the recording.
- [ ] Repeated two-to-four-line sections use refrain styling; unique verses do not.
- [ ] A single repeated line and a long song with one small repeated couplet stay verse.
- [ ] Instrumental gaps display no arbitrary text.
- [ ] Hero, Stack, Zigzag, Tower, Arc, Diagonal, Wave, Split, Editorial, Ribbon, Tilted and Ransom all appear across a few tracks.
- [ ] When a gap precedes a phrase, the next scene starts entering about half a second early; unstarted words are not falsely highlighted.
- [ ] The previous phrase leaves the frame through camera travel/perspective, not an immediate cut; the following phrase can be partly visible early.
- [ ] The world shows a bounded number of phrases (current, previous, next) without piling up old text.
- [ ] Camera yaw/perspective and curved travel are visible between spatially separated phrases; the current phrase stays upright.
- [ ] Camera focus does not crop the active word; Editorial/Ribbon/Hero/Split keep their full composition.
- [ ] Words have visibly different entry arcs, durations, overshoot and rotation inside one phrase, not only the whole block moving.
- [ ] A word repeated in the next phrase travels from its previous world position; it is not drawn twice.
- [ ] Tilted rows are visibly rotated and stay readable; Ransom mixes faces without losing the text.
- [ ] Background blobs parallax subtly and react to energy without hurting readability.
- [ ] Camera off removes world travel/pan/zoom/rotation/drift but keeps the word accent and the single-scene montage.
- [ ] Calm/reduce motion removes the montage/camera/world but keeps the informative word accent.
- [ ] There is no short wrong-accent flash at line or word boundaries; the accent blends over the cue start.
- [ ] A held note gives a small sustained swell without changing its source timestamp.
- [ ] A short gap between phrases holds the outgoing phrase until the camera move starts; the stage never blinks empty.
- [ ] A real pause fades the old phrase out; the next phrase does not replay it.
- [ ] When the next scene was not prepared, the current text appears immediately and never reveals the old phrase.
- [ ] A cold start shows the current line as plain text immediately, never an empty frame while the first scene is measured.
- [ ] Outline text appears before a cue and fills at the real source start; no white flash, no false accent.
- [ ] At least four clearly different type directions appear across the test tracks (brand sans, display black, serif, mono, cursive accent).
- [ ] Outline interior is transparent, holes in О/А/Р/В are correct, and Cyrillic/Latin remain readable.
- [ ] Emoji/CJK/RTL lines fall back to a readable fill and are not clipped.
- [ ] CJK and RTL remain readable in a 320 dp-wide viewport.

## Playback edge cases

- [ ] Pause freezes the accent; resume continues from the same word.
- [ ] Buffering freezes and does not advance lyrics.
- [ ] Seek forward and backward restores the correct word immediately.
- [ ] Skip silence does not leave a stale word.
- [ ] Fast next/previous track switches never show the previous track's line.
- [ ] Repeat One and Repeat All restart cleanly.
- [ ] BG Mix playback follows the audible master deck; a crossfade does not mix two songs' lines.
- [ ] Backgrounding the app stops visual work; returning resumes at the right place.
- [ ] Music does not stutter or drop out while BG Kinetic is visible.

## Layout and accessibility

- [ ] Small phone (Galaxy M21) in portrait: no word overlaps, no clipping, footer visible.
- [ ] Landscape and a large text size either fit or fall back to the readable line.
- [ ] TalkBack reads the current line and the controls remain reachable.
- [ ] Contrast is sufficient in light and dark themes.
- [ ] The experimental switch off returns to the previous BG Lyrics view unchanged.

## Performance evidence

Follow [bg-kinetic-performance.md](bg-kinetic-performance.md). Record frame P50/P95/P99, jank,
CPU/GPU, RSS, battery delta and audio underruns for regular Lyrics, Kinetic 60, Kinetic 30 and
Kinetic power saver. Do not mark 60 FPS as passed without a trace.
