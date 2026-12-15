# Research: Клипы, подкасты, аудиокниги, концерты, статистика и пользовательские загрузки (#1297)

**Status:** Source-verified against `yamusic-rs`; live check not done.

## Findings

| Content Type | Confirmed in `yamusic-rs` | Observed Contract / Details | Constraints & Blockers |
|---|---|---|---|
| **Подкасты и аудиокниги** | **Partial** (`src/api.rs:96, 121-128, 600, 861-862`) | `Track.type` distinguishes `"music"`, `"podcast-episode"`, `"audiobook"`, `"fairy-tale"`. Album `type` distinguishes `"podcast"`, `"audiobook"`, `"fairy-tale"` with HTML `about`/`description`. Podcast seasons appear in `volumes` with `trackPosition.volume`. | Full progress sync/resume position, chapter navigation, and dedicated playback speed/bookmark UX would require `PlaybackEngine`/player changes (out of scope for #1287). |
| **Клипы / «Время клипов»** | **No** | Not present in `yamusic-rs`; video feed & streaming contracts unconfirmed. | **Blocked** + video engine untouched per #1287. |
| **Концерты** | **Partial** (`concert_item` in landing skeleton) | `concert_item` appears in landing skeleton item types (`#1287` comment 7319143840), linking externally. City/event filter endpoints not confirmed in `yamusic-rs`. | External links only; no ticketing/booking. |
| **Музыкальная статистика Яндекса** | **No** | Not present in `yamusic-rs`; server top-artists/genres/month-year wrap endpoints unconfirmed. | **Blocked**: do not fabricate local `BG Stats`. |
| **Пользовательские загрузки (UGC)** | **No** | Upload/quota/visibility contracts not present in `yamusic-rs`. | **Blocked**: requires official client contract verification. |
