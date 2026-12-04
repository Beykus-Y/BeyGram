# Research: Моя волна на двоих (#1290)

**Status (updated 2026-12-03):** Static Android API contract confirmed; live check not done. The earlier “no endpoint found” status in this report is superseded. This is not evidence of a successful server response.

## Sources Checked
- `SpolzerMod/yamusic-rs` (`src/api.rs`, `src/landing.rs`)
- `#1287` comments (including `CriDos/yamusic-repo` build 24026501 & `tune-native` cross-check)
- Static Retrofit contract and DTO inspection supplied for official `ru.yandex.music 2026.11.4 #175.1gpr (24026592)`; no APK was inspected during this implementation task.

## Findings
1. **No dedicated duo-wave endpoint in `yamusic-rs`**: Neither `api.rs` nor `landing.rs` implements a duo-wave creation/invite/accept/leave flow.
2. **Wheel promo reference only**: In `/wheel/new` (`tune-native` cross-check in `#1287` comment 7319143840), `PROMO_LINK` items may reference `waveForTwo`, which is a navigation promo rather than a standalone Rotor session-creation contract.
3. **Confirmed from the official Android static contract**:
   - `POST /wave/rooms` without arguments returns a room; `GET /wave/rooms` returns a list; `GET /wave/rooms/{roomId}` returns a room.
   - `PUT /wave/rooms/{roomId}/enter` returns a room; `PUT /wave/rooms/{roomId}/exit` returns `Unit`.
   - `PUT /wave/rooms/{roomId}` accepts an object with `name` and returns a room.
   - Room keys: `id`, `name`, `owner`, `members`, `wave`, `status`; member keys: `uid`, `name`, `cover`, `status`; wave keys: `name`, `description`, `seeds`, `type`.
   - Share forms: `https://music.yandex.ru/multivibe/<id>` and `yandexmusic://multivibe/<id>`.
4. **Still unverified**:
   - Live response shape/behavior, invitation creation/revocation/expiry and acceptance path, status meanings, permissions/consent rules, Plus requirements, and whether/which `wave.seeds` values produce independent Rotor sessions.
   - The app only permits a Rotor seed handoff when the response contains a nonempty list of explicit nonblank strings. This conservative structural gate does not prove those values are accepted by `/rotor/session/new`.

## Next Step (Unblock Criteria)
- Keep live-account behavior and invitation lifecycle pending; do not claim end-to-end support.
- Do not tie this to `BG Wave` or infer undocumented status/schema behavior. See [the implementation/status note](yandex-multivibe-api-status.md).
