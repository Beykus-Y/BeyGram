# Liquid Glass: what a draw pass can tell us (#1120)

This is a **source baseline, not a performance result**, on DEV `8b96c945bba66b1c565d7e3c0b51b426594f452e`.
No layer event counts, RenderThread timings, or device traces were collected. For
the design and ordinary frame-time checks, see [Liquid Glass](liquid-glass.md);
for the wider V2 audit, see [Liquid Glass V2](liquid-glass-v2-audit.md).

## Separate recording, drawing, and applying a render effect

| Operation | What the source establishes |
| --- | --- |
| Backdrop — [`GlassSurface.kt:93–117`](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/GlassSurface.kt#L93-L117) | A draw that reaches `glassBackdropSource` with a layer calls `layer.record` once. There is no content-equality or frame-ID deduplication at that call site. A null layer draws the content directly. The `recording` guard prevents recursive sampling. |
| Balanced frost — [`GlassSurface.kt:217–248`](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/GlassSurface.kt#L217-L248) | A panel draw reaching the frost branch calls `frostLayer.record` once **only** when the backdrop layer exists, has content, and is not being recorded. It uses 1/8 width and height, rounded down with a one-pixel minimum. The unconditional `rememberGraphicsLayer` earlier in the panel is not a recording. |
| High sampling and V2 lens — [`GlassSurface.kt:250–284,323–327`](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/GlassSurface.kt#L250-L284) | `drawLayer(source)` draws an existing recording. Both Boxes can sample the same source while `0 < lensMix < 1` and an effect exists, subject to the same valid-backdrop guard. These are separate draw callbacks, **not additional calls to `GraphicsLayer.record`**. The lens modifier applies a render effect; the source does not establish a renderer-internal pass count or cost. |

[Backdrop gating](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/GlassSurface.kt#L451-L455) excludes Lite and
non-glass styles from this recording path; it says nothing about the total
cost of those styles. Balanced is not exclusive to old Android. An explicit
High request without backdrop blur resolves to Balanced
([quality selection](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/GlassCapabilities.kt#L23-L37)). The chat list
and open chat attach their backdrop sources separately
([list](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/screens/chats/ChatsScreen.kt#L1142),
[chat](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/screens/chat/ChatScreen.kt#L1763)). None of this establishes
one draw per display frame, nor that hidden surfaces release their layers.

## What the existing diagnostics do not measure

[`LiquidGlassMetrics.Snapshot`](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/LiquidGlassMetrics.kt#L12-L49)
contains shader creations, compile failures, lens-effect builds and
`fallbackFrames`. Despite the last name, the increment occurs in
`sampleDraw` when `lensWanted && !lensActive`
([call site](https://github.com/Beykus-Y/BeyGram/blob/8b96c945bba66b1c565d7e3c0b51b426594f452e/app/src/main/java/com/beykus/beygram/ui/design/GlassSurface.kt#L257-L270)); it is not deduplicated
per presented frame and can precede the missing-backdrop fallback. There is
no counter for either explicit recording, and a snapshot alone cannot
measure recording duration. `dumpsys gfxinfo`, screenshot fixtures, and
frame timing likewise do not provide BeyGram's operation counts.

## Device follow-up, if the measurements are needed

1. Use a disposable test account or synthetic local data. Record device
   model, API level, refresh rate, APK version and SHA, requested/effective
   glass quality, and lens preset. Compare like-for-like on the same hardware
   and build conditions; keep API 29/30, API 31+, and V2 runs separate.
2. On the chat list and open chat, capture idle, repeated flings, and opening
   the chat or switching tabs. Use at least five runs per scenario. With
   Perfetto, inspect the app UI and RenderThread slices actually present.
   [FrameTimeline requires Android 12 / API 31+](https://perfetto.dev/docs/data-sources/frametimeline); for API 29–30,
   report available slices or app frame stats separately, not FrameTimeline
   jank types. Missing markers mean unavailable data, not zero work.
3. If per-frame recording counts are required, first show that the trace
   exposes **both exact call sites** and that events can be matched to app
   frames. Otherwise report counts as unavailable and scope a separate
   diagnostic task. Do not equate render-thread slices, lens fallback
   callbacks, or screenshot passes with record events.

**Issue #1120 remains open.** Whether the Balanced path causes material
overhead on API 29/30, and whether hidden surfaces retain layers long enough
to matter, are both undetermined. This baseline does not justify changing
sampling, releasing layers, or claiming faster rendering.
