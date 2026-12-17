#!/usr/bin/env bash
set -euo pipefail

base=095ed9535f3d431a868b30d55c3d550c9ba0e9a4
checkout=cf768b32be781b4972048977659022a89aed9ccb
workflow=49999473446
artifact=17090924716
zip_sha=1d481881ee56453c6237372f6634fe5b3d3ba6e9edc4ecf73a78c8c5532c0b32
apk_sha=66283a893237f6e20559a505b5f4c6192378cfdcab02b36bc966b99786193bf6
[[ "$GITHUB_REPOSITORY" == Beykus-Y/BeyGram && "$GITHUB_REF" == refs/heads/qa/profile-music-native-proof ]]
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" && "$(git rev-parse HEAD~3)" == "$base" ]]
python3 - <<'PY'
import subprocess
actual = set(subprocess.check_output(["git","diff","--name-only","HEAD~3","HEAD"],text=True).splitlines())
expected = {
  ".github/workflows/qa-profile-music-native.yml", ".github/qa/profile-music-native/build-fixture.sh",
  ".github/qa/profile-music-native/run-native.sh", ".github/qa/profile-music-native/ui.py",
  ".github/qa/profile-music-native/pins.json", ".github/qa/profile-music-native/fetch-apk.sh",
  "app/src/debug/java/com/beykus/beygram/ChatProfilePreviewHarnessActivity.kt",
}
assert actual == expected, actual
PY
mkdir -p built
printf 'base=%s\nqa_commit=%s\nordinary_debug_ci=%s\nordinary_synthetic_checkout=%s\nordinary_debug_artifact=%s\noriginal_apk_sha256=%s\n' \
  "$base" "$GITHUB_SHA" "$workflow" "$checkout" "$artifact" "$apk_sha" > built/receipt.txt
git ls-tree HEAD -- app/src/debug/AndroidManifest.xml \
  app/src/debug/java/com/beykus/beygram/ChatProfilePreviewHarnessActivity.kt \
  app/src/main/java/com/beykus/beygram/ui/screens/profile/{ProfileScreen,ProfileMusic}.kt \
  app/src/main/java/com/beykus/beygram/playback/PlaybackEngine.kt >> built/receipt.txt
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
apksigner="$(find "$ANDROID_HOME/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
[[ -x "$sdkmanager" && -x "$apksigner" ]]
# No license acceptance: use only the already-licensed stock host SDK and abort on a missing license.
if [[ ! -s "$ANDROID_HOME/platforms/android-36.1/android.jar" ]]; then
  "$sdkmanager" --install "platforms;android-36.1" </dev/null
fi
[[ -s "$ANDROID_HOME/platforms/android-36.1/android.jar" ]]
gh api "repos/$GITHUB_REPOSITORY/actions/runs/$workflow" | jq -e --arg b "$base" \
  '.event=="pull_request" and .head_sha==$b and .status=="completed" and .conclusion=="success"' >/dev/null
gh api "repos/$GITHUB_REPOSITORY/actions/runs/$workflow/artifacts?per_page=100" | jq -e \
  --argjson id "$artifact" --arg s "sha256:$zip_sha" --arg n "beygram-dev-debug-$checkout" \
  '[.artifacts[] | select(.id==$id and .name==$n and .digest==$s and .expired==false)] | length==1' >/dev/null
gh api "repos/$GITHUB_REPOSITORY/actions/artifacts/$artifact/zip" > "$RUNNER_TEMP/exact.zip"
unset GH_TOKEN
printf '%s  %s\n' "$zip_sha" "$RUNNER_TEMP/exact.zip" | sha256sum -c
python3 - "$RUNNER_TEMP/exact.zip" "$RUNNER_TEMP/exact.apk" <<'PY'
from pathlib import Path
import sys
import zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None and z.namelist().count("BeyGram-dev-debug.apk")==1
    Path(sys.argv[2]).write_bytes(z.read("BeyGram-dev-debug.apk"))
PY
printf '%s  %s\n' "$apk_sha" "$RUNNER_TEMP/exact.apk" | sha256sum -c
"$apksigner" verify --print-certs "$RUNNER_TEMP/exact.apk" > built/upstream-signer.txt

# The only checkout-only build override reuses the already built CMake native outputs.
# This profile proof is not a native rebuild, release signing or publication.
python3 - "$RUNNER_TEMP/exact.apk" <<'PY'
from pathlib import Path
import sys
import zipfile
gradle=Path("app/build.gradle.kts")
source=gradle.read_text()
native='''    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }
'''
ndk='    ndkVersion = "30.0.15729638"\n'
legacy='            useLegacyPackaging = true\n'
assert source.count(native)==source.count(ndk)==source.count(legacy)==1
source=source.replace(native,"").replace(ndk,"").replace(legacy,legacy+'            keepDebugSymbols += "**/*.so"\n')
gradle.write_text(source)
names=("libbgbeat_jni.so","libbgspeech_jni.so","libc++_shared.so")
with zipfile.ZipFile(sys.argv[1]) as apk:
    for name in names:
        key=f"lib/arm64-v8a/{name}"
        assert apk.namelist().count(key)==1
        output=Path("app/src/debug/jniLibs/arm64-v8a") / name
        output.parent.mkdir(exist_ok=True,parents=True)
        with output.open("xb") as file:
            file.write(apk.read(key))
PY
[[ "$(git diff --name-only)" == app/build.gradle.kts ]]
printf 'build=debug-only recreation fixture; product Git blobs and native libraries identical to exact green CI; APK bytes differ; no NDK/new licensing, external credentials or production signing\n' >> built/receipt.txt
env -u GH_TOKEN ./gradlew --no-daemon --no-build-cache :app:assembleDevDebug -PallowMissingTelegramCredentials=true

apk=app/build/outputs/apk/dev/debug/app-dev-debug.apk
[[ -s "$apk" ]]
cp "$apk" built/candidate.apk
"$apksigner" verify --print-certs built/candidate.apk > built/signer.txt
grep -F 'CN=Android Debug' built/signer.txt >/dev/null
(cd built && sha256sum candidate.apk > SHA256SUMS)
python3 - "$RUNNER_TEMP/exact.apk" built/candidate.apk <<'PY'
import hashlib
from pathlib import Path
import sys
import zipfile
def libs(path):
    with zipfile.ZipFile(path) as apk:
        assert apk.testzip() is None
        return {name: hashlib.sha256(apk.read(name)).hexdigest() for name in apk.namelist() if name.startswith("lib/") and name.endswith(".so")}
actual, expected = libs(sys.argv[2]), libs(sys.argv[1])
assert actual and actual==expected, {"new":set(actual)-set(expected),"missing":set(expected)-set(actual),"changed":{k for k in set(actual)&set(expected) if actual[k]!=expected[k]}}
Path("built/native-libs.txt").write_text("".join(f"{digest}  {name}\n" for name,digest in sorted(actual.items())))
PY
