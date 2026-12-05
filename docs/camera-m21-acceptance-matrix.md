# Ordinary attachment camera: M21 verification matrix

This checklist supports Android acceptance for [#1513](https://github.com/Beykus-Y/BeyGram/issues/1513) and [#1361](https://github.com/Beykus-Y/BeyGram/issues/1361). It does not authorize changing the capture pipeline or testing on a physical device as part of this documentation-only slice.

## Record the test environment

Before testing, record the exact app commit and build variant, device model, Android version/API, display size/density, selected BeyGram style and theme, font scale, locale, and permission state. Record camera identifiers only as the neutral CameraX entries the app exposes; do not label them as physical lenses without verified focal-length/capability evidence. Use synthetic/private-free chat content and do not send a capture.

For every run, keep the expected and observed result, pass/fail, a short screen recording of the transition where relevant, and a redacted `BGCamera` log excerpt. Do not include account, chat, or captured-scene personal data in shared artifacts.

## Device acceptance matrix

| Area | Action | Record | Pass condition |
|---|---|---|---|
| Open/close | Open the camera from the ordinary chat attachment flow, close it, and reopen it. Repeat after switching photo/video once. | First-frame time, whether preview stays black, selected mode, `attachment_first_frame_ms` where available. | A usable preview and shutter recover on each open; no stale error or disabled state remains. |
| Photo/video transition | Switch Photo → Video → Photo at a steady cadence, then repeat with one quick reversal. | Screen recording around each transition and `attachment_first_frame_ms`/preview timeout logs. | Preview returns, controls match the selected mode, and no controls from the old mode remain. Note any black interval; do not interpret its screen duration as CameraX bind or TTFF without a correlated log. |
| Front/back | Switch front/back in Photo, then Video while not recording. Verify the currently bound camera selector and preview orientation. | Camera choice/readout, actual front/back image orientation, flash availability. | Selected facing and preview agree; unsupported flash is unavailable; no old facing is shown after a failed bind/retry. |
| Available camera choices | Open quick settings on each facing. Select each CameraX camera entry that is exposed, then switch away and back. | Number of entries, selected entry, switch outcome and logs. | Only available entries are selectable. Labels remain neutral (for example, Camera 1/Camera 2); the UI does not imply optical focal length. |
| Zoom capability | At each bound camera, exercise preset stops and pinch at minimum, 1×, and maximum; verify behavior after switching camera and mode. | `ZoomState.minZoomRatio`/`maxZoomRatio` and selected stop when available. | Requests remain in the bound camera's reported range; displayed stops match that camera; a duplicated 1× readout does not appear. |
| Photo modes | Open the mode choices and try Standard, Detail, Instant only when offered, and any OEM extension mode actually exposed. Repeat with flash on where supported. | Offered modes, ZSL and extension availability, selected mode after rebind. | Unsupported modes are absent; failed optional mode binding falls back to the safe SDR/Standard path with a clear message; cancellation does not trigger fallback. |
| Video profiles | Open video settings and inspect Auto/Compact and each quality the camera advertises. Start and stop a short local capture only if the test build supports a private sandbox destination; do not send it. | Advertised quality, bound profile, output dimensions if measurable, selected duration. | The UI does not promise unsupported quality/FPS. Full-HD/HD are offered only from `Recorder.getVideoCapabilities`; Compact remains the conservative fallback and uses the actual resolved output for reporting. |
| Lifecycle recovery | Background the app briefly and resume. If the preview reports an error naturally, use Retry once. Do not induce failures by revoking permissions mid-capture. | Preview state, selected mode/facing, repeated startup/bind attempts and error text. | Resume/retry reaches a live preview or a stable actionable error; stale callbacks from the earlier binding do not replace the latest state. |
| Insets/accessibility | Check portrait layout with system bars and gesture navigation, then TalkBack and larger font scale. | Control bounds, visible labels, focus order, whether shutter/settings can be reached. | Controls remain reachable and readable with no unsafe overlap; selected mode and camera choices have meaningful semantics. |
| Style matrix | Repeat open, quick-settings, mode switch and retry/error states in Default, Material 2, Material 3, Liquid Glass, and Signature, in light/dark where each supports them. | Screenshots with the same synthetic scene and viewport; style/theme identifiers. | Camera uses the active style's existing design tokens; contrast remains clear against bright, dark, and busy previews. |

## Existing automated coverage at the reviewed DEV

Reviewed at `28883f52b2084c97d7e0f2abc5aa5d3df01d5ad4`:

- `CameraProviderStartupTest`: startup coalescing, failed provider retry, duplicate/stale callback rejection, and close during retry.
- `CameraSessionOwnerTest` and `CameraCoreRegressionTest`: owned binding cleanup, bind failure cleanup, known unsupported vs unknown session support, and candidate selection.
- `CameraPreviewWatchdogTest` and `CameraPreviewTransitionScreenshotTest`: timeout deadline/cancel behavior and retry affordance visibility.
- `CameraPhotoOutputPolicyTest`: Ultra HDR gating, SDR fallback on rejected bind, and cancellation propagation.
- `CameraVideoStabilizationPolicyTest`: supported/unknown query handling and bind/candidate fallback to unstabilized; cancellation and non-camera errors propagate.
- `CameraCapturePolicyTest`, `CameraChoiceSemanticsTest`, and `CameraZoomScreenshotTest`: zoom range/readout behavior and neutral available-camera naming.
- `CameraX162CompatibilityTest` is an Android instrumentation smoke test for CameraX configuration construction; it is not proof of M21 runtime behavior or real camera support.

No reproducible controller-state regression was established in this review. The targeted local test command was attempted, but Gradle 9.4.1 could not be downloaded in this environment (`UnknownHostException: services.gradle.org`); do not treat this as a test pass. The prior #1597 Android release run [47532416427](https://github.com/Beykus-Y/BeyGram/actions/runs/47532416427) passed on tested merge head `76f5f49297048d0e770288d0d2f85a0f3d316ff8` against DEV `094c73f15fb689c4c55a080a365c51d6ff53536a`; it validates that preceding camera naming change, not this documentation-only branch.

## Next open camera UX item

The still-open #1513 accepts the UX follow-up. In #1361's owner comment [7356111174](https://github.com/Beykus-Y/BeyGram/issues/1361#issuecomment-7356111174), a screen recording was reported to show a black preview for roughly 0.61–0.64 s when switching Photo/Video, about 0.95–0.99 s when choosing another camera entry, and about 0.70 s when selecting Detail. The recording build was not identified, and those values were estimated from dark pixels rather than CameraX binding timestamps. Treat this as the next M21 repro target, not as a confirmed controller regression. Capture a fresh trace and first-frame log before proposing a pipeline change.

The Android UI surface has already had the neutral camera-choice naming slice (#1597). GPU circle capture remains experimental/default-off under #1361; this matrix does not include it.
