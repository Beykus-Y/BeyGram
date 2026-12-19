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
candidate='a234d1d5fcd48439330cf2481f0a21c8c28c3c26'
candidate_ref='refs/heads/perf/0090-contacts-tab-reentry'
product=(
  app/src/main/java/com/beykus/beygram/BeyGramApp.kt
  app/src/main/java/com/beykus/beygram/ui/screens/contacts/ContactsScreen.kt
  app/src/main/java/com/beykus/beygram/ui/screens/contacts/ContactsScreenState.kt
  app/src/test/java/com/beykus/beygram/ui/screens/contacts/ContactsScreenStateTest.kt
)
git fetch --no-tags --depth=4 origin "$candidate_ref"
[[ $(git rev-parse FETCH_HEAD) == "$candidate" ]]
git merge-base --is-ancestor "$expected" "$candidate"
diff -u <(printf '%s\n' "${product[@]}" | LC_ALL=C sort) \
  <(git diff --name-only "$expected" "$candidate" | LC_ALL=C sort)
git diff --binary "$expected" "$candidate" > "$proof/exact-candidate.diff"

scope=${CONTACTS_QA_SCOPE:-pair}
[[ "$scope" == pair || "$scope" == owner-mutation || "$scope" == cold-predraw || "$scope" == owner-dialog ]]
pinned=$(mktemp -d "$RUNNER_TEMP/contacts-pinned-apks.XXXXXXXX")
app_apk=app/build/outputs/apk/dev/benchmark/app-dev-benchmark.apk
test_apk=macrobenchmark/build/outputs/apk/dev/benchmark/macrobenchmark-dev-benchmark.apk
git diff --exit-code "$expected" -- "${product[@]}"
variants=(B test)
build_candidate=(:app:assembleDevBenchmark)
if [[ "$scope" != owner-mutation ]]; then
  "${gradle[@]}" :app:assembleDevBenchmark :macrobenchmark:assembleDevBenchmark | tee "$proof/assemble-A-and-tests.txt"
  install -m 0444 "$app_apk" "$pinned/A.apk"
  install -m 0444 "$test_apk" "$pinned/test.apk"
  variants=(A B test)
else
  build_candidate+=(:macrobenchmark:assembleDevBenchmark)
fi
git restore --source="$candidate" --staged --worktree -- "${product[@]}"
git diff --exit-code "$candidate" -- "${product[@]}"
git diff --exit-code HEAD -- .github scripts macrobenchmark app/src/devBenchmark
"${gradle[@]}" "${build_candidate[@]}" | tee "$proof/assemble-B.txt"
install -m 0444 "$app_apk" "$pinned/B.apk"
if [[ "$scope" == owner-mutation ]]; then install -m 0444 "$test_apk" "$pinned/test.apk"; fi
git restore --source="$expected" --staged --worktree -- "${product[@]}"
git diff --exit-code HEAD
(cd "$pinned"; sha256sum "${variants[@]/%/.apk}") | tee "$proof/apk-sha256.txt"
[[ $(cut -d' ' -f1 "$proof/apk-sha256.txt" | sort -u | wc -l) == "${#variants[@]}" ]]

target=com.beykus.beygram.dev.benchmark
test_package=com.beykus.beygram.macrobenchmark
apkanalyzer="${sdkmanager%/sdkmanager}/apkanalyzer"
signer=$(find "$ANDROID_HOME/build-tools" -type f -name apksigner | sort -V | tail -n 1)
test -x "$apkanalyzer" && test -x "$signer"
for variant in "${variants[@]}"; do
  "$apkanalyzer" manifest application-id "$pinned/$variant.apk" | tee "$proof/$variant-apk-id.txt"
  if [[ "$variant" != test ]]; then
    "$apkanalyzer" manifest version-code "$pinned/$variant.apk" | tee "$proof/$variant-apk-version.txt"
    "$apkanalyzer" manifest version-name "$pinned/$variant.apk" | tee -a "$proof/$variant-apk-version.txt"
  fi
  "$signer" verify --print-certs "$pinned/$variant.apk" > "$proof/$variant-apk-signature.txt"
  printf '%s signer: ' "$variant"; grep 'certificate SHA-256 digest:' "$proof/$variant-apk-signature.txt"
done
test "$(cat "$proof/B-apk-id.txt")" = "$target"
test "$(cat "$proof/test-apk-id.txt")" = "$test_package"
if [[ "$scope" != owner-mutation ]]; then
  test "$(cat "$proof/A-apk-id.txt")" = "$target"
  cmp "$proof/A-apk-version.txt" "$proof/B-apk-version.txt"
  diff -u <(grep 'certificate SHA-256 digest:' "$proof/A-apk-signature.txt") \
          <(grep 'certificate SHA-256 digest:' "$proof/B-apk-signature.txt")
