#!/usr/bin/env bash
set -euo pipefail

base=31270df94089ff24ea972cf4bf36437da7c48abf
checkout=3bee0e0aa28e50fd6e9eb34c97afa33ec19d0d37
workflow=49975608905
artifact=17080489917
zip_sha=c514f8bff2f50dd5ed742bb85129435bd427bfeefad2533c1850ae20c03378e5
apk_sha=acc13d23fffe62ebd61728ad0f4515f28eac8eb51c0ccb9cc2ba28d01f39f561
[[ "$GITHUB_REPOSITORY" == Beykus-Y/BeyGram && "$GITHUB_REF" == refs/heads/qa/profile-horizon-german-popup ]]
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" && "$(git rev-parse HEAD^)" == "$base" ]]
python3 - <<'PY'
import subprocess
actual = set(subprocess.check_output(["git","diff","--name-only","HEAD^","HEAD"],text=True).splitlines())
expected = {
  ".github/workflows/qa-profile-horizon-german-popup.yml", ".github/qa/profile-horizon-german/build-fixture.sh",
  ".github/qa/profile-horizon-german/run-native.sh", ".github/qa/profile-horizon-german/ui.py",
  "app/src/debug/AndroidManifest.xml", "app/src/debug/java/com/beykus/beygram/ChatProfilePreviewHarnessActivity.kt",
}
assert actual == expected, actual
PY
mkdir -p built
printf 'base=%s\nqa_commit=%s\nordinary_debug_ci=%s\nordinary_synthetic_checkout=%s\nordinary_debug_artifact=%s\noriginal_apk_sha256=%s\n' \
  "$base" "$GITHUB_SHA" "$workflow" "$checkout" "$artifact" "$apk_sha" > built/receipt.txt
git ls-tree HEAD -- app/src/debug/AndroidManifest.xml \
  app/src/debug/java/com/beykus/beygram/ChatProfilePreviewHarnessActivity.kt \
  app/src/main/java/com/beykus/beygram/ui/screens/profile/ProfileAttachmentTabs.kt >> built/receipt.txt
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
printf 'build=debug only; no NDK compiler or new licensing; exact prebuilt JNI reuse; no external credentials\n' >> built/receipt.txt
env -u GH_TOKEN ./gradlew --no-daemon --no-build-cache :app:assembleDevDebug -PallowMissingTelegramCredentials=true

apk=app/build/outputs/apk/dev/debug/app-dev-debug.apk
[[ -s "$apk" ]]
cp "$apk" built/german-dev-debug.apk
"$apksigner" verify --print-certs built/german-dev-debug.apk > built/signer.txt
grep -F 'CN=Android Debug' built/signer.txt >/dev/null
(cd built && sha256sum german-dev-debug.apk > SHA256SUMS)
python3 - "$RUNNER_TEMP/exact.apk" built/german-dev-debug.apk <<'PY'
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
