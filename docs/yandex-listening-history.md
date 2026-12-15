# Yandex listening history (`/plays` & `/music-history`)

Status: **source-verified against `yamusic-rs` and official client contracts; device/live check not done.**

## What is implemented (DEV)

- **Listening reports (`POST /plays`)**:
  - `YandexPlaysQueue`, `YandexPlaysBody`, `YandexPlaysSender`, `YandexDeviceHeader`, and `YandexListenFeed` observe `PlaybackEngine.state` read-only without modifying playback.
  - Only tracks with the `ym:` key prefix reach this path; repeat-one restarts count as a new listen.
  - Requests run through `YandexHttp` with pacing and `429 Retry-After` handling.
- **Listening history reader (`GET /music-history?fullModelsCount=50`, `POST /music-history/items`)**:
  - `YandexHistory.kt`, `YandexApi.listeningHistory()`, `YandexMusicProvider.listeningHistory()`, and `YandexHistoryScreen.kt` (DEV-only) parse `historyTabs[]` grouped by date and context (`wave`, `album`, `playlist`, `artist`, `other`), bounded to 200 tracks with per-account LRU caching cleared on account generation bump.
  - Missing `fullModel` items are resolved best-effort via `POST /music-history/items` in chunks of 200.

## Rules

1. Never send non-Yandex or Telegram tracks to `/plays`.
2. Never modify `PlaybackEngine` or Media3 for listening reports or history replay (use existing `ProviderArtwork.playTracks` and `YandexWaveLauncher`).
3. Live verification on a real account is not yet done.
