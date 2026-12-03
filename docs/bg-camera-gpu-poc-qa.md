# BG Camera 2.0 GPU camera and microphone prototype

The synthetic and physical POC harness remains Android instrumentation. A first production capture core now lives in `app/src/main/java/com/beykus/beygram/data/media/camera/note/gpu/`: CameraX Preview supplies an OES texture; GLES applies the circular mask and timestamps frames into an AVC surface encoder; AudioRecord feeds AAC; MediaMuxer waits for both formats and drains bounded EOS. Instrumentation aliases the production mask, texture and geometry classes so its existing fixtures exercise those exact primitives.

The production core is not yet wired into `VideoNoteRecorder` or a visible chat preview. The normal chat path remains legacy, and no GPU toggle is shown in Experiments. `GpuVideoNoteBackendFactory.prepare()` requires a successful CameraX bind and a timestamped first frame rendered by the production mask into an EGL pbuffer before the dispatcher selects GPU. It keeps the CameraX/OES/GLES lease on one worker and transfers it once to capture; the recorder attaches the AVC encoder surface to that same GLES context without rebinding the camera. The GL renderer can now draw each masked frame to a separate generation-tracked UI EGL surface and then to the independent encoder EGL surface. `GpuVideoNotePreviewOutput` accepts UI surface attach/release commands on the renderer worker; UI integration must enqueue attach before capture start. Destroying/replacing the preview during active capture cancels the session, while encoder EGL ownership remains with the capture worker. The preflight creates no `AudioRecord`; the microphone starts only after capture attaches the encoder surface and receives a fresh camera frame. Cancel, dispose and lifecycle stop close an untransferred lease on its owning worker. Selection/fallback UI remains unwired. Camera switch, long recording and user-facing recovery remain follow-up work. Ordinary Dev/Prod builds keep their application IDs.

## Synthetic checks on a clean emulator

Build `:app:assembleDevDebug :app:assembleDevDebugAndroidTest`. Run `com.beykus.beygram.data.media.camera.note.GpuNotePocTest` with AndroidJUnitRunner on the emulator. Cases cover 1, 15 and 59.5 seconds, decoded AVC mask and AAC tone/silence, PTS and track offsets, an OES producer with crop/rotation/mirror, and a fresh take after cancellation or writer failure. The OES fixture uses a Canvas producer with known colors, so it tests the production shader/geometry pipeline independently of sensor metadata. It does not exercise the production capture-session wiring or prove physical camera compatibility.

## Physical bench

1. Build on a trusted host with `-PbeygramCameraPoc=true -PallowMissingTelegramCredentials=true :app:assembleDevDebug :app:assembleDevDebugAndroidTest`.
2. Verify the app APK package is `com.beykus.beygram.camera.poc` and the instrumentation target matches it. Only use these isolated APKs for the physical bench. Use an authorized device and an explicit device serial. Install by replacement with `adb -s <test-device> install -r <app-apk>` and `adb -s <test-device> install -r -t <test-apk>`. Leave this separate app without a Telegram account.
3. Frame a synthetic chart with distinct corners and test in good light. Run front and rear separately for 1000, 15000 and 59500 ms:

```text
adb -s <test-device> shell am instrument -w -e class com.beykus.beygram.data.media.camera.note.PocHardwareTest -e cameraPocFacing front -e cameraPocDurationMs 1000 com.beykus.beygram.camera.poc.test/androidx.test.runner.AndroidJUnitRunner
```

4. Record device/lens/build, test status, and `BGCameraPoc` for timestamp evidence. It prints submitted/discarded frames, initial source offset, audio clock drift, source end offset and mux track timing. A/V uses BOOTTIME and one take origin. A camera with UNKNOWN timestamp provenance fails preparation until a calibrated mapping is available. The frame-rate request alone is insufficient, so the test inspects the MP4 sample cadence.
5. The host checks a decodable square AVC/AAC file, the initial sync sample, mask, observed FPS, duration, and sync tolerances. The camera, microphone, codecs, surface, and private output file belong to the test and are released or removed after it. Use a controlled audio/visual impulse to supplement timestamp-based measurements before enabling any user mode.

Physical tests require authorized devices. The first implementation deliberately has a single lens and one clip per take.
