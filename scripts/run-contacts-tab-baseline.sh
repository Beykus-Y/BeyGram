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
    .github/workflows/contacts-tab-baseline.yml|scripts/run-contacts-tab-baseline.sh|scripts/summarize-contacts-tab-baseline.py|scripts/test_macrobenchmark_infrastructure.py|\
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
mode="${CONTACTS_QA_MODE:-aa}"
if [[ "$mode" == smoke ]]; then
  mkdir -p "$proof/smoke"
  adb logcat -c
  set +e
  "${gradle[@]}" :macrobenchmark:connectedDevBenchmarkAndroidTest \
    "-Pandroid.testInstrumentationRunnerArguments.class=$instrument#routeSmoke" \
    "-Pandroid.testInstrumentationRunnerArguments.targetPackage=$target" \
    2>&1 | tee "$proof/smoke/connected.txt"
  codes=("${PIPESTATUS[@]}")
  set -e
  adb logcat -d -v brief -s BeyGramTabRepo:I BeyGramTabUi:I ActivityTaskManager:I AndroidRuntime:E '*:S' > "$proof/smoke/tabs-logcat.txt"
  if [[ -d "$additional" ]]; then cp -a -- "$additional" "$proof/smoke/test-output"; fi
  if [[ -d "$results" ]]; then cp -a -- "$results" "$proof/smoke/test-results"; fi
  # The fixture and device are isolated and contain only generated local data.
  adb exec-out screencap -p > "$proof/smoke/last-display.png" || true
  adb shell dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp' > "$proof/smoke/last-focus.txt" || true
  grep -E 'smoke=|case=routeSmoke' "$proof/smoke/tabs-logcat.txt" || true
  (( codes[0] == 0 && codes[1] == 0 ))
  [[ $(grep -c 'smoke=cold visit=0 outcome=pass' "$proof/smoke/tabs-logcat.txt") == 1 ]]
  [[ $(grep -c 'smoke=warm visit=[123] outcome=pass' "$proof/smoke/tabs-logcat.txt") == 3 ]]
  for request in 1 2 3 4; do
    for event in start ready; do
      [[ $(grep -c "case=routeSmoke request=$request event=$event" "$proof/smoke/tabs-logcat.txt") == 1 ]]
    done
  done
  [[ $(grep -Ec 'case=routeSmoke request=[0-9]+ event=start' "$proof/smoke/tabs-logcat.txt") == 4 ]]
  # The functional smoke must leave hierarchy + full-size screenshot at every successful visit.
  for stage in cold0 warm1 warm2 warm3; do
    find "$proof/smoke/test-output" -type f -name "contacts-route-$stage.xml" | grep -q .
    find "$proof/smoke/test-output" -type f -name "contacts-route-$stage.png" | grep -q .
  done
  sha256sum --check "$proof/apk-sha256.txt"
  exit 0
fi
[[ "$mode" == aa || "$mode" == ab ]]
blocks=(A1 A2)
candidate=''
if [[ "$mode" == ab ]]; then
  candidate='c0500e02c17d7c9217d4cbde8b242a2a643a9298'
  candidate_ref='refs/heads/perf/0090-contacts-tab-reentry'
  product=(
    app/src/main/java/com/beykus/beygram/BeyGramApp.kt
    app/src/main/java/com/beykus/beygram/ui/screens/contacts/ContactsScreen.kt
    app/src/main/java/com/beykus/beygram/ui/screens/contacts/ContactsScreenState.kt
    app/src/test/java/com/beykus/beygram/ui/screens/contacts/ContactsScreenStateTest.kt
  )
  # Reviewed same-repo ref; abort if anything moves or changes outside the exact four known files.
  git fetch --no-tags --depth=3 origin "$candidate_ref"
  [[ $(git rev-parse FETCH_HEAD) == "$candidate" ]]
  git merge-base --is-ancestor "$expected" "$candidate"
  diff -u <(printf '%s\n' "${product[@]}" | LC_ALL=C sort) \
    <(git diff --name-only "$expected" "$candidate" | LC_ALL=C sort)
  git diff --binary "$expected" "$candidate" > "$proof/exact-candidate.diff"
  printf 'candidate_sha=%s\ncomparison_order=A1,B1,B2,A2\n' "$candidate" | tee -a "$proof/provenance.txt"
  blocks=(A1 B1 B2 A2)
