# TDLib reproducibility record

Issues: [#1522](https://github.com/Beykus-Y/BeyGram/issues/1522) (1.8.65 → 1.8.71 migration), [#1129](https://github.com/Beykus-Y/BeyGram/issues/1129) (initial 1.8.65 audit).

This document records what is proven about the TDLib build shipped in BeyGram, its build parameters, ELF/ABI verification, SQLite/binlog migration behaviour, and OTA release gates.

Machine-readable copy: [`docs/tdlib-artifacts.json`](tdlib-artifacts.json).
Read-only checks:
- Python verifier (used in CI): `python3 scripts/verify_tdlib_artifacts.py --min-storage-epoch 61`
- PowerShell verifier (Windows): `powershell -File scripts/verify-tdlib-artifacts.ps1 -InspectBinaries`

## 1. Shipped artifacts (TDLib 1.8.71)

Recorded on `feat/tdlib-1.8.71` (branched from `DEV` `e7eff60f`).

| Artifact | Size | SHA-256 |
| --- | --- | --- |
| `app/src/main/jniLibs/arm64-v8a/libtdjni.so` | 20 385 536 B | `39335240435c2eb1ed11c35dccd873a551fc177538c4e2f30fbccbbebb47c5b0` |
| `app/libs/tdlib-java.jar` | 2 499 880 B | `055a37cac3ed3f1567b6b324b299059c55ba71daa2e28b3d5f52a38fa797fe9a` |

Previous 1.8.65 baseline (`#1129` / `DEV` `473cab40`):
- `libtdjni.so`: `24 415 328 B` (SHA-256 `a46c2d3ee2e9739197d5130b335858973e71d1d305870b94312fed94a7dc40fd`)
- `tdlib-java.jar`: `2 252 545 B` (SHA-256 `3d50e8528285fc414841edb9bb5d09f14bfe1cee4e3a43e7596c07543fb8eb3a`)

Native ELF facts (**Confirmed**, read via `readelf` from `libtdjni.so`):

| Property | Value |
| --- | --- |
| Class / machine / type | `ELF64`, `AArch64`, `ET_DYN` (shared object) |
| `e_flags` | `0x0` |
| `PT_LOAD` alignment | `0x4000` (16 KiB page size compliant across all 3 `LOAD` segments; `(p_offset % 0x4000) == (p_vaddr % 0x4000)`) |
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
| `storageEpoch` | `61` | `Version::SupportEphemeralMessages` in `td/telegram/Version.h` (up from `60`). |
| Java bindings surface | `3 933` classes, `3 925` `TdApi` types | Inspected from `app/libs/tdlib-java.jar`. |
| NDK release (TDLib exception) | `r27d` = `27.3.13750724` | `.note.android.ident` (`r27d`, `13750724`), matching the 1.8.65 shipped NDK. Note: `app/build.gradle.kts` uses `30.0.15729638` for BG Media/Speech. |
| Minimum API level | `21` | `.note.android.ident` (`0x15` = 21) and OpenSSL `-D__ANDROID_API__=21`. |
| OpenSSL | `3.5.10` (1 Dec 2026), statically linked | Built from `openssl-3.5.10` tag (`android-arm64 no-shared`, `LDFLAGS=-Wl,-z,max-page-size=16384`), no `libcrypto.so`/`libssl.so` in `DT_NEEDED`. Embedded `OpenSSL 3.5.10` string in `.rodata`. |
| CMake / STL / flags | `RelWithDebInfo` + upstream `-flto -Oz`, `Ninja`, `c++_static`, `TD_ANDROID_JSON=OFF` | Upstream `example/android/build-tdlib.sh` + `example/android/CMakeLists.txt`. |
| Build host path | `/home/beykus/td-1.8.71` (WSL Ubuntu) | Built in WSL Ubuntu native filesystem. |
| Java bindings compiler | `17.0.19 (Microsoft)` (`-source 17 -target 17`, class major `<= 61`) | `META-INF/MANIFEST.MF` and verified across all `.class` entries. |

### 2.1 OpenSSL 3.5.10 security update

Replacing statically linked OpenSSL `3.3.0` (from 1.8.65) with `openssl-3.5.10` (3.5 LTS, released 2026-12-01) resolves the 3.3.0 advisories previously tracked in `#1129` (`CVE-2024-4603`, `CVE-2024-4741`, `CVE-2024-5535`, `CVE-2024-6119`, `CVE-2024-9143`).

Note: `scripts/build-openssl-android.sh` builds OpenSSL for the BG Wave/WebRTC adapter and is unrelated to TDLib; keep the two prefixes separate.

### 2.2 Functional vs bit-identical reproducibility

- **Functional reproducibility:** Cloning `d18edaa2992e9caf2968d44b5fb8bec52ebd1e66`, building `openssl-3.5.10` (`arm64-v8a`, API 21, `LDFLAGS=-Wl,-z,max-page-size=16384`) and TDLib with NDK `27.3.13750724`, and compiling `TdApi.java` with `-source 17 -target 17` reproduces the exact API surface, ELF ABI, 16 KiB `PT_LOAD` alignment, and runtime behaviour.
- **Bit-identical reproducibility:** Requires identical host path (`/home/beykus/td-1.8.71`), identical JDK/Clang patch versions, and deterministic timestamps/archive ordering.

## 3. SQLite / Binlog Migration, Native Reset Risk & Rollback Policy

Inspected upstream `tdlib/td` diff `a17f87c4cff7..d18edaa2992e9caf2968d44b5fb8bec52ebd1e66`:

1. **SQLite schema (`DbVersion` / `PRAGMA user_version`):** Unchanged (`AddMessageThreadDatabase` remains the latest `DbVersion`).
2. **Binlog & TL serialization (`enum class Version` in `td/telegram/Version.h`):**
   - `Version` incremented from `60` (`SupportRichMessages`) to `61` (`SupportEphemeralMessages`).
   - `TdDb.cpp` added `LogEvent::HandlerType::Communities` and `LogEvent::HandlerType::DeleteEphemeralMessageOnServer`.
3. **Native `init_sqlite` failure behaviour (`TdDb.cpp:558-573`):**
   - **Important:** If `TdDb::init_sqlite` returns an error inside native TDLib, TDLib itself calls `SqliteDb::destroy(get_sqlite_path(parameters))` and retries opening a fresh SQLite database **before** Kotlin (`TdAccountClientLifecycle` / `Close`) can intercept it.
   - Therefore, parser version guards alone do **not** prove zero data loss. Real-world preservation of sessions, secret chats, drafts, and local history needs an offline/online 1.8.65 → 1.8.71 test on a non-empty multi-account copy. The published DEV OTA is not evidence that this device test passed.
4. **Downgrade / Rollback (1.8.71 → 1.8.65) — IRREVERSIBLE & FORBIDDEN IN OTA:**
   - Once 1.8.71 writes `Version::SupportEphemeralMessages` (`61`) records or new binlog events, downgrading to 1.8.65 against the same database is unsafe and unsupported.
   - **Why `adb backup` does NOT work:** `app/src/main/res/xml/backup_rules.xml` and `app/src/main/res/xml/data_extraction_rules.xml` explicitly exclude `files/tdlib` and `files/tdlib-accounts`. `adb backup` does **not** back up TDLib sessions or databases.
   - **Debug-only pre-upgrade snapshot (for isolated test devices):** Stop the app (`adb shell am force-stop com.beykus.beygram.dev`), archive app-private storage via `adb exec-out run-as com.beykus.beygram.dev tar -cf - files/tdlib files/tdlib-accounts shared_prefs > tdlib-pre1871.tar` (keep strictly local, never commit or upload), and rehearse restore onto a separate test install before touching real accounts.
   - **Production policy:** Production has **no non-destructive rollback** to 1.8.65 (and a clean reinstall is NOT equivalent to preserving secret chats or local data). Any post-1.8.71 incident must be resolved via a **forward fix** on `storageEpoch >= 61`.

### 3.1 OTA forward-only gate

The [DEV channel workflow](../.github/workflows/android-dev-channel.yml) and [epoch gate script](../scripts/dev_ota_gate.py) use a durable floor: the maximum of the baseline epoch (60), the highest remote `tdlib-dev-epoch-<N>` tag, and `storageEpoch` in the latest published DEV `manifest.json`. There is no repository variable to set.

- **Same epoch:** a successful push to `DEV` can publish its signed OTA automatically.
- **Higher epoch:** after build, tests and signing succeed, an automatic push completes without public OTA or an epoch-tag write. It keeps the signed `dev-signed-<run_id>-<attempt>` artifact, as does a closed `mode=candidate` run. After accepting the exact signed candidate, use explicit `mode=promote` with its run ID, tested commit and APK SHA-256. The workflow verifies the artifact and records the new epoch tag before it publishes, without rebuilding or re-signing.
- **Manual `mode=publish`:** an unapproved epoch increase fails closed. This mode is not candidate acceptance or promotion.
- **Lower epoch:** rejected even when the candidate's Android `versionCode` is higher. A code revert is not a data rollback.

The [Stable workflow](../.github/workflows/android-release.yml) uses separate `tdlib-stable-epoch-<N>` tags and does not read the DEV manifest. It requires explicit matching `approve_storage_epoch` for a bump.

## 4. Clean Rebuild Procedure (WSL Ubuntu → Windows Worktree)

```bash
# Inside WSL Ubuntu:
git clone --filter=blob:none https://github.com/tdlib/td.git /home/beykus/td-1.8.71
cd /home/beykus/td-1.8.71 && git checkout d18edaa2992e9caf2968d44b5fb8bec52ebd1e66

# 1. Build static OpenSSL 3.5.10 for arm64-v8a (API 21, 16 KiB max-page-size):
cd /home/beykus/td-1.8.71/example/android
rm -rf third-party/openssl openssl-openssl-3.5.10 openssl-3.5.10.tar.gz
mkdir -p third-party/openssl/arm64-v8a/lib
wget -q https://github.com/openssl/openssl/archive/refs/tags/openssl-3.5.10.tar.gz
tar xzf openssl-3.5.10.tar.gz && rm openssl-3.5.10.tar.gz
cd openssl-openssl-3.5.10
export ANDROID_NDK_ROOT=/opt/android-sdk/ndk/27.3.13750724
export PATH="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
LDFLAGS=-Wl,-z,max-page-size=16384 ./Configure android-arm64 no-shared -U__ANDROID_API__ -D__ANDROID_API__=21
sed -i.bak 's/-O3/-O3 -ffunction-sections -fdata-sections/g' Makefile
make depend -s && make -j"$(nproc)" -s
cp libcrypto.a libssl.a ../third-party/openssl/arm64-v8a/lib/
cp -r include ../third-party/openssl/arm64-v8a/
cd .. && rm -rf openssl-openssl-3.5.10

# 2. Build TDLib 1.8.71 (arm64-v8a + Java bindings) and stage for Windows:
./build-tdlib.sh /opt/android-sdk 27.3.13750724 third-party/openssl c++_static Java 16 'arm64-v8a'
rm -rf /mnt/f/BeyGram/.tmp/tdlib-1.8.71-out
cp -r /home/beykus/td-1.8.71/example/android/tdlib /mnt/f/BeyGram/.tmp/tdlib-1.8.71-out
```

Then install and verify from PowerShell:

```powershell
.\scripts\install-tdlib.ps1 -TdLibOutput F:\BeyGram\.tmp\tdlib-1.8.71-out
python scripts\verify_tdlib_artifacts.py --min-storage-epoch 61
powershell -File scripts\verify-tdlib-artifacts.ps1 -InspectBinaries
```

## 5. Verification & Merge-Gate Checklist

- [x] Pinned TDLib commit `d18edaa2992e9caf2968d44b5fb8bec52ebd1e66` (`1.8.71`), `MTPROTO_LAYER = 234`, `storageEpoch = 61`, NDK `r27d`, OpenSSL `3.5.10`.
- [x] `libtdjni.so` (`arm64-v8a`) ELF64/AArch64/DYN, 16 KiB `PT_LOAD` alignment (`0x4000`), and JDK 17 `tdlib-java.jar` built from the same revision.
- [x] `scripts/verify_tdlib_artifacts.py --min-storage-epoch 61` and `scripts/verify-tdlib-artifacts.ps1 -InspectBinaries` pass.
- [x] Signed APK and epoch gates are implemented in the DEV and Stable workflows (see §3.1). The [#1549 Android CI](https://github.com/Beykus-Y/BeyGram/actions/runs/47308704406) passed; that CI result is not a device migration test.
- [x] Public DEV OTA with TDLib 1.8.71 / epoch 61: [closed candidate](https://github.com/Beykus-Y/BeyGram/actions/runs/47158882446) built, tested and signed; [promotion](https://github.com/Beykus-Y/BeyGram/actions/runs/47161568487) published [DEV 974](https://github.com/Beykus-Y/BeyGram/releases/tag/dev-974). Publication does not prove that the migration preserves data on M21.
- [ ] **M21 migration acceptance ([#1522](https://github.com/Beykus-Y/BeyGram/issues/1522)):** rehearse debug-only snapshot/restore on an isolated test installation. Separately test an in-place upgrade of a non-empty release-signed DEV test installation from TDLib 1.8.65 to 1.8.71 on physical ARM64, with matching package and signer. Start offline, then reconnect and restart. Verify all accounts and sessions, secret chats, drafts, history, pending sends, media/voice/video notes, settings, and per-account TDLib health (`GetOption("version")` / `GetOption("commit_hash")`). A debug APK, clean installation, or same-epoch OTA is not a substitute. Keep the issue open until data preservation is documented.

### Stable migration acceptance (epoch 60 → 61)

The API/JVM checks and a signed build do not test migration of a populated database.
Before any Stable approval, use a dedicated test device/profile and copies of **authorized
synthetic or test-account** data only. Do not copy users' chats into CI or a public report.

1. Record the current epoch-60 APK, candidate SHA/signature, test-device model and Android version.
   With TDLib fully stopped, prepare a protected, untouched epoch-60 fixture snapshot. Include multiple
   test accounts, a long chat with drafts/unread state, and an existing test secret chat.
2. Upgrade a disposable copy using the signed candidate and the normal in-place update path.
   Verify each account remains signed in; validate short/long chat history, drafts, the existing
   secret chat and one benign new message. Record counts and pass/fail, never content.
3. Force-stop and reopen without a network connection. Verify locally available state remains
   intact, then reconnect and check ordinary synchronization. Check account switching and
   startup time; capture redacted logs and record the exact artifact hash.
4. A failure or uncertain result blocks Stable. Do not downgrade against an epoch-61 database.
   A recovery exercise, if authorized, uses a disposable **untouched** epoch-60 copy with the
   matching old client; it is not an in-place rollback.

Neither a green PR nor this checklist authorizes a Stable epoch bump. Only the release owner
can approve the exact epoch after reviewing the acceptance evidence. The incoming-message
latency verification on M21 is separate; this checklist does not close #1634.

Closed DEV candidates carry the workflow run ID, attempt and build number in the manifest.
Promote uses only the signed artifact from the latest completed successful source attempt,
never another attempt's output. Legacy artifacts without attempt binding are not promotable;
rebuild a closed candidate from the trusted branch. Run all jobs again rather than relying on
an unsigned package from an earlier attempt.
