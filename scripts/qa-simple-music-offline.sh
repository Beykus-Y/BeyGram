#!/usr/bin/env bash
set -euo pipefail
if [[ "${GITHUB_ACTIONS:-}" != true || "${RUNNER_ENVIRONMENT:-}" != github-hosted ||
      "${GITHUB_EVENT_NAME:-}" != push || "${GITHUB_REF_NAME:-}" != qa/simple-music-discovery-wave-1864 ]]; then
  echo "Simple proof requires a fresh GitHub-hosted fixture runner." >&2
  exit 2
fi
proof=app/build/simple-music-proof
mkdir -p -- "$proof"
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
sdkmanager=$(find "$ANDROID_HOME/cmdline-tools" -path '*/bin/sdkmanager' | sort -V | tail -n 1)
avdmanager="${sdkmanager%/sdkmanager}/avdmanager"
image="system-images;android-34;google_apis;x86_64"
test -n "$sdkmanager"
test -w /dev/kvm || sudo chmod 666 /dev/kvm
"$sdkmanager" --install emulator platform-tools "$image" </dev/null
emulator -accel-check
if adb devices | grep -Eq '^emulator-5554[[:space:]]'; then
  echo "Refusing to use a pre-existing Android instance." >&2
  exit 2
fi
# avdmanager and emulator otherwise use different defaults on some hosted runner images.
export ANDROID_USER_HOME
ANDROID_USER_HOME=$(mktemp -d "${RUNNER_TEMP:?}/simple-music-android.XXXXXXXX")
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p -- "$ANDROID_AVD_HOME"
avd=simple_music_fixture
timeout 45 "$avdmanager" create avd --name "$avd" --package "$image" --device pixel_2 \
  --path "$ANDROID_AVD_HOME/$avd.avd" </dev/null | tee "$proof/avd-setup.txt"
if ! emulator -list-avds | tee -a "$proof/avd-setup.txt" | grep -Fxq "$avd"; then
  echo "The Android emulator cannot locate the newly created AVD." >&2
  exit 1
fi
emulator -avd "$avd" -no-window -no-audio -no-snapshot -no-boot-anim -accel on \
  -gpu swiftshader_indirect -port 5554 > "$proof/emulator.txt" 2>&1 &
pid=$!
trap 'adb -s emulator-5554 emu kill >/dev/null 2>&1 || kill "$pid" 2>/dev/null || true' EXIT
export ANDROID_SERIAL=emulator-5554
deadline=$((SECONDS + 210))
until [[ $(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true) == 1 ]]; do
  if ! kill -0 "$pid" 2>/dev/null || ((SECONDS >= deadline)); then
    echo "The isolated Android emulator exited or did not finish booting." >&2
    tail -n 25 "$proof/emulator.txt" >&2
    exit 1
  fi
  sleep 2
done
adb emu avd name | tr -d '\r' | grep -Fx "$avd"
adb shell input keyevent 82
# No live providers, user sign-in, account data, or telemetry in this fixture.
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb shell wm size 720x1560
adb root
adb wait-for-device
test "$(adb shell id -u | tr -d '\r')" = 0
# A fresh emulator: prevent TCP/UDP/DNS over both IP families before either APK is installed.
# Loopback (guest-local only) remains usable; no host adb reverse forwarding.
adb reverse --remove-all
for cmd in iptables ip6tables; do
  adb shell "$cmd -I OUTPUT 1 ! -o lo -j DROP"
  adb shell "$cmd -C OUTPUT ! -o lo -j DROP"
  adb shell "$cmd -S OUTPUT" | tr -d '\r' | tee "$proof/$cmd-rules.txt"
  test "$(grep '^-A OUTPUT' "$proof/$cmd-rules.txt" | head -n1)" = '-A OUTPUT ! -o lo -j DROP'
done
adb shell wm density 320
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

app=app/build/outputs/apk/dev/debug/app-dev-debug.apk
testapk=app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk
sha256sum "$app" "$testapk" > "$proof/apk-sha256.txt"
printf 'tested_git_sha=%s\nsdk=%s\nrendered_size=720x1560\n' \
  "$SIMPLE_APP_SHA" "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" > "$proof/provenance.txt"
adb install -t "$app"
adb install -t "$testapk"
class=com.beykus.beygram.ui.screens.music.SimpleMusicRouteNativeTest
failed=0
for method in knownArtistDiscovery knownArtistDiscoveryLargeText waveActionWithNoTracksIsExplicitAndSingleWhileStarting; do
  if [[ "$method" == *LargeText || "$method" == waveAction* ]]; then
    adb shell wm density 360
    adb shell settings put system font_scale 2.0
  fi
  { adb shell wm size; adb shell wm density; adb shell settings get system font_scale; } > "$proof/$method-display.txt"
  if ! timeout 90 adb shell am instrument -w -e class "$class#$method" \
    com.beykus.beygram.dev.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$proof/$method.txt" ||
    ! grep -Fx 'OK (1 test)' "$proof/$method.txt"; then
    failed=1
  fi
done
for name in simple-known-artists simple-known-artists-scale2 simple-wave-control-scale2; do
  if ! adb exec-out run-as com.beykus.beygram.dev cat "cache/$name.png" > "$proof/$name.png"; then
    rm -f -- "$proof/$name.png"
    failed=1
    continue
  fi
  if ! python3 - "$proof/$name.png" <<'PY'
import struct
import sys
from pathlib import Path

data = Path(sys.argv[1]).read_bytes()
assert len(data) > 10000 and data[:8] == b"\x89PNG\r\n\x1a\n", "missing or invalid screenshot"
assert struct.unpack(">II", data[16:24]) == (720, 1560), "unexpected screenshot dimensions"
PY
  then
    rm -f -- "$proof/$name.png"
    failed=1
  fi
done
exit "$failed"
