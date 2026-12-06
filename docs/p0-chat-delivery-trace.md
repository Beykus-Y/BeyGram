# Chat P0 delivery and scroll trace

This development-only trace separates the app-visible stages for issue #1634. It is available in a debug build on Android 10/API 29 or later, and emits only while a Perfetto/Android Studio System Trace session is active. No message text, chat/account/message identifiers, attachments, or network payloads are added to the trace.

## Capture

1. Build/install the DEV debug variant with the normal non-destructive `adb install -r` flow. Do not run device-test or clean-install tasks on the user's account.
2. In Android Studio, start **Profiler → System Trace** before opening the reported chat. Include app trace/atrace events and the `sched`, `freq`, `idle`, `am`, `wm`, `gfx`, `view`, and `input` tracks.
3. Reproduce the owner-reported delayed message and scroll scenario during one short capture. Include: opening the chat, an incoming message and an outgoing message if applicable, scrolling upward into older history, loading older history, then receiving a new message while at the bottom and while above the bottom. Record the build SHA and device/API separately from the trace.
4. Stop the trace and inspect these app tracks alongside main-thread scheduling and frame timing:
   - `Chat P0 <direction> TDLib-to-history`: from the repository's TDLib update handler to the synchronous history-store publication. This **starts after TDLib has delivered the update to the app**; it does not measure peer/network delivery time.
   - `Chat P0 <direction> TDLib-to-row-compose`: starts at the same update and ends after the message bubble first composes with the updated state. Its duration includes the preceding span; subtract the update-to-history duration to estimate post-publication Compose delay. Compose may precompose a nearby lazy row, so this is not a measured first-pixel/frame timestamp.
   - `Chat P0 first visible item index` and `Chat P0 first visible item offset px`: sampled while the reverse-layout list scroll position changes. Index 0 is the newest edge.
   - `Chat P0 anchor <decision>` plus target index/offset counters: records whether the opening anchor was restored, skipped, waiting on history, or the newest-arrival policy chose follow/stay.
5. Keep the trace local and share only a redacted capture. App marker names contain no IDs, but Perfetto can still contain unrelated system/app activity.

The update-to-row trace is bounded to 128 pending messages. A state update intentionally deferred because a jump window does not include newer messages closes both spans rather than reporting a row delay. The trace is observational only: it does not change delivery, history, scroll, or follow behavior.

## Scope of the current evidence

The issue report identifies DEV `a5f4cfa` and build run `47680531262`, but has no exact device model, message direction, reproduction steps, latency, or trace. Existing JVM tests cover `MessageHistoryStore`, timeline ordering, and scroll-anchor/follow policy; they do not reproduce a real TDLib delivery delay or physical scroll defect. This trace supplies the missing stage timings. A same-device, same-scenario comparison against the previous release and a physical long-history/new-message scroll pass are still required before assigning a root cause or closing #1634.
