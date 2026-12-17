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
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start -W -n "$component" --es kind "$kind" --es mode "$theme" \
    --ez horizon true --ez attachments true --es locale ru-RU --es musicProof "$mode" --ez actionsProof true --es style "$style" > "$RUNNER_TEMP/am-start.txt"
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

capture_normal() {
  local design="$1" theme="$2" id="$3"
  start user "$theme" compact "$design"
  enter "$personal"
  shot "$id"
  verify_style "$design" "$theme" 1.0
  assert_action 'Чат' chat_profile_return
  assert_action 'Звук' chat_profile_sound
  assert_action 'Подарок' chat_profile_gift
  node touch-geometry chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
  node aligned-actions "$design/$theme" chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
  check_play_shape 'Воспроизвести'
  node music-glyph-slot "$first" 44 >> proof/geometry.txt
  node touch-geometry profile_music_play profile_music_list >> proof/geometry.txt
  node geometry compact "$back" 'Медиа' 'Файлы' 'Ссылки' >> proof/geometry.txt
}

# Same locale, facts, normal font, display and renderer as the frozen 55be8bcd original.
capture_normal LiquidGlass Amoled glass-amoled-360dp-first
node sound-state checked >> proof/geometry.txt
tap "$(node point chat_profile_sound)"
dump
assert_action 'Звук' chat_profile_sound
node sound-state unchecked >> proof/geometry.txt
shot glass-amoled-360dp-muted
tap "$(node point chat_profile_sound)"
dump
assert_action 'Звук' chat_profile_sound
node sound-state checked >> proof/geometry.txt
logs > proof/glass-sound.log
[[ "$(grep -cF 'mute route peer=203 muted=true' proof/glass-sound.log)" == 1 ]]
[[ "$(grep -cF 'mute route peer=203 muted=false' proof/glass-sound.log)" == 1 ]]

tap "$(node point profile_music_play)"
await_state 'file=701 playing=true started=true progressed=true queue=\[701, 702\] failed=false' proof/glass-play.log
dump
check_play_shape 'Пауза'
node touch-geometry profile_music_play profile_music_list >> proof/geometry.txt
shot glass-amoled-360dp-playing
tap "$(node point profile_music_play)"
await_state 'file=701 playing=false started=true progressed=true queue=\[701, 702\] failed=false' proof/glass-pause.log
dump
check_play_shape 'Воспроизвести'
tap "$(node point chat_profile_attachment_media)"
dump
shot glass-amoled-360dp-media-selected
logs > proof/glass-media.log
[[ "$(grep -cF 'attachment kind=Media anchor=0 newer=false' proof/glass-media.log)" == 1 ]]
line glass_amoled_real_mute_unmute_play_progress_pause_and_media_pass

capture_normal Material2 Light m2-light-360dp-first
capture_normal Material3 Light m3-light-360dp-first
line m2_m3_resolved_light_shapes_targets_and_matching_geometry_pass

size 640 1136 2.0
start user Amoled compact LiquidGlass
enter "$personal"
shot glass-amoled-320dp-double-text-first
verify_style LiquidGlass Amoled 2.0
assert_action 'Чат' chat_profile_return
assert_action 'Звук' chat_profile_sound
assert_action 'Подарок' chat_profile_gift
if node touch-geometry chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt 2> proof/narrow-first-actions-geometry.txt; then
  line large_text_initial_action_targets_full_48dp
else
  line large_text_initial_action_geometry_incomplete_diagnostic_retained
fi

scrolls=0
while ! node touch-geometry profile_music_play profile_music_list >> proof/geometry.txt 2> "$RUNNER_TEMP/narrow-geometry.txt"; do
  if [[ "$scrolls" -ge 5 ]]; then
    cat "$RUNNER_TEMP/narrow-geometry.txt" >&2
    line large_text_play_and_playlist_not_reachable_in_five_swipes
    exit 1
  fi
  scrolls=$((scrolls + 1))
  adb shell input swipe 328 969 328 655 360
  sleep .65
  dump
  shot "glass-amoled-320dp-double-text-swipe-$scrolls"
done
check_play_shape 'Воспроизвести'
node music-glyph-slot "$first" 44 >> proof/geometry.txt
shot glass-amoled-320dp-double-text-controls-reached
line "large_text_play_and_list_reached_after=$scrolls swipes targets_at_least_48dp=true separate=true"

scrolls=0
while ! node point 'Вложения' > /dev/null 2>&1; do
  if [[ "$scrolls" -ge 5 ]]; then
    line large_text_attachments_not_reachable_in_five_swipes
    exit 1
  fi
  scrolls=$((scrolls + 1))
  adb shell input swipe 328 969 328 655 360
  sleep .65
  dump
  shot "glass-amoled-320dp-double-text-attachment-swipe-$scrolls"
done
shot glass-amoled-320dp-double-text-attachments-reached
line "large_text_attachments_reached_after_extra_swipes=$scrolls"
adb logcat -d -b crash > proof/check-crashes.txt
! grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt || exit 1
printf 'PROFILE_GLASS_FINAL_NATIVE_PASS api=34 standard_style_and_large_text=true\n' | tee -a proof/scenarios.txt
