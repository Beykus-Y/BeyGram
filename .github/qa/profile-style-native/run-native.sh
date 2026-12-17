#!/usr/bin/env bash
set -euo pipefail

mkdir -p proof
[[ "$SDK" == 34 ]]
test -s "$MUSIC_APK_DIR/candidate.apk"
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
export ANDROID_AVD_HOME="$RUNNER_TEMP/qa-profile-music-$SDK"
mkdir -p "$ANDROID_AVD_HOME"
timeout 45 "$avdmanager" create avd --name music --package "$image" --device pixel_2 </dev/null
emulator -avd music -no-window -no-audio -no-snapshot -no-boot-anim -accel on \
  -gpu swiftshader_indirect -port 5554 > "$RUNNER_TEMP/emulator.txt" 2>&1 &
emu=$!
export ANDROID_SERIAL=emulator-5554
cleanup() {
  timeout 12 adb logcat -d -b crash > proof/crashes.txt 2>&1 || true
  timeout 12 adb logcat -d -s 'BGProfileFixture:I' 'BGProfileMusicFixture:I' 'BGProfileActionFixture:I' 'AndroidRuntime:E' '*:S' > proof/fixture-log.txt 2>&1 || true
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
adb shell settings put system screen_off_timeout 600000
adb shell settings put global animator_duration_scale 1
pkg=com.beykus.beygram.dev
component="$pkg/com.beykus.beygram.ChatProfilePreviewHarnessActivity"
# Install only after the guest's first display and font configuration has settled.
adb shell dumpsys SurfaceFlinger > "$RUNNER_TEMP/surface.txt"
grep -im1 'SwiftShader' "$RUNNER_TEMP/surface.txt" >> proof/source.txt

width=720 height=1560
xml="$RUNNER_TEMP/music.xml"
personal='Лена Волкова'
first='Огни маяка над ночным морем — длинная версия'
second='Последний свет на берегу'
back='chat_profile_return'
logs() { adb logcat -d -s 'BGProfileFixture:I' 'BGProfileMusicFixture:I' 'BGProfileActionFixture:I' 'AndroidRuntime:E' '*:S'; }
line() { printf '%s\n' "$*" >> proof/scenarios.txt; }
size() {
  width="$1"; height="$2"
  adb shell wm size "${width}x${height}"
  adb shell wm density 320
  adb shell settings put system font_scale "$3"
  test "$(adb shell settings get system font_scale | tr -d '\r')" = "$3"
  sleep 2.5
}
dump() {
  adb shell uiautomator dump /sdcard/music-window.xml >/dev/null
  adb exec-out cat /sdcard/music-window.xml > "$xml"
  test -s "$xml"
}
node() { python3 .github/qa/profile-style-native/ui.py "$xml" "$width" "$height" "$@"; }
tap() {
  local x y
  read -r x y <<< "$1"
  test -n "$x"; test -n "$y"
  adb shell input tap "$x" "$y"
  sleep .8
}
shot() {
  local n="$1"
  adb exec-out screencap -p > "proof/$n.png"
  cp "$xml" "proof/$n.xml"
  python3 - "proof/$n.png" "$width" "$height" <<'PY'
import pathlib,struct,sys
buf=pathlib.Path(sys.argv[1]).read_bytes()
assert buf[:8]==b'\x89PNG\r\n\x1a\n' and buf[12:16]==b'IHDR' and len(buf)>10_000
assert struct.unpack('>II',buf[16:24])==(int(sys.argv[2]),int(sys.argv[3]))
PY
}
start() {
  local kind="$1" theme="$2" mode="$3" style="$4" wait
  shift 4
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start -W -n "$component" --es kind "$kind" --es mode "$theme" \
    --ez horizon true --ez attachments true --es locale ru-RU --es musicProof "$mode" --ez actionsProof true --es style "$style" "$@" > "$RUNNER_TEMP/am-start.txt"
  test "$(awk '/^Status:/{print $2}' "$RUNNER_TEMP/am-start.txt")" = ok
  for wait in 1 2 3 4; do
    adb shell dumpsys activity activities > "$RUNNER_TEMP/resumed.txt"
    if grep -Ei '(topResumedActivity|mResumedActivity|mTopResumedActivity)[[:space:]]*[:=]' "$RUNNER_TEMP/resumed.txt" |
      grep -F "$component " >> proof/resumed.txt; then break; fi
    sleep .5
  done
  [[ "$wait" != 4 ]] || grep -Ei '(topResumedActivity|mResumedActivity|mTopResumedActivity)[[:space:]]*[:=]' \
    "$RUNNER_TEMP/resumed.txt" | grep -F "$component " >/dev/null
  sleep .75
  dump
}
enter() {
  tap "$(node point "$1")"
  sleep 1
  dump
  logs > "$RUNNER_TEMP/fixture.txt"
  grep -F 'offline mode=' "$RUNNER_TEMP/fixture.txt" >/dev/null
  ! grep -Eq 'FATAL EXCEPTION|file=(701|702) playing=true|attachment kind=' "$RUNNER_TEMP/fixture.txt" || exit 1
}
await_state() {
  local expr="$1" destination="$2" n
  for n in {1..18}; do
    logs > "$destination"
    if grep -E "$expr" "$destination" >/dev/null; then return; fi
    sleep .55
  done
  echo "Timed out waiting for real player state: $expr" >&2
  return 1
}
check_play_shape() {
  node wanted "$1" profile_music_play
  node point profile_music_list >/dev/null
}
size 720 1560 1.0
adb install -t "$MUSIC_APK_DIR/candidate.apk"
expected="$(sha256sum "$MUSIC_APK_DIR/candidate.apk" | awk '{print $1}')"
path="$(adb shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p')"
[[ "$path" == *.apk && "$path" != *$'\n'* ]]
[[ "$(adb shell sha256sum "$path" | awk '{print $1}')" == "$expected" ]]
printf 'api=34 candidate_installed_sha256=%s fixture=synthetic_local_pcm_no_network\n' "$expected" >> proof/source.txt

assert_action() { node wanted "$1" "$2"; }
assert_not_running() {
  logs > "$RUNNER_TEMP/style-owner.txt"
  ! grep -Eq 'FATAL EXCEPTION|file=(701|702) playing=true|attachment kind=' "$RUNNER_TEMP/style-owner.txt" || exit 1
}
verify_style() {
  logs > "$RUNNER_TEMP/style-owner.txt"
  grep -F "resolved=$1 brightness=$2 fontScale=$3" "$RUNNER_TEMP/style-owner.txt" >/dev/null
}

artist='Полярная станция и ансамбль северных ветров'
about_defect=0
more='Показать ещё'
less='Свернуть'
about_start='Дизайн и короткие записки о путешествиях.'
size 640 1136 2.0
start user Amoled compact LiquidGlass
enter "$personal"
verify_style LiquidGlass Amoled 2.0
shot about-320-expanded
node fixed-toolbar "$personal" expanded >> proof/toolbar-reference.txt

for delta in 102 126; do
  if [[ "$delta" == 102 ]]; then phase=wholly-cropped; else phase=partially-cropped; fi
  adb shell input swipe 328 969 328 "$((969-delta))" 380
  sleep .65
  dump
  shot "about-320-$phase"
  if ! node about-hidden "$phase" | tee -a proof/about-crop.txt; then about_defect=1; fi
done
line about_two_actual_bottom_crop_originals_retained

seek_label() {
  local label="$1" name="$2" step
  for step in 0 1 2 3 4 5; do
    if node about-button "$label" > /dev/null 2>&1; then return 0; fi
    if [[ "$step" == 5 ]]; then break; fi
    adb shell input swipe 328 969 328 823 380
    sleep .65
    dump
    shot "$name-search-$((step+1))"
  done
  return 1
}
if seek_label "$more" about-320-restoring; then
  shot about-320-restored-collapsed
  node about-button "$more" >> proof/about-controls.txt
  if ! node bounds-text "$about_start" >> proof/about-controls.txt; then
    about_defect=1; line FAIL_about_body_not_readable_before_click
  fi
  tap "$(node about-button "$more" point)"
  dump
  shot about-320-expanded-by-tap
  if ! node bounds-text "$about_start" >> proof/about-controls.txt; then
    about_defect=1; line FAIL_expanded_about_body_not_readable
  fi
  if seek_label "$less" about-320-expanded; then
    shot about-320-expanded-less-ready
    node about-button "$less" >> proof/about-controls.txt
    node absent "$more"
    tap "$(node about-button "$less" point)"
    dump
    shot about-320-collapsed-by-tap
    if seek_label "$more" about-320-collapsed; then
      shot about-320-collapsed-restored
      node about-button "$more" >> proof/about-controls.txt
      node absent "$less"
      if python3 - proof/about-controls.txt <<'PY'
import ast,sys
frames=[ast.literal_eval(s.split("=",1)[1]) for s in open(sys.argv[1],encoding="utf-8") if s.startswith("text_geometry=")]
assert len(frames)==2 and frames[1][3]-frames[1][1] >= frames[0][3]-frames[0][1]+16, frames
print("About text visibly expands within the captured viewport",frames)
PY
      then
        line actual_about_expand_collapse_and_restored_48dp_pass
      else
        about_defect=1; line FAIL_about_actual_text_geometry_did_not_expand
      fi
    else
      about_defect=1; line FAIL_collapsed_about_control_did_not_return
    fi
  else
    about_defect=1; line FAIL_actual_about_did_not_expand_to_labeled_collapse
  fi
else
  about_defect=1; line FAIL_about_button_did_not_restore_from_clip
fi

size 720 1560 1.0
start user Amoled compact LiquidGlass
enter "$personal"
shot glass-amoled-360dp-first
verify_style LiquidGlass Amoled 1.0
node point "$personal" >/dev/null
node aligned-actions LiquidGlass/Amoled chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
node counts chat_profile_attachment_media chat_profile_attachment_files chat_profile_attachment_links >> proof/geometry.txt
line matched_360_full_original_retained

adb logcat -d -b crash > proof/check-crashes.txt
! grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt || exit 1
[[ "$about_defect" == 0 ]] || exit 1
printf 'PROFILE_ABOUT_CLIP_NATIVE_PASS api=34 hidden_whole_and_partial_then_48dp_real_expand_collapse=true\n' | tee -a proof/scenarios.txt
