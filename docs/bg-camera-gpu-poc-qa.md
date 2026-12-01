# BG Camera 2.0 isolated camera and microphone prototype

The prototype runs in Android instrumentation. Ordinary Dev/Prod builds keep their application IDs. There is no entry point from the chat or Experiments.

## Synthetic checks on a clean emulator

Build `:app:assembleDevDebug :app:assembleDevDebugAndroidTest`. Run `com.beykus.beygram.data.media.camera.note.GpuNotePocTest` with AndroidJUnitRunner on the emulator. Cases cover 1, 15 and 59.5 seconds, decoded AVC mask and AAC tone/silence, PTS and track offsets, an OES producer with crop/rotation/mirror, and a fresh take after cancellation or writer failure. The OES fixture uses a Canvas producer with known colors, so it tests the texture pipeline independently of sensor metadata.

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
