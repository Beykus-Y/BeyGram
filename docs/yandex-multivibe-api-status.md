# Yandex multivibe API status (#1290)

Updated 2026-12-03. The earlier `docs/yandex-research-duo-wave.md` statement that no dedicated duo-wave endpoint was found is superseded by new static evidence supplied from the official Android client `ru.yandex.music 2026.11.4 #175.1gpr (24026592)`. This is a correction to the research state, not a live server verification.

## Static contract confirmed

- `POST /wave/rooms` without arguments returns a room.
- `GET /wave/rooms` returns a room list; `GET /wave/rooms/{roomId}` returns a room.
- `PUT /wave/rooms/{roomId}/enter` returns a room; `PUT /wave/rooms/{roomId}/exit` returns `Unit`.
- `PUT /wave/rooms/{roomId}` takes an object containing `name` and returns a room.
- Room fields: `id`, `name`, `owner`, `members`, `wave`, `status`. Member fields: `uid`, `name`, `cover`, `status`. Wave fields: `name`, `description`, `seeds`, `type`.
- Share paths observed: `https://music.yandex.ru/multivibe/<id>` and `yandexmusic://multivibe/<id>`.

The app contains an isolated API/DTO seam and fixture tests for these shapes. Unknown server status values remain opaque. Rotor may be launched only when a returned room has `wave.seeds` as a nonempty-safe list of explicit strings; other seed shapes are rejected. This does not establish the server's Rotor semantics, invite-link lifecycle, authorization rules, status meanings, Plus requirements, or successful end-to-end behavior.

No live account, token, invite, or server request was used. No traffic capture or APK artifact is included. UI work and live acceptance remain pending until the unspecified product behavior and permission/error cases are separately established. The existing `#1546` research PR is owned by the integration agent and was not modified.
