# BG Camera 2.0 — baseline and hardware checks

## Baseline

- DEV commit: `92ca1355e034ddafd9faf5eecd446950c6a80f18`.
- CameraX 1.6.2. BG Media gitlink: `5ef4ed3276503b1add632f2a5ee5aae909e0be67`.
- [Android DEV channel at this commit](https://github.com/Beykus-Y/BeyGram/actions/runs/46644917799): build, unit tests and signing succeeded. Use the signed `dev-beta-92ca1355e034ddafd9faf5eecd446950c6a80f18` artifact for a device A/B on the Dev channel.
- Local Windows compile and targeted tests used Gradle 9.4.1 and SDK 36.1. Dev APK and instrumentation APK built. 251 unit tests passed in 40 classes. The local APK uses the BG Media stub and the project option to allow absent Telegram API credentials. Use the CI artifact for an A/B involving music or Telegram.
- The initial local attempt failed the credential check for the empty worktree. The rerun used the existing Gradle option below. Local C++/Kotlin compiler warnings remain baseline observations. There were no targeted test failures.

```powershell
.\gradlew.bat --offline --no-daemon -PallowMissingTelegramCredentials=true `
  :app:assembleDevDebug :app:assembleDevDebugAndroidTest :app:testDevDebugUnitTest `
  --tests '*CameraCapturePolicyTest' --tests '*VideoNote*' --tests '*VideoFrameRatePolicyTest' `
  --tests '*MediaLimitsTest'
```

Recreate the baseline from the exact commit and submodule SHA in a separate worktree. Keep the same SDK, daemon toolchain and application signing for comparable builds.

## Legacy protection

PR 1 preserves the recording algorithm, processing and delivery in these files. The legacy recorder exposes read-only ownership and uses an external admission wrapper. The diagnostic scheduler shares the same admission policy. Paths start at `app/src/main/java/com/beykus/beygram/`.

- `ui/screens/chat/VideoNoteRecorder.kt`, `VideoNote.kt`, `VideoNoteExportCenter.kt`, `VideoNotePreview.kt`
- `data/media/VideoNoteProcessor.kt`, `VideoNoteCameraSurvey.kt`, `VideoNoteFpsDecision.kt`, `VideoFrameRatePolicy.kt`, `VideoMessageSettingsStore.kt`
- `data/media/VideoNoteUseCaseGeometry.kt`, `VideoNoteSendTracker.kt`, `VideoNoteDiagnostics.kt`, `VideoNoteFpsCheck.kt` and active probes
- `data/tdlib/OutgoingMediaContent.kt`, `TdLibTelegramRepository.kt`, `playback/AudioCoexistenceSettings.kt`, `PlaybackEngine.kt`
- Preserve the existing #1376 coexistence contract in `ui/screens/chat/ChatScreen.kt`, including focus before capture and terminal cleanup. Later integration should adapt only outside the legacy take lifecycle.

## Device report

No physical camera tests were run for the baseline build in this workspace. Record these on an authorized device using synthetic scenes and a test recipient.

1. Record the device, Android version, build SHA and CameraX version. Use Galaxy M21 (Android 16) first and A55 where available. Hold the phone in the same position, set the same orientation/zoom, and compare the same lighting and scene.
2. Open attachment camera from an existing draft. Repeat warm and cold opens, front/back and photo/video changes. Compare tap-to-first-visible-frame timing and check Back, rotation, screen lock and permission changes. Close or background during a timed still or video and check that stale output does not enter the next draft.
3. Record an ordinary video with and without mic permission. Check that the take stops on background and that returning to the cameraview offers a working preview. Check that another camera action after closing succeeds.
4. For legacy video notes, repeat #234 (actual FPS), #237 (480/640 crop at 1×), #319 (torch and screen brightness restoration), and #1228 (46-second take, recovery preview, retry and actual receive). Include ordinary video note hold/cancel/lock/send and #1376 music policy. Compare RAW and final PTS, geometry and frame samples using the existing diagnostics. A successful TDLib enqueue and confirmed send should be reported separately.
5. For physical A/B, use the same Dev app ID and signing key. Any authorized update uses `adb install -r` and session verification following AGENTS.md. Stop on a signature/version conflict. Instrumentation is restricted to an emulator or a separate application ID.


## Camera Core follow-up

The attachment camera evaluates each lens with a complete Preview + capture SessionConfig.
Try the requested lens first, then the alternate lens. An explicit unsupported answer is skipped.
An unavailable query can use the existing SDR Preview + one output setup and gets one bind attempt.
The lease is shared by attachment capture, the legacy recording entry point and active diagnostics.
If the camera is occupied, the other entry point reports an unavailable camera. Active diagnostics retain ownership through their cleanup.

Attachment preview is ready when its own COMPATIBLE PreviewView reports STREAMING. The
`BGCamera` event `attachment_first_frame_ms` measures the time from the open or rebind request
to that state. It contains mode, facing and elapsed time. The checks use a synthetic lifecycle
regression for a late Start, rapid Pause/Resume before Finalize and rejected overlapping owners.
On a physical validation run, repeat these transitions with a real video take and verify that the
next camera use can open only after the previous recording finalizes. Check the preview after
navigation from a chat and after closing an active diagnostic run.
