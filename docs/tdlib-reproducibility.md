# TDLib reproducibility record

Issues: [#1522](https://github.com/Beykus-Y/BeyGram/issues/1522) (1.8.65 → 1.8.71 migration), [#1129](https://github.com/Beykus-Y/BeyGram/issues/1129) (initial 1.8.65 audit).

This document records what is proven about the TDLib build shipped in BeyGram, its build parameters, ELF/ABI verification, and SQLite/binlog migration behaviour.

Machine-readable copy: [`docs/tdlib-artifacts.json`](tdlib-artifacts.json).
Read-only check of the current checkout: `powershell -File scripts/verify-tdlib-artifacts.ps1 -InspectBinaries`.

Evidence marks used below:

| Mark | Meaning |
| --- | --- |
| **Confirmed** | Read directly from the committed artifacts, upstream sources, or build outputs. |
| **Derived** | Conclusion from confirmed facts plus documented upstream build logic. |
| **Unknown** | Not yet observed on a physical device. |

## 1. Shipped artifacts (TDLib 1.8.71)

Recorded on `feat/tdlib-1.8.71` (branched from `DEV` `e7eff60f`).

| Artifact | Size | SHA-256 |
| --- | --- | --- |
| `app/src/main/jniLibs/arm64-v8a/libtdjni.so` | 20 385 536 B | `39335240435c2eb1ed11c35dccd873a551fc177538c4e2f30fbccbbebb47c5b0` |
| `app/libs/tdlib-java.jar` | 2 499 880 B | `055a37cac3ed3f1567b6b324b299059c55ba71daa2e28b3d5f52a38fa797fe9a` |

Previous 1.8.65 baseline (from `#1129` / `DEV` `473cab40`):
- `libtdjni.so`: `24 415 328 B` (SHA-256 `a46c2d3ee2e9739197d5130b335858973e71d1d305870b94312fed94a7dc40fd`)
- `tdlib-java.jar`: `2 252 545 B` (SHA-256 `3d50e8528285fc414841edb9bb5d09f14bfe1cee4e3a43e7596c07543fb8eb3a`)

Native ELF facts (**Confirmed**, read via `readelf` from `libtdjni.so`):

| Property | Value |
| --- | --- |
| Class / machine / type | `ELF64`, `AArch64`, `ET_DYN` (shared object) |
| `e_flags` | `0x0` |
| `PT_LOAD` alignment | `0x4000` (16 KiB page size compliant across all 3 `LOAD` segments) |
| `.note.gnu.build-id` | `008033f93893d19f73eb3fbafd4b606c9ad8c36c` |
| Dynamic dependencies (`DT_NEEDED`) | `liblog.so`, `libdl.so`, `libz.so`, `libm.so`, `libc.so` |
| Debug sections / symbol table | none (stripped) |
| Packaged ABIs | `arm64-v8a` only |

## 2. Confirmed build parameters

| Item | Value | How it was established |
| --- | --- | --- |
| Upstream `tdlib/td` commit | `d18edaa2992e9caf2968d44b5fb8bec52ebd1e66` (2026-12-01) | Checked out with `.git` intact; embedded in `libtdjni.so` via `GitCommitHash.cpp`. |
| TDLib version literal | `1.8.71` | Observed in `libtdjni.so` `.rodata`. |
| `MTPROTO_LAYER` | `234` | Observed in `td/telegram/Version.h` at `d18edaa2992e9caf2968d44b5fb8bec52ebd1e66` (up from `227`). |
| Java bindings surface | `3 933` classes, `3 925` `TdApi` types | Inspected from `app/libs/tdlib-java.jar`. |
| NDK release | `r27d` = `27.3.13750724` | `.note.android.ident` (`r27d`, `13750724`), matching the 1.8.65 shipped NDK. |
| Minimum API level | `21` | `.note.android.ident` (`0x15` = 21) and OpenSSL `-D__ANDROID_API__=21`. |
| OpenSSL | `3.5.10` (1 Dec 2026), statically linked | Built from `openssl-3.5.10` tag (`android-arm64 no-shared`, `LDFLAGS=-Wl,-z,max-page-size=16384`), no `libcrypto.so`/`libssl.so` in `DT_NEEDED`. Embedded `OpenSSL 3.5.10` string in `.rodata`. |
| CMake / STL / flags | `RelWithDebInfo` + upstream `-flto -Oz`, `Ninja`, `c++_static`, `TD_ANDROID_JSON=OFF` | Upstream `example/android/build-tdlib.sh` + `example/android/CMakeLists.txt`. |
| Build host path | `/home/beykus/td-1.8.71` (WSL Ubuntu) | Built in WSL Ubuntu native filesystem. |
| Java bindings compiler | `17.0.19 (Microsoft)` | `META-INF/MANIFEST.MF` of `tdlib-java.jar` (`Created-By`). |

### 2.1 OpenSSL 3.5.10 security update

Replacing statically linked OpenSSL `3.3.0` (from 1.8.65) with `openssl-3.5.10` (3.5 LTS, released 2026-12-01) resolves the 3.3.0 advisories previously tracked in `#1129` (`CVE-2024-4603`, `CVE-2024-4741`, `CVE-2024-5535`, `CVE-2024-6119`, `CVE-2024-9143`).

Note: `scripts/build-openssl-android.sh` builds OpenSSL for the BG Wave/WebRTC adapter and is unrelated to TDLib; keep the two prefixes separate.

## 3. SQLite / Binlog Migration & Rollback Analysis

Inspected upstream `tdlib/td` diff `a17f87c4cff7..d18edaa2992e9caf2968d44b5fb8bec52ebd1e66`:

1. **SQLite schema (`DbVersion` / `PRAGMA user_version`):** Unchanged (`AddMessageThreadDatabase` remains the latest `DbVersion`). Forward upgrade from 1.8.65 does not drop or recreate SQLite tables.
2. **Binlog & TL serialization (`enum class Version` in `td/telegram/Version.h`):**
   - `Version` incremented from `60` (`SupportRichMessages`) to `61` (`SupportEphemeralMessages`).
   - `TdDb.cpp` added `LogEvent::HandlerType::Communities` and `LogEvent::HandlerType::DeleteEphemeralMessageOnServer`.
3. **Forward migration (1.8.65 → 1.8.71):** TDLib parsers guard new fields with `if (parser.version() >= static_cast<int32>(Version::SupportEphemeralMessages))`, allowing existing 1.8.65 binlog/SQLite blobs (`Version <= 60`) to be read and migrated in place without losing sessions, secret chats, drafts, or local history.
4. **BeyGram storage safety:** `TdAccountStorageLayout`, `TdAccountClientLifecycle`, and `TdAccountNativeClientOwner` isolate each account's database directory with exclusive leases and use `Close` (never `LogOut` or `deleteRecursively`) on initialization/transport errors.
5. **Downgrade / Rollback (1.8.71 → 1.8.65) — IRREVERSIBLE:**
   - Once 1.8.71 writes `Version::SupportEphemeralMessages` (`61`) records or `Communities` / `DeleteEphemeralMessageOnServer` binlog events, **downgrading the APK to 1.8.65 against the same database is unsupported and unsafe**.
   - **Rollback procedure:** Never downgrade an app binary over an upgraded 1.8.71 database. If rollback is required on a device, either restore a pre-upgrade `adb backup`/filesystem snapshot taken while 1.8.65 was closed, or reinstall 1.8.65 cleanly with explicit user authorization and re-authenticate.

## 4. Rebuild procedure

```bash
# Inside WSL Ubuntu:
git clone --filter=blob:none https://github.com/tdlib/td.git /home/beykus/td-1.8.71
cd /home/beykus/td-1.8.71 && git checkout d18edaa2992e9caf2968d44b5fb8bec52ebd1e66

# Build static OpenSSL 3.5.10 for arm64-v8a with NDK r27d (27.3.13750724) and 16 KiB page-size linker flag,
# then run upstream TDLib Android build:
cd /home/beykus/td-1.8.71/example/android
./build-tdlib.sh /opt/android-sdk 27.3.13750724 third-party/openssl c++_static Java 16 'arm64-v8a'
```

Then install and verify from PowerShell:

```powershell
.\scripts\install-tdlib.ps1 -TdLibOutput F:\BeyGram\.tmp\tdlib-1.8.71-out
powershell -File scripts\verify-tdlib-artifacts.ps1 -InspectBinaries
```

## 5. Verification checklist

- [x] Pinned TDLib commit `d18edaa2992e9caf2968d44b5fb8bec52ebd1e66` (`1.8.71`), `MTPROTO_LAYER = 234`, NDK `r27d`, OpenSSL `3.5.10`.
- [x] `libtdjni.so` (`arm64-v8a`) ELF64/AArch64/DYN, 16 KiB `PT_LOAD` alignment (`0x4000`), and `tdlib-java.jar` built from the same revision.
- [x] `scripts/verify-tdlib-artifacts.ps1 -InspectBinaries` passes.
- [x] Upstream SQLite/binlog migration and rollback safety audited.
- [ ] Physical ARM64 device upgrade over existing 1.8.65 session (`adb install -r`) and runtime `GetOption("version")` / `GetOption("commit_hash")` check (pending connected device).
