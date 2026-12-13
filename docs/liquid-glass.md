# Liquid Glass: materiality spec (#630)

Liquid Glass is one material used across the chrome of the app, not an effect glued to the bottom dock. This page says
which surfaces are glass, how the material is built, how it degrades and how it must be measured. The architecture and
the crash guard live in [design-system-v2.md](design-system-v2.md#liquid-glass).

## What is glass and what stays opaque

| Surface | Material | Why |
| --- | --- | --- |
| Floating navigation dock | glass, samples the screen content | overlay above scrolling content; the chat list runs under it (padded by `NavigationDockGeometry.contentInset`), other tabs end above it; the system navigation inset is air below the capsule, not height inside it |
| Pinned (full-width) navigation | glass tint, specular wash, top hairline; no sample | nothing but the window is behind it, so a blur would be fake |
| Chat list top chrome (title, search, folders) | glass, samples its own chat list | the list scrolls under it |
| Search field inside glass chrome | inner glass (lighter fill on the pane) | one layer of glass, not a second pane |
| Chat header and composer | one glass pane each (header stack on top, composer stack below), sampling the chat's own wallpaper and bubbles | the message list and wallpaper run under both panes; the screen records its own backdrop (`ChatChromeHost`, `underChatChrome`), and the panes stay outside the recorded subtree |
| Message bubbles, message text, photos, video | opaque | readability wins over decoration |
| Chat rows, long lists | opaque | dense text, scrolled constantly; rows are painted with the screen colour for swipe actions, which is also the background around them, so the list is one surface |
| Settings group cards, attachment tiles | subtle glass tint (0.55 fill) and one thin outer stroke, no highlight | a gloss inside a list card reads as plastic |
| Attachment menu | dense glass sheet (0.94 fill, lit top edge, highlight) | the messages behind the menu must not be readable through it |
| Other sheets and dialogs | opaque Material surfaces | modal content needs full contrast |
| Screen background (chat list, settings) | plain screen colour, no accent glows | the accent marks selection, states and actions; a coloured wash behind the stories ended in a hard edge at the opaque rows |

## How the material is built

One pane of glass is, from back to front:

1. **Sample** (High: real blur; Balanced: frosting without a render effect, the content redrawn at 1/8 size and stretched back): the content behind the pane, recorded by `glassBackdropSource` and blurred by a real
   `RenderEffect` (Android 12+) with a 1.35 saturation lift, so colours behind the pane stay alive. The sample is drawn over an opaque base (`backdropBase` of `GlassPanel`, the screen
   colour on the chat list and the dock), so a list without its own background never shows sharp content through the
   pane. A frame without a finished sample draws a dense mask instead, so the light tint of real glass never shows sharp
   text through the pane.
2. **Tint**: the surface colour at the style's `tintAlpha` over a sample (0.48 at High, 0.76 at Balanced), at least 0.93 without one.
3. **Outline**: one 1dp stroke around a floating pane or a list card, low contrast: the caller's edge colour at
   `outlineTopAlpha` 0.18 at the top, fading to `outlineBottomAlpha` 0.04 at the bottom. It is the only border of
   that layer. Rows and content inside never add a stroke of their own; fill, light and depth carry them.
4. **Specular highlight**: a white wash across the top 60% (`Modifier.glassHighlight`).
5. **Depth**: a small lift (5dp High, 4dp Balanced, 2dp Lite). Heavy shadow plus a full rim read as a plastic tray.

Full-width chrome (pinned bar, chat list header) uses the same layers with square window edges and a single hairline on
the edge that meets the content.

## Backdrop sampling rules

* A backdrop source records **only content**, never a subtree that contains a `GlassPanel` sampling the same backdrop.
  Self-reference is a native `SIGSEGV` in RenderThread (#623). `GlassBackdrop.recording` is the second guard.
* A screen whose chrome samples its own list provides its **own** `GlassBackdrop` that records the list only. Nesting
  that inside the window-level source is safe: the outer layer records the already drawn chrome, it never samples it.
* Nothing is recorded unless the panel samples it: `DesignSystem.recordsGlassBackdrop` is true for High on Android 12+
  and for Balanced on any Android (the cheap 1/8 frosting). Lite, other styles and High below Android 12 never pay for a
  record pass. The frame cost of Balanced on a weak device is still to be measured.
* The chat is the user's own screen, so its header and composer sample the chat's wallpaper and messages like the chat list does. Bars inside the panes (selection, message actions, search, pinned preview, now playing, reply strip) draw no fill of their own (`chatChromeBackground`), so the header stays glass while searching, selecting or acting on a message.

## Quality levels

| Level | Sample + blur | Tint | Rim | Highlight | Shadow |
| --- | --- | --- | --- | --- | --- |
| High | 30dp + saturation 1.35, Android 12+ | 0.48 | 0.50 | 0.14 | 5dp |
| Balanced | frosted 1/8 | 0.76 | 0.55 | 0.18 | 4dp |
| Lite | no | 0.96 | 0.40 | 0.08 | 2dp |

`Auto` picks Balanced without render effects, Lite under reduced transparency (animations off), Balanced in battery
saver or on a low-RAM device, otherwise High. An explicit High on Android below 12 is drawn as Balanced
(`effectiveGlassQuality`) and the settings row says so; the saved choice is kept. Palette, AMOLED, wallpaper, text size,
reduced transparency and motion settings are never overridden by the material.

## Measuring on a device

Compare each level against Default on the same build, same account, same chat list:

1. `adb shell dumpsys gfxinfo com.beykus.beygram reset`, then scroll the chat list for 20 s with a fling every second.
2. `adb shell dumpsys gfxinfo com.beykus.beygram` — record janky frames %, 50/90/99th percentile frame time.
3. Repeat with overscroll at the top and bottom of the list, and with a tab switch every 2 s.
4. Memory: `adb shell dumpsys meminfo com.beykus.beygram` after the run (Graphics and GL lines).
5. Energy: `adb shell dumpsys batterystats --reset`, 5 minutes of scrolling, then `dumpsys batterystats` for the app.

Target devices: Samsung M21 (or a comparable weak GPU), one Android 12+ flagship, API 29/30 for the fallback. Check
High really blurs (text behind the dock is unreadable but coloured), then Balanced/Lite/Auto, dark/light/AMOLED and
3-button/gesture navigation. Cold start, typing, navigation and scrolling must not crash (#623).

`dumpsys gfxinfo` gives a frame total, not the number of `GraphicsLayer` records behind it. Which layer is written on
which draw pass, what a JVM test can and cannot count, and the trace protocol for Issue #1120 are in
[liquid-glass-record-counts-1120.md](liquid-glass-record-counts-1120.md).

## Liquid Glass V2 (experimental, #1120, #1125)

- Off by default (`AppearanceConfig.liquidGlassV2`), API 33+, only the High level, and only the floating `GlassEdge.Rim` panels plus the full-width top headers that opt in with `lensOnFreeEdge` (Issue #1173): the chat list header and the chat's top header. Everything else keeps the plain blur, which is also the fallback when the shader does not compile or a panel has no size yet. The rules are in `GlassLensRules.kt` (`glassLensWanted`, `freeEdgeSides`).
- Free-edge headers (#1173): the window-edge sides (left, right, and the top for a top header) are passed to the shader as the `openSides` uniform. An open side is pushed 4096 px outside the panel, so its bevel is off screen; only the side that meets the content (the bottom of a top header) bends light. With all sides closed (every Rim panel) the distance field is the panel itself, as before. The attached composer bends light along its top edge. Calls, Contacts and Settings opt in on API 33+ in High when V2 is enabled.
- The attached composer uses one shared plane and the chat list backdrop. Its children have static tonal fills. The floating composer keeps its field lens and uses the existing glass-card treatment for the round attachment and recording controls. Popovers are separate windows with static material and no inherited backdrop. Settings rows share the existing group cards. Message bubbles remain plain while their readability and GPU cost are evaluated.
- Tab headers capture only the scrolling body, whose composition cannot access the header backdrop. The header is a sibling of that recording. The dock captures the tab viewport as before. The body never reads either recording, so the dependency stays acyclic (#623). Balanced, Lite and older API levels keep the existing stacked layout without the tab header recording.
- Free-edge headers change height while the list scrolls (collapse). A shrinking header keeps the last settled lens and rebuilds it when the size settles, so a plain-blur frame does not flicker in between. A growing header drops the lens at once, as Rim panels do: a stale lens there would show the newly exposed bottom band with a shifted background. Rim panels always drop the lens at once on a size change.
- Free-edge headers cost one shader each, the same as a Rim panel. The metrics (`LiquidGlassMetrics`) count them as shaders and lens effects; check the count on a device before adding more lens headers.
- `LiquidGlassGeometry.kt`: corner radii come from the outline the panel is clipped to (per corner for rounded rectangles, half the shorter side for circles and pills); the band is capped at a third of the shorter side (`maxThicknessFraction`).
- `LiquidGlassLens.kt`: the shader models a circular bevel with Snell refraction (index 1.5) over the blurred sample. Light surfaces get a soft shade, dark ones a highlight. The constants (`LensEdgeThickness`, `LensStrength`) are unverified on a device.
- A shader is created only for panels that sample the backdrop. Only the compile check is cached per process; each panel still has its own RuntimeShader, because its size and radii are its own uniforms.
- While a panel's size is animating, it draws the plain blur. The lens drops out at once on a size change and cross-fades in over 240 ms (`crossfadeMillis`) after the size settles. Observed on a device (reviewer note): the blur jumps from about 6 dp to 30 dp when the lens drops out; to check on a device.
- `LiquidGlassMetrics.kt`: counts shaders, compile failures, lens effects and fallback frames (frames where a lens panel drew the plain blur). Compile failures are logged under the tag `LiquidGlassV2`.
- The switch is kept by user presets and by the unsaved draft (draft version 5).
- Not done: merging neighbouring glass panels into one shape (judged too costly for the engine at this stage).
- Not verified on a device: the look over text, photos and avatars, light and dark themes, animation of size changes, and frame cost. These need a manual check on API 33+ hardware.

### Liquid Glass V2: tuning (LensTuning, values are starting points, not measured)

- `thicknessDp` 22 dp, capped at `maxThicknessFraction` 1/3 of the panel's shorter side (a 64 dp dock gets about 21 dp of lens).
- `strength` 0.9 and `refractionIndex` 1.5: how far the refracted ray travels inside the bevel.
- `blurScale` 0.2: the lens reads the sharp layer, then the output is blurred at a fifth of the style's blur.
- `tintScale` 0.87: the tint is lightened only while the lens is on screen, for legibility of dock labels.
- `crossfadeMillis` 240: the lens fades in once a settled size is known. It drops out at once when the size changes, so it never draws at a stale size.
- Presets in `LensTuningPresets` (the values differ from the defaults only where listed):
  - `Default` (Standard): the values above.
  - `Clear`: `blurScale` 0.1 and `tintScale` 0.6, the least blur on the lens path and the lightest tint.
  - `Bold`: `thicknessDp` 28, `maxThicknessFraction` 0.4, `strength` 1.2, `blurScale` 0.25 and `tintScale` 0.8, a wider band with a stronger bend.
- The user picks one under «Оформление ▸ Liquid Glass» next to the V2 switch (API 33+, quality High or Auto). The choice is stored as `LiquidGlassLensPreset` (`liquid_glass_lens_preset`), kept in user presets and in drafts (draft version 6; older drafts restore as Standard). `DesignPresets.liquidGlassDesign` maps it through `LensTuningPresets.forPreset`.
- Not verified on a device: legibility of labels over the lens, frame cost, and how the switch looks at the end of a size change.
