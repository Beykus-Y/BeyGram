#!/usr/bin/env bash
set -euo pipefail

if [[ "${GITHUB_ACTIONS:-}" != true || "${RUNNER_ENVIRONMENT:-}" != github-hosted ||
      "${GITHUB_EVENT_NAME:-}" != pull_request || "${GITHUB_HEAD_REF:-}" != qa/contacts-tab-baseline-0090 ]]; then
  echo 'Use only the dedicated GitHub-hosted pull-request runner.' >&2
  exit 2
fi
expected=55bcee2f01cbe519788f098f899926702f46cd15
[[ "$(git rev-parse HEAD^1)" == "$expected" ]] || {
  echo 'DEV changed; establish a new exact source baseline before measuring.' >&2; exit 2;
}
while IFS= read -r changed; do
  case "$changed" in
    .github/workflows/contacts-tab-baseline.yml|scripts/run-contacts-tab-baseline.sh|scripts/summarize-contacts-tab-baseline.py|\
macrobenchmark/src/main/java/com/beykus/beygram/macrobenchmark/ContactsTabsBenchmark.kt|macrobenchmark/build.gradle.kts|\
app/src/devBenchmark/AndroidManifest.xml|app/src/devBenchmark/java/com/beykus/beygram/benchmarkfixture/ContactsTabBenchmarkActivity.kt) ;;
    *) echo "Unexpected difference from baseline: $changed" >&2; exit 2 ;;
  esac
done < <(git diff --name-only "$expected" HEAD)

proof="${GITHUB_WORKSPACE:?}/macrobenchmark/build/contacts-tab-baseline"
mkdir -p "$proof"
export PATH="${ANDROID_HOME:?}/emulator:$ANDROID_HOME/platform-tools:$PATH"
sdkmanager=$(find "$ANDROID_HOME/cmdline-tools" -path '*/bin/sdkmanager' | sort -V | tail -n 1)
test -x "$sdkmanager"
avdmanager="${sdkmanager%/sdkmanager}/avdmanager"
image='system-images;android-34;google_apis;x86_64'
test -w /dev/kvm || sudo chmod 666 /dev/kvm
"$sdkmanager" --install emulator platform-tools "$image" </dev/null
emulator -accel-check | tee "$proof/acceleration.txt"

if [[ -n "$(adb devices | sed '1d' | tr -d '[:space:]')" ]]; then
  echo 'Refusing to attach to a pre-existing Android target.' >&2
  exit 2
fi
export ANDROID_USER_HOME
ANDROID_USER_HOME=$(mktemp -d "${RUNNER_TEMP:?}/beygram-contacts-tab-baseline.XXXXXXXX")
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"

gradle=(./gradlew --no-daemon --no-configuration-cache --max-workers=2
  -PallowMissingTelegramCredentials=true -PtelegramApiId=0 -PtelegramApiHash=
  -PdiagnosticsApiBaseUrl=)
"${gradle[@]}" :app:assembleDevBenchmark :macrobenchmark:assembleDevBenchmark | tee "$proof/assemble.txt"
find app/build/outputs/apk macrobenchmark/build/outputs/apk -type f -name '*.apk' -print0 |
  sort -z | xargs -0r sha256sum > "$proof/apk-sha256.txt"
test -s "$proof/apk-sha256.txt"

avd=beygram_contacts_baseline
timeout 45 "$avdmanager" create avd --name "$avd" --package "$image" --device pixel_2 \
  --path "$ANDROID_AVD_HOME/$avd.avd" </dev/null | tee "$proof/avd-setup.txt"
emulator -list-avds | grep -Fx "$avd"
emulator -avd "$avd" -no-window -no-audio -no-snapshot -no-boot-anim -accel on \
  -gpu swiftshader_indirect -cores 2 -memory 2048 -port 5554 > "$proof/emulator.txt" 2>&1 &
pid=$!
trap 'adb -s emulator-5554 emu kill >/dev/null 2>&1 || kill "$pid" 2>/dev/null || true' EXIT
export ANDROID_SERIAL=emulator-5554

