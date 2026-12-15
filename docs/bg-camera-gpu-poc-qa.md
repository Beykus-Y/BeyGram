# BG Camera 2.0 GPU camera and microphone prototype

The synthetic and physical POC harness remains Android instrumentation. A first production capture core now lives in `app/src/main/java/com/beykus/beygram/data/media/camera/note/gpu/`: CameraX Preview supplies an OES texture; GLES applies the circular mask and timestamps frames into an AVC surface encoder; AudioRecord feeds AAC; MediaMuxer waits for both formats and drains bounded EOS. Instrumentation aliases the production mask, texture and geometry classes so its existing fixtures exercise those exact primitives.

The production path is wired into `VideoNoteRecorder` through an explicit, default-off Experiments switch. Only the High 480 profile enters the GPU preflight; incompatible cameras, settings and long recording fall back to CameraX **before** capture. A successful preflight binds CameraX and renders a timestamped frame with the production mask into an EGL pbuffer, then transfers that lease once to the capture worker. The encoder and visible preview share the renderer but own separate EGL surfaces. The microphone stays closed until a user-authorized take has a fresh camera frame. The first captured frame anchors both the writer cutoff and UI clock. A normal GPU note captures at most 59.5 seconds, leaving 500 ms for MP4 sample tails before the validated 60-second send limit. It is one masked AVC/AAC MP4 without a transcode; the existing long/segmented CameraX path is unchanged.

## Synthetic checks on a clean emulator

Build `:app:assembleDevDebug :app:assembleDevDebugAndroidTest`. Run `com.beykus.beygram.data.media.camera.note.GpuNotePocTest` with AndroidJUnitRunner on the emulator. Cases cover POC clips of 1 and 15 seconds, a 59.5-second synthetic clip encoded by the production writer, decoded AVC mask and AAC tone/silence, PTS and track offsets, an OES producer with crop/rotation/mirror, and recovery after cancellation beyond 15 seconds. The long synthetic case also passes the real 60-second-limited output inspector. These fixtures do not use a physical camera/mic, prove real-world A/V drift, or substitute for live capture/thermal/device testing.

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
