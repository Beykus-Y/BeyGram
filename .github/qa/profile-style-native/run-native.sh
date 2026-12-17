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
more='Дополнительные действия'
secret='Начать секретный чат'
secret_title='Начать секретный чат?'
about_start='Дизайн и короткие записки о путешествиях.'
phone='+1 202 555 0146'
back='chat_profile_return'

scroll_until() {
  local amount="$1" frame="$2" checks="$3" i=0
  until "$checks"; do
    if [[ "$i" -ge "$amount" ]]; then line "$frame unable_to_prove_after_swipes=$i"; return 1; fi
    i=$((i + 1))
    adb shell input swipe "$((width / 2))" "$((height * 85 / 100))" "$((height * 57 / 100))" 360
    sleep .65
    dump
    shot "$frame-swipe-$i"
  done
  line "$frame reached_after_swipes=$i"
}
normal() {
  local style="$1" brightness="$2" name="$3"; shift 3
  start user "$brightness" compact "$style" "$@"
  enter "$personal"
  shot "$name"
  verify_style "$style" "$brightness" 1.0
  assert_action 'Чат' chat_profile_return
  assert_action 'Звук' chat_profile_sound
  assert_action 'Подарок' chat_profile_gift
  node touch-geometry chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
  node aligned-actions "$style/$brightness" chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
  check_play_shape 'Воспроизвести'
  node music-glyph-slot "$first" 44 >> proof/geometry.txt
  node music-lines "$first" "$artist" 56 48 >> proof/geometry.txt
  node touch-geometry profile_music_play profile_music_list >> proof/geometry.txt
}
menu() {
  tap "$(node point "$more")"
  dump
  node point 'Удалить чат' >/dev/null
}
secret_menu_click() {
  menu
  local target
  if ! target="$(node point chat_profile_start_secret 2>/dev/null)"; then
    target="$(node contains-point "$secret")"
  fi
  shot "$1"
  tap "$target"
  dump
  node point "$secret_title" >/dev/null
  node point 'Отмена' >/dev/null
  node point 'Начать' >/dev/null
}
size 640 1136 2.0
# Fresh exact matched state, then several small real swipes across the former duplicate-title zone.
start user Amoled compact LiquidGlass
enter "$personal"
verify_style LiquidGlass Amoled 2.0
title_defect=0
title_frame() {
  local phase="$1" cap="$2"
  local file="glass-amoled-320dp-double-text-collapse-$phase"
  shot "$file"
  if ! node title-audit "$personal" "$phase" "$cap" | tee -a proof/title-collapse.txt; then
    title_defect=1
  fi
}
title_frame expanded 0
for delta in 102 126 146; do
  case "$delta" in 102) stage=1 ;; 126) stage=2 ;; *) stage=3 ;; esac
  adb shell input swipe 328 969 328 "$((969-delta))" 380
  sleep .65
  dump
  title_frame "step-$stage" 0
done
for attempt in 1 2 3; do
  if node top "$personal" 260 >/dev/null 2>&1; then break; fi
  adb shell input swipe 328 969 328 455 380
  sleep .65
  dump
  shot "glass-amoled-320dp-double-text-collapse-final-attempt-$attempt"
done
title_frame steady 260
line title_collapse_expanded_three_intermediate_and_steady_originals_retained

size 720 1560 1.0
normal LiquidGlass Amoled glass-amoled-360dp-first --ez secretRouteProof true
node absent chat_profile_start_secret "$secret"
node sound-state checked >> proof/geometry.txt
tap "$(node point chat_profile_sound)"
dump
assert_action 'Звук' chat_profile_sound
node sound-state unchecked >> proof/geometry.txt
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
shot glass-amoled-360dp-playing
tap "$(node point profile_music_play)"
await_state 'file=701 playing=false started=true progressed=true queue=\[701, 702\] failed=false' proof/glass-pause.log
dump

secret_menu_click glass-amoled-360dp-secret-menu
shot glass-amoled-360dp-secret-confirm
tap "$(node point 'Отмена')"
dump
node absent "$secret_title"
node point chat_profile_return >/dev/null
logs > proof/secret-cancel.log
! grep -Eq 'secret confirmed peer=|secret delivered route=' proof/secret-cancel.log || exit 1
secret_menu_click glass-amoled-360dp-secret-reopened
tap "$(node point 'Начать')"
dump
node absent "$secret_title"
node point chat_profile_return >/dev/null
logs > proof/secret-confirm.log
[[ "$(grep -cF 'secret confirmed peer=203; offline synthetic result' proof/secret-confirm.log)" == 1 ]]
[[ "$(grep -cF 'secret delivered route=9030; no Telegram chat created' proof/secret-confirm.log)" == 1 ]]
line glass_normal_native_play_pause_sound_real_secret_dialog_cancel_and_synthetic_confirm_pass