deadline=$((SECONDS + 210))
until [[ $(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true) == 1 ]]; do
  if ! kill -0 "$pid" 2>/dev/null || ((SECONDS >= deadline)); then
    tail -n 40 "$proof/emulator.txt" >&2
    exit 1
  fi
  sleep 2
done
# Every subsequent install/test is restricted to this sole AVD and the separate devBenchmark package.
test "$(adb devices | awk 'NR > 1 && NF {print $1, $2}')" = 'emulator-5554 device'
adb emu avd name | tr -d '\r' | grep -Fx "$avd"
adb shell input keyevent 82
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb shell cmd battery set level 100
adb shell wm size 720x1560
adb shell wm density 320
adb shell settings put system font_scale 1.0
adb shell settings put global window_animation_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell settings put global animator_duration_scale 1.0
{
  printf 'kind=synthetic-hosted-emulator-no-real-account\nsource_parent=%s\ntested_sha=%s\n' "$expected" "$(git rev-parse HEAD)"
  printf 'runner_image=%s version=%s\n' "${ImageOS:-unknown}" "${ImageVersion:-unknown}"
  printf 'sdk_image=%s emulator_gpu=swiftshader_indirect cores=2 memory_mib=2048\n' "$image"
  java -version
  # Printing -version can launch a second audio-capable qemu binary without
  # libpulse. Use the same installed SDK packages that booted the -no-audio AVD.
  emulator_revision=$(sed -n 's/^Pkg\.Revision[[:space:]]*=[[:space:]]*//p' "$ANDROID_HOME/emulator/source.properties")
  image_revision=$(sed -n 's/^Pkg\.Revision[[:space:]]*=[[:space:]]*//p' "$ANDROID_HOME/system-images/android-34/google_apis/x86_64/source.properties")
  test -n "$emulator_revision" && test -n "$image_revision" || {
    echo 'Missing SDK package revision in the isolated benchmark environment.' >&2; exit 2;
  }
  printf 'emulator_revision=%s\nsdk_image_revision=%s\n' "$emulator_revision" "$image_revision"
  adb shell getprop ro.build.fingerprint
  adb shell getprop ro.product.cpu.abilist
  adb shell wm size
  adb shell wm density
  printf 'font_scale='; adb shell settings get system font_scale
} 2>&1 | tee "$proof/provenance.txt"

instrument=com.beykus.beygram.macrobenchmark.ContactsTabsBenchmark
target=com.beykus.beygram.dev.benchmark
additional=macrobenchmark/build/outputs/connected_android_test_additional_output
results=macrobenchmark/build/outputs/androidTest-results/connected
for block in A1 A2; do
  mkdir -p "$proof/$block"
  # Clean only our newly built .benchmark target, on the isolated ephemeral AVD.
  if adb shell pm path "$target" | grep -q '^package:'; then
    adb shell pm clear "$target" | grep -Fx Success
  fi
  # The host output directories belong only to this fresh CI checkout.
  rm -rf -- "$additional" "$results"
  adb logcat -c
  sleep 10
  set +e
  "${gradle[@]}" :macrobenchmark:connectedDevBenchmarkAndroidTest \
    "-Pandroid.testInstrumentationRunnerArguments.class=$instrument" \
    "-Pandroid.testInstrumentationRunnerArguments.targetPackage=$target" \
    '-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR' \
    2>&1 | tee "$proof/$block/connected.txt"
  codes=("${PIPESTATUS[@]}")
  set -e
  adb logcat -d -v brief -s BeyGramTabRepo:I BeyGramTabUi:I '*:S' > "$proof/$block/tabs-logcat.txt"
  if [[ -d "$additional" ]]; then cp -a -- "$additional" "$proof/$block/test-output"; fi
  if [[ -d "$results" ]]; then cp -a -- "$results" "$proof/$block/test-results"; fi
  (( codes[0] == 0 && codes[1] == 0 ))
  sha256sum --check "$proof/apk-sha256.txt"
done
python3 scripts/summarize-contacts-tab-baseline.py "$proof" | tee "$proof/summary.json"
