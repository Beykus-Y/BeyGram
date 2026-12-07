# Handoff for #1471 C1 — full-player seek playhead

- Updated | 08.12.2026, 06:30 (UTC+7)
- Agent and status | OpenCode Go / DeepSeek V4.1 Flash, active; draft PR open, CI not awaited
- Goal and deadline | C1 only: find the real wide per-frame recompose from playback progress in the full-screen music player, and move one hot path into draw/a narrow subscription while keeping 48 dp hit targets, drag/pinch, TalkBack seek and actions, duration/live state, freeze while seeking and lifecycle. No deadline was supplied; the task said to finish after a valid SHA and handoff without waiting for CI.
- Scope and permissions | Isolated worktree and one exact-DEV branch; draft PR to `DEV` only. Do not touch MiniPlayer/dock, karaoke #1696, ProfileMusic, PlaybackEngine, BG Mix, chat history, export, OTA, panel system/config, SDK or heavy Gradle, main/stable/iOS, #1292/#1622, #1113/#1268, extra/paid fallback or other branches. No separate public comments, only the PR.

## Repository state

- Checkout | `/var/lib/jarvis-worker/worktrees/bg0080-c1-player-progress-slice-1208`
- Branch | `jarvis/bg0080-c1-player-progress-slice-1208`
- Base and exact `origin/DEV` | `9da1aa15e1cedd6ec2fa4a6bd6649b354ff1c955`
- Product commit | `c0929e81f46a6d4f101e7234c2dd0d0c15134504`
- Follow-ups | `4546c6844a260671fd99c10e17ff76648279dc72` corrects the zero-fraction draw-test expectation and the handoff; `a53d99135726f84d75004621b11f8821b48090f6` runs the fraction/draw tests as Robolectric tests with a plain test `Application`. The PR head after this handoff refresh is the tested SHA.
- Draft PR | [#1727](https://github.com/Beykus-Y/BeyGram/pull/1727), base `DEV`, draft, not merged
- Worktree state | product commit plus this handoff; no generated files, no local-only source edits
- The handoff is an operational commit on the PR branch, following the C11 precedent; drop it before merge if the owner keeps routine handoffs out of the product diff.

## Completed and verified

- Confirmed the remainder by code inspection at exact DEV:
  - `MusicPlayerSheet.kt` `rememberSmoothPositionMs` writes the interpolated `smoothMs` from `withFrameNanos` on every frame while playing.
  - `PlayerSeekBar` read `smoothMs.value` in composition to compute `played`, so the whole bar (modifier chain, TalkBack semantics, `stateDescription`, `ProgressBarRangeInfo`) was rebuilt per frame. `PlayerTimeRow` already used a whole-second derived state.
  - The wide hierarchy is already isolated: `MusicPlayerUi`/`musicPlayerUi()` carry no position, and `PlayerDetails` reads playback position only through a draw-time provider for BG Beat. Existing commit `4b253b44c` did the same isolation for the mini-player/artwork (A-03/A-04). MiniPlayer/dock, karaoke #1696 and ProfileMusic were not touched.
- Change: the canvas draw lambda reads `smoothMs.value` and computes the fill/thumb fraction at draw time. The accessible value and state description use a `derivedStateOf` whole-second value and milliseconds (not a fraction round-trip), so they match `PlayerTimeRow` labels and cannot drift a second through float truncation.
- Extracted the unchanged track/buffer/fill/thumb drawing into `internal DrawScope.drawSeekBarTrack` with identical colours, rounding, alpha, geometry and draw order. No layout, gesture, hit-target, duration, keyboard or lifecycle change.
- Added deterministic tests:
  - `PlayerSeekFractionTest` (Robolectric plain `Application` only for safe class loading): draw fraction moves per interpolated tick; accessible fraction only moves with the whole second; a pending target freezes both; edges/unknown duration are clamped.
  - `PlayerSeekBarTest` (Robolectric Compose): fast tick within one second leaves `stateDescription` and `ProgressBarRangeInfo` on 0:01 (before the change the range followed the tick), the next second advances, a 0.8 pending target stays frozen while smooth position moves, `SetProgress` invokes the seek callback, and the node keeps at least 48 dp height.
  - `PlayerSeekTrackDrawTest` (Robolectric native graphics): the rendered fill/thumb end matches the expected position for 0.25, 0.5 and 0 (the thumb remains at the track start).
- Not run locally: this panel has no JDK/Android SDK, and the task forbids heavy Gradle/SDK work. CI is the first execution. No device measurement, so no FPS/thermal/battery/TalkBack claim.
- No Android session/package was touched; no APK was installed.

## Incomplete and blocked

- CI has not run yet. Expected check: `:app:testDevDebugUnitTest --tests '*PlayerSeekFractionTest' --tests '*PlayerSeekBarTest' --tests '*PlayerSeekTrackDrawTest'` plus the existing player/screenshot suites.
- Device acceptance is pending for 60/120 Hz draw behavior, pause, seek, playback speed, engine switch, collapsed full-player composition and TalkBack. The code keeps the existing smoothing/seek/freeze/lifecycle mechanisms and only moves the state read, so these are regression checks, not claimed results.
- No change to MiniPlayer/dock, karaoke #1696, ProfileMusic, PlaybackEngine, BG Mix, chat, export or OTA; no extra/paid path and no provider/model switch.

## Public status

- Draft PR [#1727](https://github.com/Beykus-Y/BeyGram/pull/1727) is open against `DEV`; issue #1471 was not commented on because the task allows only the PR.
- CI result was not awaited, per the task. Check the PR checks before any merge.

## Next steps

1. Read PR [#1727](https://github.com/Beykus-Y/BeyGram/pull/1727) checks for `PlayerSeekBarTest`, `PlayerSeekFractionTest`, `PlayerSeekTrackDrawTest` and existing player/screenshot tests.
2. If CI finds a visual difference, compare `drawSeekBarTrack` with the pre-change `PlayerSeekBar` canvas at `9da1aa15e`; colours, round caps, alpha 0.32 buffer and 0.42 thumb centre are intended to be identical.
3. Before merge, remove this operational handoff from the product diff if routine handoffs must stay out of `DEV`; keep the product commit and tests.
4. After a device pass only, report measured frame behavior; until then keep the public claim to "the seek bar no longer reads the interpolated position in composition".
