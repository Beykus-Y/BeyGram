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

- [ ] Repeated two-to-four-line sections use refrain styling; unique verses do not.
- [ ] A single repeated line and a long song with one small repeated couplet stay verse.
- [ ] Instrumental gaps display no arbitrary text.
- [ ] Hero, Stack, Zigzag, Tower and Arc all appear across a few tracks.
- [ ] Camera pan and push-in never cut off a word at the screen edge.
- [ ] Camera does not pump on every word or jump between words.
- [ ] Reduce motion and Calm stop camera/scale/rotation but keep the current-word accent.
- [ ] There is no flashing by default; the energy response stays subtle.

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