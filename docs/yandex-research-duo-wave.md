# Research: Моя волна на двоих (#1290)

**Status:** Product availability confirmed by Yandex; implementation remains blocked because the public evidence checked does not expose a verifiable API contract. No live check was performed.

## Sources Checked
- Yandex, [“Яндекс Музыка разработала технологию совместных рекомендаций и запустила «Мою волну на двоих»”](https://www.yandex.ru/company/news/22-07-2026-03), 2026-07-22 (official product announcement)
- `SpolzerMod/yamusic-rs` (`src/api.rs`, `src/landing.rs`; public client implementation)
- `#1287` comments (including `CriDos/yamusic-repo` build 24026501 & `tune-native` cross-check)
- BeyGram `DEV` Yandex implementation: `YandexApi.waveStart`, `waveNext`, `waveFeedback` and `YandexWave.startBody`

## Findings
1. **Newly confirmed product availability and behavior (product-level evidence only):** Yandex says the feature combines recommendations based on two listeners' tastes, creates the shared wave by sending an invitation link from Collection, adds the shared wave to both users' collections after the invite is accepted, lets each listener play on their own device and at their own pace, and allows each to rename it. Yandex also states availability to Yandex Plus subscribers in mobile, desktop, and web clients. This is explicitly a shared recommendation stream, **not synchronized playback**. The announcement does not specify API routes, payloads, response schemas, invite expiry/revocation, membership/leave behavior, authorization rules, or Rotor session/feedback wiring.
2. **Public client evidence remains insufficient for an implementation contract:** `yamusic-rs` (`api.rs`, `landing.rs`) has no duo-wave create/invite/accept/leave flow. Its `waveForTwo` occurrence in a `/wheel/new` `PROMO_LINK` (cross-checked in `#1287`, comment 7319143840) is navigation metadata, not a session-creation contract.
3. **Current BeyGram implementation is ordinary Rotor only:** `YandexApi.waveStart` posts seed-based sessions to `/rotor/session/new`; `waveNext` and `waveFeedback` use the session `tracks` and `feedback` routes. The current provider/UI contains no duo membership or invitation flow. The generic Rotor routes and `includeWaveModel` behavior do not establish how a shared wave is represented or authorized.
4. **Missing verified contracts**:
   - Endpoint(s) and request/response schemas for creating a duo wave, generating/revoking invite links, accepting an invitation, listing active duo waves, renaming/leaving/deleting, and sending duo-specific Rotor feedback are **not confirmed** across public sources.
   - Privacy/consent and server-side access-control rules for sharing taste profiles between two accounts cannot be guessed.

## Next Step (Unblock Criteria)
- Obtain an official or otherwise public API specification/source that documents the invitation and membership lifecycle and the request/response contract for launching and sending feedback to the shared recommendation stream. Needed facts are the documented create/invite, accept, list/read, rename, leave/revoke/expiry, authorization/consent, Rotor start/next/feedback behavior, and the relevant error shapes. Until then, do not infer duo support from `waveForTwo` or ordinary Rotor seeds, and do not build stubs.
- No account, token, or private traffic was used. Do not capture private client traffic or run live experiments under this task's current restrictions. If the owner later chooses a live experiment, first obtain a separate explicit authorization naming two dedicated test accounts and confirming both participants' consent and the exact allowed actions; otherwise continue only from public sources.
- Keep work limited to Yandex provider/UI and fixtures once the API contract is established. Do not connect this to `BG Wave` or touch playback/queue/audio components.
