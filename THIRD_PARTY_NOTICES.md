# Third-party components

## TDLib

`app/libs/tdlib-java.jar` and `app/src/main/jniLibs/arm64-v8a/libtdjni.so` are generated/built from [TDLib](https://github.com/tdlib/td), the Telegram Database Library by Telegram Messenger and contributors. TDLib is provided under the Boost Software License 1.0; see [LICENSES/TDLib-Boost-1.0.txt](LICENSES/TDLib-Boost-1.0.txt).

The generated Java bindings and the native library must be updated together. The local source checkout and intermediate native builds are excluded from Git.

## OpenSSL

The native TDLib build uses [OpenSSL 3.5.10](https://github.com/openssl/openssl/tree/openssl-3.5.10), licensed under Apache License 2.0. See [LICENSES/OpenSSL-Apache-2.0.txt](LICENSES/OpenSSL-Apache-2.0.txt).

## Source Sans 3

`app/src/main/res/font/source_sans_3.ttf` is Source Sans 3 by Adobe, licensed under the SIL Open Font License 1.1. See [LICENSES/SourceSans3-OFL-1.1.txt](LICENSES/SourceSans3-OFL-1.1.txt).
## Mihomo Android core

Every build variant (dev and prod) resolves `libmihomo-android` **v0.3.11**, bundling Mihomo **v1.19.32**, from the upstream GitHub Release during Gradle builds. The AAR is pinned by SHA-256 `01bc41748840c8200bbaf08c044ba8704e35303a3179b75a3cce8517c8944251` and cached under `app/build/`; it is not committed as a binary. The bridge and core are licensed under GPL-3.0. See [LICENSES/libmihomo-GPL-3.0.txt](LICENSES/libmihomo-GPL-3.0.txt) and the copy included in the APK at `assets/licenses/libmihomo-GPL-3.0.txt`.

Upstream sources: [libmihomo-android v0.3.11](https://github.com/oviron/libmihomo-android/tree/v0.3.11) and [mihomo v1.19.32](https://github.com/MetaCubeX/mihomo/tree/v1.19.32). Before distributing an APK that contains this linked native core, prepare the corresponding source and satisfy the GPL-3.0 terms for the combined work. BeyGram's original code is licensed under GPL-3.0; see [LICENSE](LICENSE).

## Other build/runtime dependencies

AndroidX/Jetpack Compose, Kotlin, coroutines, OkHttp/Okio (Apache License 2.0) and the Android Gradle tooling are resolved through Gradle. Their versions and repositories are declared in `gradle/libs.versions.toml`, the Gradle build scripts and the wrapper configuration; they retain their respective upstream licenses.

These notices describe third-party components only. BeyGram's own application code is licensed under GPL-3.0; see [LICENSE](LICENSE).

## Кандидаты набора Unicode emoji (не включены)

Набор emoji пока не добавлен в приложение. Кандидаты и их лицензии описаны в [docs/emoji-set-adr.md](docs/emoji-set-adr.md):
Twemoji (код MIT, графика CC BY 4.0), Noto Color Emoji (шрифт OFL-1.1), Fluent Emoji (MIT), OpenMoji (графика CC BY-SA 4.0, код LGPL-3.0), Blobmoji (архив). Ассеты в репозитории отсутствуют.

## BG Speech

BG Speech links [tinyasr](https://github.com/dkaraush/tinyasr/tree/bcf0eb100590d737f07952736d9391fa18d88c49) under GPL-3.0-or-later. The corresponding engine sources and build scripts accompany BeyGram in `third_party/tinyasr` and `app/src/main/cpp`. The app downloads selected recognizer weights from that same revision on demand. The upstream recognizer weights are GPL-3.0-or-later. They were trained primarily on [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0), whose dataset card records source attribution.

The accompanying [Silero VAD v6.3](https://github.com/snakers4/silero-vad/tree/63d4a2a7bfce8cd9bb39ed8fa0afcb5236d73e01) weights are MIT licensed. Copies of the license texts are included in the APK at `assets/licenses/tinyasr-GPL-3.0.txt` and `assets/licenses/silero-vad-MIT.txt`.

Builds require Rust 1.95.0 and the Rust target matching the selected Android ABI. For the default arm64-v8a run `rustup toolchain install 1.95.0 --profile minimal` and `rustup target add --toolchain 1.95.0 aarch64-linux-android` before building the APK.