fi
tests=(
  "$instrument#firstContacts"
  "$instrument#warmReturnToContacts"
  "$instrument#productionContactsStateDoesNotCrossAccountScope"
  "$instrument#leavingDuringFirstLoadAllowsNextVisitToComplete"
  "$instrument#explicitRetryAfterFirstLoadError"
  "$instrument#warmReturnPreservesScrollAndBack"
)
test_filter=$(IFS=,; echo "${tests[*]}")
for block in "${blocks[@]}"; do
  mkdir -p "$proof/$block"
  source="$expected"
  if [[ "$mode" == ab ]]; then
    case "$block" in
      B1) git restore --source="$candidate" --staged --worktree -- "${product[@]}" ;;
      A2) git restore --source="$expected" --staged --worktree -- "${product[@]}" ;;
    esac
    if [[ "$block" == B* ]]; then source="$candidate"; fi
    git diff --exit-code "$source" -- "${product[@]}"
    git diff --exit-code HEAD -- .github scripts macrobenchmark app/src/devBenchmark
  fi
  printf 'block=%s\nproduct_sha=%s\nqa_sha=%s\n' "$block" "$source" "$(git rev-parse HEAD)" | tee "$proof/$block/source.txt"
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
    "-Pandroid.testInstrumentationRunnerArguments.class=$test_filter" \
    "-Pandroid.testInstrumentationRunnerArguments.targetPackage=$target" \
    '-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR' \
    2>&1 | tee "$proof/$block/connected.txt"
  codes=("${PIPESTATUS[@]}")
  set -e
  adb logcat -d -v brief -s BeyGramTabRepo:I BeyGramTabUi:I '*:S' > "$proof/$block/tabs-logcat.txt"
  grep -E 'functional=|sample=invalid' "$proof/$block/tabs-logcat.txt" || true
  adb shell dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp' > "$proof/$block/last-focus.txt" || true
  adb exec-out screencap -p > "$proof/$block/last-display.png" || true
  if [[ -d "$additional" ]]; then cp -a -- "$additional" "$proof/$block/test-output"; fi
  if [[ -d "$results" ]]; then cp -a -- "$results" "$proof/$block/test-results"; fi
  (( codes[0] == 0 && codes[1] == 0 ))
  while IFS= read -r -d '' apk; do
    sha256sum "$apk"
  done < <(find app/build/outputs/apk macrobenchmark/build/outputs/apk -type f -name '*.apk' -print0 | sort -z) > "$proof/$block/apk-sha256.txt"
  test -s "$proof/$block/apk-sha256.txt"
  grep 'macrobenchmark/' "$proof/$block/apk-sha256.txt" > "$proof/$block/test-apk-sha256.txt"
  if [[ "$mode" == aa ]]; then sha256sum --check "$proof/apk-sha256.txt"; fi
  if [[ "$block" == B2 ]]; then
    cmp "$proof/B1/apk-sha256.txt" "$proof/B2/apk-sha256.txt"
    cmp "$proof/A1/test-apk-sha256.txt" "$proof/B1/test-apk-sha256.txt"
  fi
done
if [[ "$mode" == aa ]]; then
  python3 scripts/summarize-contacts-tab-baseline.py "$proof" --expect-baseline-reloads | tee "$proof/summary.json"
  exit 0
fi
cmp "$proof/A1/apk-sha256.txt" "$proof/A2/apk-sha256.txt"
python3 scripts/summarize-contacts-tab-baseline.py "$proof" --paired | tee "$proof/summary.json"

# Candidate-only behavior checks, separate from the measured blocks and their raw traces.
mkdir -p "$proof/candidate-regressions"
git restore --source="$candidate" --staged --worktree -- "${product[@]}"
git diff --exit-code "$candidate" -- "${product[@]}"
extra=(
  "$instrument#sameSlotReauthRejectsLateOpen"
  "$instrument#sameSlotReauthRejectsLateMutationRefresh"
  "$instrument#emptySnapshotSurvivesFailedSilentRevalidation"
  "$instrument#coveringWithChatAndBackKeepsFreshContacts"
)
extra_filter=$(IFS=,; echo "${extra[*]}")
adb shell pm clear "$target" | grep -Fx Success
rm -rf -- "$additional" "$results"
adb logcat -c
set +e
"${gradle[@]}" :macrobenchmark:connectedDevBenchmarkAndroidTest \
  "-Pandroid.testInstrumentationRunnerArguments.class=$extra_filter" \
  "-Pandroid.testInstrumentationRunnerArguments.targetPackage=$target" \
  2>&1 | tee "$proof/candidate-regressions/connected.txt"
codes=("${PIPESTATUS[@]}")
set -e
adb logcat -d -v brief -s BeyGramTabRepo:I BeyGramTabUi:I '*:S' > "$proof/candidate-regressions/tabs-logcat.txt"
if [[ -d "$additional" ]]; then cp -a -- "$additional" "$proof/candidate-regressions/test-output"; fi
if [[ -d "$results" ]]; then cp -a -- "$results" "$proof/candidate-regressions/test-results"; fi
grep -E 'candidate=|ownerOperation=|case=(ownerOpen|ownerMutation|staleEmpty|overlayBack)' "$proof/candidate-regressions/tabs-logcat.txt" || true
(( codes[0] == 0 && codes[1] == 0 ))
for flag in ownerOpen ownerMutation emptyFresh emptyStale overlayBack; do
  [[ $(grep -c "candidate=$flag outcome=pass" "$proof/candidate-regressions/tabs-logcat.txt") == 1 ]]
done
for operation in open add; do
  for event in signedOut reusedLegacy deliveredLate; do
    [[ $(grep -c "ownerOperation=$operation state=$event" "$proof/candidate-regressions/tabs-logcat.txt") == 1 ]]
  done
done
for pair in ownerOpen:2 ownerMutation:2 staleEmpty:2 overlayBack:1; do
  case_name=${pair%:*}
  [[ $(grep -Ec "case=$case_name request=[0-9]+ event=start" "$proof/candidate-regressions/tabs-logcat.txt") == "${pair#*:}" ]]
done
"${gradle[@]}" :app:testDevDebugUnitTest --tests 'com.beykus.beygram.ui.screens.contacts.ContactsScreenStateTest' \
   | tee "$proof/candidate-regressions/unit-tests.txt"
