# Research: Люмены, нейромузыка, трейлеры, распознавание и карта артистов (#1296)

**Status:** Source-verified against `yamusic-rs`; live check not done.

## Capability Matrix

| Feature | Confirmed in `yamusic-rs` / Public Specs | Contract / Notes | Blocker / Player Dependency |
|---|---|---|---|
| **Трейлеры (`trailer`)** | **Yes** (`yamusic-rs/src/api.rs:1372`, `GET /{path}/trailer`) | Returns `(title, Vec<Track>)` for an entity path (e.g. album/artist/playlist) with short preview tracks. | Safe to browse metadata; playing preview clips via existing `ProviderArtwork.playTracks` or keeping read-only requires no player changes, though preview-only UX is outside current queue. |
| **Люмены (текстовая настройка волны)** | **No** | Not present in `yamusic-rs`; exact prompt/seed endpoint, region/account gating, and edit API are unconfirmed. | **Blocked**: requires official client contract verification. |
| **Нейромузыка** | **No** | Not present in `yamusic-rs`; stream/session format and endless-generation contract unconfirmed. | **Blocked**: requires official client contract verification. |
| **Распознавание музыки** | **No** | Not present in `yamusic-rs`; fingerprint/audio-chunk endpoint, microphone consent flow, and recognized-history playlist contract unconfirmed. | **Blocked**: requires official client contract + mic permission flow. |
| **Интерактивная карта артистов** | **No** | Not present in `yamusic-rs`; graph/cluster payload, genre filters, and coordinates schema unconfirmed. | **Blocked**: requires official client contract verification. |

## Recommendation
- Only **Trailers** has a confirmed API (`GET /{path}/trailer`) in `yamusic-rs`; all other 4 items remain blocked until verified against official client contracts. No stubs added.
