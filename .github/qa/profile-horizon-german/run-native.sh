#!/usr/bin/env bash
set -euo pipefail

mkdir -p proof
cp input/{receipt.txt,SHA256SUMS,signer.txt,native-libs.txt} proof/
(cd input && sha256sum --strict -c SHA256SUMS)
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
avdmanager="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
image="system-images;android-$SDK;google_apis;x86_64"
[[ -c /dev/kvm ]]
if [[ ! -r /dev/kvm || ! -w /dev/kvm ]]; then
  sudo chgrp "$(id -gn)" /dev/kvm
  sudo chmod g+rw /dev/kvm
fi
# Non-interactive and uses only licensing already accepted on the hosted runner.
"$sdkmanager" --install emulator platform-tools "$image" </dev/null
emulator -accel-check
export ANDROID_AVD_HOME="$RUNNER_TEMP/qa-german-$SDK"
mkdir -p "$ANDROID_AVD_HOME"
timeout 45 "$avdmanager" create avd --name german --package "$image" --device pixel_2 </dev/null
emulator -avd german -no-window -no-audio -no-snapshot -no-boot-anim -accel on \
  -gpu swiftshader_indirect -port 5554 > "$RUNNER_TEMP/emulator.txt" 2>&1 &
emu=$!
export ANDROID_SERIAL=emulator-5554
cleanup() {
  timeout 12 adb logcat -d -b crash > proof/crashes.txt 2>&1 || true
  timeout 12 adb logcat -d -s 'BGProfileFixture:I' 'AndroidRuntime:E' '*:S' > proof/fixture-log.txt 2>&1 || true
  cp "$RUNNER_TEMP/emulator.txt" proof/emulator.txt || true
  kill "$emu" 2>/dev/null || true
}
trap cleanup EXIT
timeout 300 bash -c '
  while kill -0 "$1" 2>/dev/null; do
    if [[ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" == 1 ]]; then exit 0; fi
    sleep 3
  done
  exit 1
' qa-boot "$emu"
adb() { timeout 32 "$(type -P adb)" "$@"; }
[[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == "$SDK" ]]
adb root
adb wait-for-device
[[ "$(adb shell id -u | tr -d '\r')" == 0 ]]
adb shell 'iptables -I OUTPUT 1 ! -o lo -j REJECT && ip6tables -I OUTPUT 1 ! -o lo -j REJECT'
adb shell 'iptables -C OUTPUT ! -o lo -j REJECT && ip6tables -C OUTPUT ! -o lo -j REJECT'
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell wm size 640x1136
adb shell wm density 320
adb shell settings put system font_scale 1.65
adb shell settings put global animator_duration_scale 1
adb shell settings put system screen_off_timeout 600000
[[ "$(adb shell settings get system font_scale | tr -d '\r')" == 1.65 ]]
adb shell wm size > proof/display.txt
adb shell wm density >> proof/display.txt
printf 'api=%s font_scale=1.65 synthetic_group=true offline=true\n' "$SDK" >> proof/display.txt

pkg=com.beykus.beygram.dev
component="$pkg/com.beykus.beygram.GermanChatProfilePreviewHarnessActivity"
adb install -t input/german-dev-debug.apk
path="$(adb shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p')"
[[ "$path" == *.apk && "$path" != *$'\n'* ]]
expected="$(awk '{print $1}' input/SHA256SUMS)"
installed="$(adb shell sha256sum "$path" | awk '{print $1}')"
[[ "$installed" == "$expected" ]]
printf 'installed_apk_sha256=%s\n' "$installed" >> proof/receipt.txt
adb logcat -c
adb shell am start -W -n "$component" --es kind group --es locale de-DE --es mode Light \
  --ez horizon true --ez attachments true > proof/am-start.txt
[[ "$(awk '/^Status:/{print $2}' proof/am-start.txt)" == ok ]]
adb shell dumpsys activity activities > "$RUNNER_TEMP/activities.txt"
grep -Ei '(topResumedActivity|mResumedActivity|mTopResumedActivity)[[:space:]]*[:=]' "$RUNNER_TEMP/activities.txt" |
  grep -F "$component " > proof/resumed.txt

snapshot() {
  local name="$1"
  adb shell uiautomator dump /sdcard/horizon-german.xml > /dev/null
  adb exec-out cat /sdcard/horizon-german.xml > "proof/$name.xml"
  adb exec-out screencap -p > "proof/$name.png"
  python3 - "proof/$name.png" <<'PY'
from pathlib import Path
import struct
import sys
p=Path(sys.argv[1]).read_bytes()
assert len(p)>10_000 and p[:8]==b'\x89PNG\r\n\x1a\n' and p[12:16]==b'IHDR'
assert struct.unpack('>II',p[16:24])==(640,1136)
PY
}
nodes() { python3 .github/qa/profile-horizon-german/ui.py "$@"; }
tap() {
  local x y
  read -r x y <<< "$1"
  test -n "$x" && test -n "$y"
  adb shell input tap "$x" "$y"
  sleep .9
}
logs() { adb logcat -d -s 'BGProfileFixture:I' 'AndroidRuntime:E' '*:S'; }
snapshot chat-header
tap "$(nodes point proof/chat-header.xml 'Команда «Маяк»')"
sleep .8
snapshot group-german-anchor
nodes point proof/group-german-anchor.xml 'Chat öffnen' >/dev/null
anchor="$(nodes point proof/group-german-anchor.xml 'Anhänge')"
logs > proof/pre-open-log.txt
grep -F 'genuine Activity and popup parent view locale=de-DE' proof/pre-open-log.txt >/dev/null
if grep -Fq 'attachment kind=' proof/pre-open-log.txt; then exit 1; fi
tap "$anchor"
snapshot group-german-popup
# Require all five German labels as distinct live, enabled, in-bounds clickable actions.
nodes menu proof/group-german-popup.xml > proof/german-menu.tsv
media="$(awk -F'\t' '$1=="Medien"{print $2, $3}' proof/german-menu.tsv)"
logs > proof/pre-selection-log.txt
if grep -Fq 'attachment kind=' proof/pre-selection-log.txt; then exit 1; fi
tap "$media"
sleep .9
snapshot group-german-media-selected
nodes selected proof/group-german-media-selected.xml
logs > proof/after-selection-log.txt
[[ "$(grep -cF 'attachment kind=Media anchor=0 newer=false' proof/after-selection-log.txt)" == 1 ]]
if grep -Eq 'attachment kind=(Files|Links|Voice|Music)' proof/after-selection-log.txt; then exit 1; fi
adb logcat -d -b crash > proof/check-crashes.txt
if grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt; then exit 1; fi
printf 'PROFILE_GERMAN_POPUP_NATIVE_PASS api=%s labels=5 locale=de-DE viewport=640x1136 fontScale=1.65 mediaRequests=1\n' "$SDK" | tee proof/scenarios.txt
