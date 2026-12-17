# BG Vox stream bridge (internal Android API)

`BgVoxStream.open(sampleRate)` is a no-load, bit-exact bypass. The bridge
only accepts 10 ms mono PCM16 at 16/48 kHz. A future caller can explicitly
request `CalibratedDenoise`, then check `activeMode` and `latencyMs` before
starting its pipeline. An APK with no BG Media or an older stream ABI keeps
bypass and zero delay. There is no flag or new capture behavior.

Use the session with `use` or close it on the owning capture lifecycle.
Calls are serialized; buffers are the caller's responsibility. The Android
JNI copies one small frame, so it does not pin Java buffers during DSP. It
does not create threads or retain microphone audio outside one native session.
Native capability and processing are separate from mic permission.

Only provide noise calibration using known non-speech background from the
current route, at least ten consecutive 10 ms frames. Do not feed leading
speech as noise. For the native mode discard the initial 10 ms padding, flush
one zero frame at a normal recording end, and account for output delay in
timestamps. On a capture gap or route change call `reset()` and discard
the interrupted stream's pending tail and profile.

The BG Media gitlink and CMake fallback pin both refer to
`70c994a6f5d4c33e0b496e47150ce3758ec20425` (BG Vox #131, not AEC).
The existing CMake target links the stream bridge when that API is present;
regular stub APKs are still allowed. Signing, release rules, microphone
permissions, voice commands, dictation, voice messages and circles are unchanged.

`BgVoxStreamTest` verifies JVM fallback and close behavior. Run
`BgVoxStreamInstrumentedTest` on an Android APK built with BG Media; set the
instrumentation argument `bgVoxRequireNative=true` to fail on a native/stub
mismatch instead of treating fallback as success. The test only generates
synthetic arrays and does not request microphone access.