fi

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
  printf 'candidate_sha=%s\nqa_scope=%s\n' "$candidate" "$scope"
  case "$scope" in
    owner-dialog) printf 'comparison_order=baseline-editor,fixed-editor,final-route-smoke\n' ;;
    pair|cold-predraw) printf 'comparison_order=A1,B1,B2,A2\n' ;;
  esac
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
runner="$test_package/androidx.test.runner.AndroidJUnitRunner"
device_media="/sdcard/Android/media/$test_package"
adb install -r -t "$pinned/test.apk" | tee "$proof/install-test.txt"
adb shell pm list instrumentation | tr -d '\r' | grep -F "$runner (target=$test_package)" | tee "$proof/instrumentation.txt"

verify_installed() {
  local package=$1 variant=$2 result=$3 path expected_hash installed_hash
  path=$(adb shell pm path "$package" | tr -d '\r')
  [[ "$path" =~ ^package:/data/app/[a-zA-Z0-9_./~+=-]+/base\.apk$ ]]
  expected_hash=$(sha256sum "$pinned/$variant.apk" | cut -d' ' -f1)
  installed_hash=$(adb shell sha256sum "${path#package:}" | tr -d '\r' | cut -d' ' -f1)
  printf '%s variant=%s installed=%s expected=%s\n' "$package" "$variant" "$installed_hash" "$expected_hash" | tee -a "$result"
  [[ "$expected_hash" == "$installed_hash" ]]
}

run_block() {
  local name=$1 variant=$2 selectors=$3 count=$4 frames=$5 block="$proof/$1" src remote
  local -a codes options
  mkdir -p "$block/test-output"
  src="$expected"; if [[ "$variant" == B ]]; then src="$candidate"; fi
  printf 'block=%s\nproduct_sha=%s\nqa_sha=%s\n' "$name" "$src" "$(git rev-parse HEAD)" | tee "$block/source.txt"
  (cd "$pinned"; sha256sum --check "$proof/apk-sha256.txt")
  adb install -r -t "$pinned/$variant.apk" | tee "$block/install.txt"
  verify_installed "$target" "$variant" "$block/installed-apks.txt"
  verify_installed "$test_package" test "$block/installed-apks.txt"
  # Exactly one offline AVD, exact separate benchmark application ID, no real data.
  adb shell pm clear "$target" | tr -d '\r' | grep -Fx Success
  adb shell am force-stop "$test_package"
  adb logcat -c
  sleep 10
  remote="$device_media/contacts-$name"
  options=(-e class "$selectors" -e targetPackage "$target" -e additionalTestOutputDir "$remote"
    -e androidx.benchmark.output.enable true)
  if [[ "$frames" == yes ]]; then options+=(-e androidx.benchmark.suppressErrors EMULATOR); fi
  set +e
  adb shell am instrument -w -r "${options[@]}" "$runner" 2>&1 | tee "$block/connected.txt"
  codes=("${PIPESTATUS[@]}")
  set -e
  adb logcat -d -v brief -s BeyGramTabRepo:I BeyGramTabUi:I '*:S' > "$block/tabs-logcat.txt"
  grep -E 'functional=|candidate=|ownerOperation=|sample=invalid' "$block/tabs-logcat.txt" || true
  adb shell dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp' > "$block/last-focus.txt" || true
  adb exec-out screencap -p > "$block/last-display.png" || true
  adb pull "$remote/." "$block/test-output/" || true
  # Prove Android did not reinstall a different APK mid-block, including the shared test runner.
  verify_installed "$target" "$variant" "$block/installed-apks.txt"
  verify_installed "$test_package" test "$block/installed-apks.txt"
  (( codes[0] == 0 && codes[1] == 0 ))
  tr -d '\r' < "$block/connected.txt" | grep -Ex "OK \($count tests?\)"
  if [[ "$frames" == yes ]]; then
    find "$block/test-output" -type f -name '*benchmarkData.json' | grep -q .
  fi
}

if [[ "$scope" == owner-mutation ]]; then
  run_block candidate-regressions B "$instrument#sameSlotReauthRejectsLateMutationRefresh" 1 no
  regressions="$proof/candidate-regressions/tabs-logcat.txt"
  grep -E 'candidate=|ownerOperation=|case=ownerMutation' "$regressions"
  [[ $(grep -c 'candidate=ownerMutation outcome=pass' "$regressions") == 1 ]]
  [[ $(grep -Ec 'case=ownerMutation request=[0-9]+ event=start' "$regressions") == 2 ]]
  [[ $(grep -Ec 'case=ownerMutation request=[0-9]+ event=ready' "$regressions") == 2 ]]
  for event in signedOut reusedLegacy deliveredLate; do
    [[ $(grep -c "ownerOperation=add state=$event" "$regressions") == 1 ]]
  done
  find "$proof/candidate-regressions/test-output" -type f -name 'contacts-route-ownerMutation-before-submit.xml' | grep -q .
  find "$proof/candidate-regressions/test-output" -type f -name 'contacts-route-ownerMutation.png' | grep -q .
  exit 0
