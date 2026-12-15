# TDLib integration notes

> Reproducibility of the shipped build (version, toolchain, upstream commit range, verification
> commands) is recorded in [`docs/tdlib-reproducibility.md`](tdlib-reproducibility.md) and
> [`docs/tdlib-artifacts.json`](tdlib-artifacts.json). Check it with
> `powershell -File scripts/verify-tdlib-artifacts.ps1 -InspectBinaries` before replacing any
> `libtdjni.so` or `tdlib-java.jar`.

The project includes generated Java bindings (`app/libs/tdlib-java.jar`) and an Android ARM64 native library (`app/src/main/jniLibs/arm64-v8a/libtdjni.so`). Other ABIs require their own native build. The local `td-master` source checkout and build tool downloads are not part of the repository.

## Current project hooks

- `TelegramRepository` is the app-facing contract.
- `UnavailableTelegramRepository` stands in while TDLib cannot start: the start screen explains why, and no chats are shown.
- `TdLibConfig` reads `api_id`, `api_hash`, TDLib database path, files path, device model, language, and app version.
- `TdLibRuntime` checks whether the native `tdjni` library can be loaded.

## Local credentials

Add these values to `secrets.properties` in the project root. The file is ignored by Git:

```properties
telegramApiId=123456
telegramApiHash=your_api_hash
```

The values are exposed to app code as:

```kotlin
BuildConfig.TELEGRAM_API_ID
BuildConfig.TELEGRAM_API_HASH
```

Gradle reads the same two keys from `~/.gradle/gradle.properties` too. That file is shared by every `git worktree` of the repository, so a new worktree needs no copied `secrets.properties`. `git clean -x` deletes ignored files, including `secrets.properties`.

Assembling or installing a Dev or Prod APK without these values stops the build with a message. Pull request builds in CI are exempt, because GitHub does not pass secrets to them. Pushes to `main` and manual runs receive the repository secrets `TELEGRAM_API_ID` and `TELEGRAM_API_HASH`. To build without credentials anyway, pass `-PallowMissingTelegramCredentials=true`.

## Build and install native artifacts

Build TDLib with JNI enabled and package the result into the Android app:

To rebuild, first clone the official [TDLib source](https://github.com/tdlib/td) in the ignored `td-master` directory (or `/home/beykus/td-1.8.71` in WSL Ubuntu) and check out the pinned commit recorded in [`docs/tdlib-artifacts.json`](tdlib-artifacts.json) (`d18edaa2992e9caf2968d44b5fb8bec52ebd1e66` for 1.8.71). The authoritative TDLib NDK is `27.3.13750724` (`r27d`), with static OpenSSL `3.5.10` (exception to `app/build.gradle.kts`'s `ndkVersion = "30.0.15729638"` used by BG Media/Speech).

- Java bindings under package `org.drinkless.tdlib` (compiled with `-source 17 -target 17`).
- Native `libtdjni.so` for Android ABIs such as `arm64-v8a` (packaged by default).
Build using WSL Ubuntu (canonical path in [`docs/tdlib-reproducibility.md`](tdlib-reproducibility.md)) or `scripts/build-tdlib.sh`:

```bash
# Canonical WSL Ubuntu build (NDK r27d = 27.3.13750724, OpenSSL 3.5.10):
# See docs/tdlib-reproducibility.md §4 for the full OpenSSL + TDLib commands.
```

For the current Windows setup, Git Bash can be used instead of WSL. After installing
`gperf`, PHP, GNU Make, and a JDK, run `scripts/build-tdlib.sh` with `TDLIB_GPERF_DIR`,
`TDLIB_PHP_DIR`, and `JAVA_HOME` set to their installation directories.

Then install the generated output into the Android module from PowerShell:

```powershell
.\scripts\install-tdlib.ps1 -TdLibOutput .\td-master\example\android\tdlib
```

The installer creates `app/libs/tdlib-java.jar` and copies every required `.so` into
`app/src/main/jniLibs/<abi>`. Gradle already includes JARs from `app/libs`.

The app now checks this on the start screen:

- `telegramApiId` / `telegramApiHash` from `secrets.properties`.
- Java classes `org.drinkless.tdlib.Client` and `org.drinkless.tdlib.TdApi`.
- Native library `tdjni`, loaded by `System.loadLibrary("tdjni")`.

Expected Android location for native libraries:

```text
app/libs/tdlib-java.jar
app/src/main/jniLibs/arm64-v8a/libtdjni.so
app/src/main/jniLibs/armeabi-v7a/libtdjni.so
app/src/main/jniLibs/x86/libtdjni.so
app/src/main/jniLibs/x86_64/libtdjni.so
```

After those files are present, `BeyGramApp` automatically selects `TdLibTelegramRepository`.

## ABI support

The APK packages the ABIs listed in the Gradle property `beygramAbis` (comma-separated, default `arm64-v8a`). The build stops if a listed ABI has no `libtdjni.so` in `app/src/main/jniLibs/<abi>`, so an APK never ships an ABI without TDLib.

| ABI | Status | Use |
| --- | --- | --- |
| `arm64-v8a` | Built and packaged; the only ABI in release APKs | Phones and release builds |
| `x86_64` | Not built yet | Emulator UI tests (CI architecture is tracked in issue #394) |
| `x86` | Not built yet | Not planned unless device share justifies it |
| `armeabi-v7a` | Not built yet | Old 32-bit devices; add only after confirming target devices |

To try an emulator build after building `libtdjni.so` for x86_64:

```bash
./gradlew :app:assembleDevDebug -PbeygramAbis=arm64-v8a,x86_64
```

Release builds keep `arm64-v8a` unless `beygramAbis` is changed for them. Other ABIs are not verified on a device yet, and the Mihomo `libclash.so` is not checked per ABI by this build.
Without complete artifacts it uses `UnavailableTelegramRepository`, so the project remains buildable and the start screen explains what is missing.
