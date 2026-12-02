# Research: Моя волна на двоих (#1290)

**Status:** Blocker documented (no fake implementation). Live check not done.

## Sources Checked
- `SpolzerMod/yamusic-rs` (`src/api.rs`, `src/landing.rs`)
- `#1287` comments (including `CriDos/yamusic-repo` build 24026501 & `tune-native` cross-check)

## Findings
1. **No dedicated duo-wave endpoint in `yamusic-rs`**: Neither `api.rs` nor `landing.rs` implements a duo-wave creation/invite/accept/leave flow.
2. **Wheel promo reference only**: In `/wheel/new` (`tune-native` cross-check in `#1287` comment 7319143840), `PROMO_LINK` items may reference `waveForTwo`, which is a navigation promo rather than a standalone Rotor session-creation contract.
3. **Missing verified contracts**:
   - Endpoint(s) and request/response schemas for creating a duo wave, generating/revoking invite links, accepting an invitation, listing active duo waves, renaming/leaving/deleting, and sending duo-specific Rotor feedback are **not confirmed** across public sources.
   - Privacy/consent and server-side access-control rules for sharing taste profiles between two accounts cannot be guessed.

## Next Step (Unblock Criteria)
- Capture official client traffic on two consenting test accounts with owner approval for: invite creation, invite acceptance, duo wave list, and `/rotor/session/new` seeds for a duo wave.
- Do not build local stubs or tie this to `BG Wave`.