fi

if [[ "$scope" == owner-dialog ]]; then
  run_block baseline-editor A "$instrument#observeBaselineDialogAfterSameSlotReuse" 1 no
  run_block fixed-editor B "$instrument#sameSlotReauthRejectsLateMutationRefresh" 1 no
  run_block final-route-smoke B "$instrument#routeSmoke" 1 no
  cmp "$proof/fixed-editor/installed-apks.txt" "$proof/final-route-smoke/installed-apks.txt"

  baseline="$proof/baseline-editor/tabs-logcat.txt"
  fixed="$proof/fixed-editor/tabs-logcat.txt"
  smoke="$proof/final-route-smoke/tabs-logcat.txt"
  grep -E 'baselineOwnerMutation|ownerOperation=|case=ownerMutation' "$baseline"
  grep -E 'candidate=|ownerOperation=|case=ownerMutation' "$fixed"
  grep -E 'smoke=|case=routeSmoke' "$smoke"
  [[ $(grep -c 'baselineOwnerMutation outcome=pass' "$baseline") == 1 ]]
  [[ $(grep -c 'candidate=ownerMutation outcome=pass' "$fixed") == 1 ]]
  [[ $(grep -Ec 'case=ownerMutation request=[0-9]+ event=start' "$fixed") == 2 ]]
  [[ $(grep -Ec 'case=ownerMutation request=[0-9]+ event=ready' "$fixed") == 2 ]]
  for log in "$baseline" "$fixed"; do
    for event in signedOut reusedLegacy deliveredLate; do
      [[ $(grep -c "ownerOperation=add state=$event" "$log") == 1 ]]
    done
  done
  find "$proof/baseline-editor/test-output" -type f -name 'contacts-route-ownerMutation-baseline-terminal.png' | grep -q .
  find "$proof/fixed-editor/test-output" -type f -name 'contacts-route-ownerMutation.png' | grep -q .

  [[ $(grep -c 'smoke=cold visit=0 outcome=pass' "$smoke") == 1 ]]
  [[ $(grep -c 'smoke=warm visit=[123] outcome=pass' "$smoke") == 3 ]]
  [[ $(grep -Ec 'case=routeSmoke request=[0-9]+ event=start' "$smoke") == 1 ]]
  [[ $(grep -Ec 'case=routeSmoke request=[0-9]+ event=ready' "$smoke") == 1 ]]
  exit 0
fi

if [[ "$scope" == cold-predraw ]]; then
  for block in A1 B1 B2 A2; do
    run_block "$block" "${block:0:1}" "$instrument#coldContactsPreDraw" 1 no
  done
  cmp "$proof/A1/installed-apks.txt" "$proof/A2/installed-apks.txt"
  cmp "$proof/B1/installed-apks.txt" "$proof/B2/installed-apks.txt"
  python3 scripts/summarize-contacts-tab-baseline.py "$proof" --cold-predraw | tee "$proof/summary.json"
  exit 0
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
for block in A1 B1 B2 A2; do
  run_block "$block" "${block:0:1}" "$test_filter" 6 yes
done
cmp "$proof/A1/installed-apks.txt" "$proof/A2/installed-apks.txt"
cmp "$proof/B1/installed-apks.txt" "$proof/B2/installed-apks.txt"
python3 scripts/summarize-contacts-tab-baseline.py "$proof" --paired | tee "$proof/summary.json"

# Candidate-only behavior checks, separate from the measured blocks and their raw traces.
extra=(
  "$instrument#sameSlotReauthRejectsLateOpen"
  "$instrument#sameSlotReauthRejectsLateMutationRefresh"
  "$instrument#emptySnapshotSurvivesFailedSilentRevalidation"
  "$instrument#coveringWithChatAndBackKeepsFreshContacts"
)
extra_filter=$(IFS=,; echo "${extra[*]}")
run_block candidate-regressions B "$extra_filter" 4 no
regressions="$proof/candidate-regressions/tabs-logcat.txt"
grep -E 'candidate=|ownerOperation=|case=(ownerOpen|ownerMutation|staleEmpty|overlayBack)' "$regressions"
for flag in ownerOpen ownerMutation emptyFresh emptyStale overlayBack; do
  [[ $(grep -c "candidate=$flag outcome=pass" "$regressions") == 1 ]]
done
for operation in open add; do
  for event in signedOut reusedLegacy deliveredLate; do
    [[ $(grep -c "ownerOperation=$operation state=$event" "$regressions") == 1 ]]
  done
done
for pair in ownerOpen:2 ownerMutation:2 staleEmpty:2 overlayBack:1; do
  case_name=${pair%:*}
  [[ $(grep -Ec "case=$case_name request=[0-9]+ event=start" "$regressions") == "${pair#*:}" ]]
done