profile_info_and_tiles() { node point 'Номер телефона' >/dev/null 2>&1 && node contains "$phone" 2>/dev/null && node contains "$about_start" 2>/dev/null && node counts chat_profile_attachment_media chat_profile_attachment_files chat_profile_attachment_links >/dev/null 2>&1; }
attachments_counts() { node counts chat_profile_attachment_media chat_profile_attachment_files chat_profile_attachment_links >/dev/null 2>&1; }
if profile_info_and_tiles; then
  shot glass-amoled-360dp-about-phone-counts
else
  normal LiquidGlass Amoled glass-amoled-360dp-original-profile-clean
  phone_visible() { node point 'Номер телефона' >/dev/null 2>&1 && node contains "$phone" 2>/dev/null; }
  scroll_until 4 glass-amoled-360dp-about-phone phone_visible
  shot glass-amoled-360dp-about-phone
fi
scroll_until 4 glass-amoled-360dp-visible-counts attachments_counts
node counts chat_profile_attachment_media chat_profile_attachment_files chat_profile_attachment_links >> proof/geometry.txt
shot glass-amoled-360dp-visible-counts

normal Material2 Light m2-light-360dp-first
normal Material3 Light m3-light-360dp-first

# Same authorized peer, separately labeled long biography; not a matched before/after fact.
normal LiquidGlass Amoled glass-amoled-360dp-long-about-first --ez longAbout true
about_expand_visible() { node point 'Показать ещё' >/dev/null 2>&1 && node contains "$about_start" 2>/dev/null; }
scroll_until 4 glass-amoled-360dp-long-about-collapsed about_expand_visible
shot glass-amoled-360dp-long-about-collapsed
node bounds-text "$about_start" >> proof/geometry.txt
read -r bx by <<< "$(node contains-center "$about_start")"
adb shell input swipe "$bx" "$by" "$bx" "$by" 720
sleep .65
dump
shot glass-amoled-360dp-long-about-selection
if node point 'Копировать' >/dev/null 2>&1 || node point 'Copy' >/dev/null 2>&1; then
  line long_about_system_text_selection_visible_no_clipboard_write
  adb shell input keyevent KEYCODE_BACK
  sleep .6
  dump
else
  line long_about_selection_menu_unverified_after_actual_long_press
fi
tap "$(node point 'Показать ещё')"
dump
shot glass-amoled-360dp-long-about-expanded
node contains "$about_start"
node bounds-text "$about_start" >> proof/geometry.txt
about_collapse_visible() { node point 'Свернуть' >/dev/null 2>&1; }
scroll_until 4 glass-amoled-360dp-long-about-end about_collapse_visible
shot glass-amoled-360dp-long-about-end
tap "$(node point 'Свернуть')"
dump
node absent 'Свернуть'
line long_about_expand_and_collapse_via_real_controls

# Saved Messages has an actual profile and an open menu, but is not eligible for a secret chat.
start saved Amoled compact LiquidGlass
enter 'Избранное'
menu
node absent chat_profile_start_secret "$secret"
shot glass-amoled-360dp-saved-menu-no-secret
logs > proof/secret-saved-negative.log
! grep -Eq 'secret confirmed peer=|secret delivered route=' proof/secret-saved-negative.log || exit 1
line saved_profile_real_menu_negative_no_secret

size 640 1136 2.0
start user Amoled compact LiquidGlass
enter "$personal"
shot glass-amoled-320dp-double-text-first
verify_style LiquidGlass Amoled 2.0
assert_action 'Чат' chat_profile_return
assert_action 'Звук' chat_profile_sound
assert_action 'Подарок' chat_profile_gift
node touch-geometry chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
rails_visible() { node touch-geometry profile_music_play profile_music_list > /dev/null 2>&1 && node wanted 'Воспроизвести' profile_music_play > /dev/null 2>&1 && node music-lines "$first" "$artist" 96 88 > /dev/null 2>&1; }
scroll_until 5 glass-amoled-320dp-double-text-rail rails_visible
node touch-geometry profile_music_play profile_music_list >> proof/geometry.txt
node music-lines "$first" "$artist" 96 88 >> proof/geometry.txt
node music-glyph-slot "$first" 44 >> proof/geometry.txt
shot glass-amoled-320dp-double-text-rail-reached
attachments_visible() { node point 'Вложения' > /dev/null 2>&1; }
scroll_until 5 glass-amoled-320dp-double-text-attachments attachments_visible
shot glass-amoled-320dp-double-text-attachments-reached
if [[ "$title_defect" != 0 ]]; then
  line FAIL_profile_title_missing_duplicated_or_missing_from_final_toolbar
  exit 1
fi
line title_collapse_one_accessible_target_each_capture_drawn_pixels_require_independent_review
adb logcat -d -b crash > proof/check-crashes.txt
! grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt || exit 1
printf 'PROFILE_FROSTED_NATIVE_PASS api=34 native_geometry_secret_navigation_and_real_audio=true\n' | tee -a proof/scenarios.txt
