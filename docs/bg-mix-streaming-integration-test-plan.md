# BG Mix streaming integration plan (BG-Media #87)

**Status:** integration plan only. No production API contract or client implementation is approved by this document.

**Reviewed bases:** BeyGram `DEV` `d3f238e78c0552f9346ef86e84b7df90cc064796`; BG-Media `dev` `541d4d129d0df1b906b7e85ac85a8d1e0165dbf7`. BG-Media PR #97 (WAV mock-render P6a) is merged at the latter revision. This plan does not depend on an external service or live Yandex account.

## Current path and integration boundary

1. A Yandex queue row resolves a short-lived audio URL, downloads into the app-private `music-yandex` cache, and exposes progress while fetching. The resolver retries one expired link and returns the completed path (`YandexTrackResolver.kt:83-93, 121-124, 166-195`). Ordinary playback may read the growing copy once a readable prefix exists (`YandexTrackResolver.kt:63-79`; `PlaybackSources.kt:137-152`).
2. `PlaybackEngine` starts the ordinary queue on ExoPlayer, which can stream a growing file; BG Mix handover is offered separately (`PlaybackEngine.kt:1365-1374, 2647-2658`). Handover waits until `bgMixFileFor()` supplies a complete local copy and native staged status reports a loaded deck with duration (`PlaybackEngine.kt:2785-2800`).
3. During an active mix, `startBgMixFeed()` periodically asks for the next downloads, then calls `BgMixQueueDriver.appendReady()` (`PlaybackEngine.kt:2575-2630`). The driver appends only a contiguous, in-order prefix of complete local files; a missing file blocks later rows (`BgMixQueueDriver.kt:220-241`). Eligibility excludes growing sources and requires a ready local path (`BgMixQueueDriver.kt:397-413`).
4. `BgMixPlayer.addTrack()` forwards the local path to JNI; JNI calls `MixSession::addTrack(path)` under its control lock (`BgMixPlayer.kt:128-155`; `bgmix_jni.cpp:300-315`). The present path-based API therefore cannot represent a growing input. This is the point where BG-Media must first define and stabilize the production source/readiness API.

Queue ownership already protects active and staged cache paths (`BgMixQueueDriver.kt:72-91`). Handover increments a generation on cancellation and checks the same Exo occurrence and queue before commit (`PlaybackEngine.kt:2647-2677, 2767-2804`); a normal crossfade overlap defers BG Mix handover (`PlaybackEngine.kt:2870-2884`). These are useful client-side precedents, not proof that asynchronous native stream callbacks are safe.

## Proposed client contract (after BG-Media API approval)

- Keep streaming behind a **separate experiment switch, default off**, scoped only to BG Mix source selection. Do not reuse or silently change the existing BG Mix enablement setting. Add the switch only after the native API, ownership/lifetime rules, supported formats, seek semantics, and readiness/error states are documented and reviewed.
- Bind every source request and callback to `(queueGeneration, occurrenceId, sourceId)`. Increment/invalidate on skip, seek that replaces the source, queue replacement, stop, account/session change, and fallback. Ignore stale callbacks; cancel/release only that generation's source. Retain source/cache ownership until native confirms it no longer reads it.
- Define readiness distinctly: `Pending` (more data/analysis needed), `Ready` (required decoder/DSP window and transition prerequisites are present), and terminal `Failed(reason)`. A local PCM window alone must not mean the whole track or mix plan is ready.
- On a terminal error or readiness deadline, fall back **once per occurrence** to the existing complete-file BG Mix path when available; otherwise keep/restore the ordinary ExoPlayer path. Before switching, silence/release the experimental output and preserve position. A late `Ready` from the invalidated generation must never start audio or trigger a second fallback.
- Keep ordinary ExoPlayer and `TrackCrossfader` behavior out of the experiment. Do not route chat, private, speech, unsupported formats, or non-BG-Mix queues through the new source.

## Test and A/B plan

Use deterministic, checked-in/generated local fixtures and a fake growing-file source. No Yandex login, URL, network request, or production API is needed. Compare current full-file BG Mix with the experimental source using identical files, device/build, queue order, sample rate, and cold/warm cache condition; randomize run order and report sample count, device, build SHA, fixture sizes, and median/P50/P95. Do not claim a real-network result from the fake source.

| Case | Required observation |
| --- | --- |
| WAV prefix arrives in chunks; short and long files | First audible frame and deck `Ready` occur only after all declared prerequisites; output matches the full-file reference over covered ranges. |
| Seek while source is pending; skip before ready; replace queue during decode | Old generation is cancelled/released; stale completion cannot change queue, position, or output. New occurrence is the only audible one. |
| Missing/late bytes, truncation, decoder error, unsupported codec, timeout | One fallback at most per occurrence; no overlapping/double audio; Exo path remains usable. |
| Next-track preparation and transition | Queue order, BPM/metadata, seek position, and transition result match the full-file path within existing tolerances. No deck is advertised ready prematurely. |
| Ordinary Exo and Crossfade control | With switch off, and for non-BG-Mix playback, existing Exo streaming and `TrackCrossfader` tests/results are unchanged. |

Record per arm: selection-to-first-audible P50/P95; time-to-successor-ready P50/P95; underruns and zero/short render blocks per playback minute; peak resident PCM/cache bytes and total fixture bytes read; fallback count/reason; stale callbacks accepted (must be zero). Include cold and warm cache runs. P6a's 31.2–31.8 μs host mock observation is only append/publish/read time, not playback latency or deck readiness (`BG_MIX_0_4_STREAMING_MOCK_RENDER_P6A.md`, BG-Media dev at reviewed SHA).

## Gates and rollback

Do not enable an A/B until the production API contract and format/seek support are merged, native lifetime and callback-thread rules are documented, and Android integration tests can exercise a deterministic fake source. Keep default off through validation. Accept only if transition/reference checks pass, stale callback count is zero, no Exo/Crossfade regression appears, underruns do not regress against the matched baseline, memory stays within the agreed bounded budget, and at least one target metric (first audible or successor-ready P95, or peak PCM bytes) improves reproducibly. Agree numerical non-inferiority margins and device matrix before collecting results; this plan does not invent a threshold.

Immediately disable the experiment and use the full-file path on any stale-generation output, duplicate audio/fallback, queue or seek mismatch, transition-quality regression, unbounded cache growth, or reproducible underrun regression. Keep the legacy path until rollback is verified on the same fixture matrix.

## Upstream status / blocker

At BG-Media `dev` `541d4d129d0df1b906b7e85ac85a8d1e0165dbf7`, merged #97 is explicitly a test-only canonical-WAV growing-file → `PcmWindowCache` → coverage proof → mock consumer; its report says it is not connected to production playback, DSP, JNI, Android, or a real audio callback, and does not prove callback scheduling, underruns, or transition quality (`docs/BG_MIX_0_4_STREAMING_MOCK_RENDER_P6A.md`). Thus this client plan can specify tests and boundaries, but cannot name/call a production streaming API or claim end-to-end streaming readiness yet. The separate FLAC work is not in this reviewed `dev` snapshot; incorporate its eventual merged contract/format coverage before enabling experiments.
