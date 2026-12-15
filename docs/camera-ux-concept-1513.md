# BG Camera UX concept for #1513

Status: design proposal for review before implementation. Scope: the ordinary Android attachment camera only. No camera binding, capture policy, import, video-note path, or GPU experiment changes are proposed here.

## Design goal

Make the live viewfinder feel like the center of a BeyGram conversation, with one calm, stable control area at the bottom. The viewfinder remains full bleed. Shutter, Photo/Video, zoom and camera switch stay immediately reachable; secondary controls appear only when requested. The same screen structure adapts through BeyGram's existing design system for Default, Material 2, Material 3, Liquid Glass and Signature.

Use color only to communicate selection, recording, or error. Keep labels quiet and short; controls are icons with accessible names, with text shown when it disambiguates a value. Avoid rows of unrelated chips, repeated status text, large opaque white blocks and camera jargon.

## Reference review

The comparison is about interaction hierarchy, not copied assets or implementation:

| Reference | Useful pattern | BeyGram decision |
|---|---|---|
| Telegram attachment camera and video messages | Camera is entered from the conversation's attachment flow; capture is a fast message action. Telegram documents its in-app camera in the attachment menu and its video-message hold-to-record interaction. | Preserve BeyGram's attachment entry, photo handoff to editor, video import, and message context. Do not bring video-note hold/lock semantics into this ordinary camera. |
| iPhone Camera | Photo/Video are visible at the capture surface; shutter is centered; camera switch and zoom remain close to the thumb; less-used controls live behind a controls affordance. | Keep mode, shutter, zoom and camera switch immediately visible. Keep secondary choices behind one settings affordance. |
| Pixel Camera | Shutter and mode remain primary; zoom supports pinch and a compact bottom control; advanced options are reached through a settings surface. | Preserve pinch and accessible zoom actions, show only verified zoom stops, and avoid putting every capture option on the preview. |

The platform references document mode switching and capture controls in the [Apple iPhone Camera guide](https://support.apple.com/guide/iphone/camera-basics-iph263472f78/26/ios/26), [Google Pixel Camera photo guide](https://support.google.com/pixelcamera/answer/2840311?hl=en), and [Telegram attachment camera announcement](https://telegram.org/blog/downloads-attachments-streaming). Telegram's [video message guide](https://telegram.org/blog/video-messages-and-telescope) describes its separate hold-to-record flow.

## Wireframes

Portrait, narrow phone. Bracketed labels describe visual roles, not literal text or new APIs.

### Photo or video, settings closed

```text
┌──────────────────────────────┐
│ [close]                [flash]│  safe-area top controls
│                              │
│                              │
│          LIVE SCENE          │  most of the screen
│     [focus frame + EV rail]  │  EV appears only after tap focus
│                              │
│                              │
│         [1×] [2×]            │  one grouped zoom control; supported stops only
│       [ Photo | Video ]      │  compact selected-mode track
│                              │
│   [camera switch] [SHUTTER]  │  stable bottom action row
│             [settings]       │  secondary controls entry
└──────────────────────────────┘
```

The bottom controls sit on one style-aware surface that softly separates them from arbitrary preview content. No persistent storage-limit sentence, technical profile row, duplicate zoom number, or separate lens-name chips. A verified physical lens may be reflected through the existing zoom selection; otherwise expose neutral accessible lens names only in settings.

### Secondary settings expanded

```text
┌──────────────────────────────┐
│ [close]                [flash]│
│          LIVE SCENE           │
│                              │
│  ┌────────────────────────┐  │  one compact, scrollable settings surface
│  │ Camera settings        │  │  grows upward from the bottom chrome
│  │ Capture   Standard · … │  │  current photo mode / Auto or Compact
│  │ Timer    Off · 3 · 10  │  │  one selected value per setting
│  │ Flash    Auto          │  │  shown only when supported/applicable
│  │ Duration 15s · 1m · …  │  │  video only; includes the same 15/60/600/3600s choices
│  │ Quality  Auto · Compact│  │  video only; reflects selected/fallback profile
│  │ Lens     Back camera   │  │  only when distinct supported choices exist
│  └────────────────────────┘  │
│   [ Photo | Video ]           │
│ [switch]       [SHUTTER]      │  action geometry does not jump
└──────────────────────────────┘
```

Settings stay in their existing state when opened and closed. Unsupported rows are omitted. Values use the existing controller's selected/actual state; profile copy must not promise unsupported resolution or frame rate. Existing limits and fallback remain in force.

### Focus, recording and recovery states

```text
Focus:      tap position → small focus frame; compact vertical EV rail beside it
            (only when exposure is adjustable), with accessible reset.
Recording:  same lower geometry; shutter morphs to Stop, subtle red record state,
            elapsed/limit indicator appears once. Mode/settings are disabled or hidden.
Preview error: existing curtain with a clear Retry action; controls remain stable.
Permission: existing permission request and explanation; no fake preview controls.
Photo busy: progress and Cancel near shutter; no second shutter/status label.
```

Focus/EV placement is clamped between safe insets and the occupied top/bottom chrome. The EV rail disappears on mode change, focus timeout, camera close, or loss of adjustable exposure. Reduced Motion removes travel/morph animation while preserving state changes.

## Style contract

One layout, state model, semantics and interaction implementation. Only a small style adapter resolves surfaces, control shapes, typography, active indication and motion through APIs/tokens already present in `ui/design`, `ui/theme`, `styledShape`, and `ui/motion`.

| Style | Surface and selection treatment |
|---|---|
| Default | Existing Default surface, shape and typography tokens; restrained brand accent marks the selected control. |
| Material 2 | Existing Material 2 surfaces, compact corner treatment and type; selection follows its existing non-pill treatment. |
| Material 3 | Existing tonal surface and selection indicator; use the current Material 3 shape/type scale. |
| Liquid Glass | Existing glass panel/backdrop effect only when this style is selected, with its supported fallback and bounded area. |
| Signature | Existing Signature surface, type and accent/mark language; do not draw Material chips or glass panels over it. |

All styles support their current light/dark palettes, user accent, high-contrast states over white/dark/busy live scenes, and system bars/insets. Text scales and translations must reflow or scroll rather than clip. Touch targets and TalkBack labels remain adequate when visual labels are compact. Avoid sampling camera frames on CPU or introducing work on bind/first-frame paths for decoration.

## Implementation boundary and review sequence

1. Review this concept and the before/after state list.
2. Implement the agreed visual slice in `CameraCaptureScreen` and existing camera UI components, reusing current theme/motion/semantics APIs.
3. Add synthetic viewfinder states for photo/video, panel open/closed, focus/EV, recording, and preview retry. Render all five styles × light/dark at narrow phone size; add font-scale, insets and reduced-motion coverage where the existing screenshot seams support it. Keep committed goldens unchanged until independent visual review.
4. Verify camera/controller unit regressions and the repository's exact Android CI on the final PR head. Do not test on the connected M21. Physical camera switch blackout, focus/EV behavior, capture, import, and thermals remain pending separate-device evidence.

### Existing DEV work preserved

- #1539 already moved secondary controls into a settings panel and exercises that panel across five styles and light/dark. Its screenshots do not include the full production chrome/live viewfinder states.
- #1570 removed the duplicate 1× readout and grouped current zoom behavior.
- #1571 restored Retry on provider initialization failure.

This concept targets the owner's follow-up findings: the current settings surface and controls still read as a set of chips, the focus exposure control is horizontal, and no full camera-state visual matrix exists yet. It does not claim that a black interval is fixed or that physical camera behavior has been measured.
