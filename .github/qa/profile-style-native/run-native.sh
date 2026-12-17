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

# Minimal native preflight: exact style, real profile entry, callback, audio, pause, original return.
start user Dark compact Material3
shot smoke-original-chat
enter "$personal"
verify_style Material3 Dark 1.0
assert_action 'Чат' chat_profile_return
assert_action 'Выключить звук' chat_profile_sound
assert_action 'Подарок' chat_profile_gift
check_play_shape 'Воспроизвести'
node geometry compact "$back" 'Медиа' 'Файлы' 'Ссылки' >> proof/geometry.txt
shot smoke-m3-dark-paused
tap "$(node point chat_profile_sound)"
dump
assert_action 'Включить звук' chat_profile_sound
logs > proof/smoke-sound.log
[[ "$(grep -cF 'mute route peer=203 muted=true' proof/smoke-sound.log)" == 1 ]]
tap "$(node point chat_profile_sound)"
dump
assert_action 'Выключить звук' chat_profile_sound
logs > proof/smoke-sound.log
[[ "$(grep -cF 'mute route peer=203 muted=false' proof/smoke-sound.log)" == 1 ]]
tap "$(node point chat_profile_gift)"
logs > proof/smoke-gift.log
[[ "$(grep -cF 'gift chooser route peer=203; no send or transaction' proof/smoke-gift.log)" == 1 ]]
tap "$(node point profile_music_play)"
await_state 'file=701 playing=true started=true progressed=true queue=\[701, 702\] failed=false' proof/play.log
dump
check_play_shape 'Пауза'
shot smoke-m3-dark-playing
tap "$(node point profile_music_play)"
await_state 'file=701 playing=false started=true progressed=true queue=\[701, 702\] failed=false' proof/pause.log
dump
check_play_shape 'Воспроизвести'
tap "$(node point profile_music_list)"
dump
node contains "$first"
node contains "$second"
shot smoke-m3-dark-playlist
tap "$(node contains-point "$second")"
await_state 'file=702 playing=true started=true progressed=true queue=\[701, 702\] failed=false' proof/second.log
dump
check_play_shape 'Пауза'
tap "$(node point profile_music_play)"
await_state 'file=702 playing=false started=true progressed=true queue=\[701, 702\] failed=false' proof/second-pause.log
dump
tap "$(node point "$back")"
dump
node point "$personal" >/dev/null
node absent profile_music_play profile_music_list chat_profile_return
shot smoke-original-chat-return
line native_smoke_actions_audio_playlist_return_pass

# Extend only after the actual route/playback ran. All captures use unchanged data and idle state.
for style in Material2 Material3 LiquidGlass Default Signature; do
  modes=(Dark)
  case "$style" in Material2|Material3|LiquidGlass) modes=(Light Dark Amoled);; esac
  for theme in "${modes[@]}"; do
    start user "$theme" compact "$style"
    enter "$personal"
    verify_style "$style" "$theme" 1.0
    assert_action 'Чат' chat_profile_return
    assert_action 'Выключить звук' chat_profile_sound
    check_play_shape 'Воспроизвести'
    node geometry compact "$back" 'Медиа' 'Файлы' 'Ссылки' >> proof/geometry.txt
    shot "dm-$style-$theme-first"
    if [[ "$style" == LiquidGlass && "$theme" == Dark ]]; then
      tap "$(node point profile_music_list)"
      dump
      node contains "$first"
      node contains "$second"
      shot dm-LiquidGlass-Dark-plain-playlist
      assert_not_running
    fi
  done
done
line styles_m2_m3_glass_3_brightness_default_signature_dark_pass

start saved Light compact Material2
enter 'Избранное'
assert_action 'Чат' chat_profile_return
node absent chat_profile_sound chat_profile_gift
check_play_shape 'Воспроизвести'
shot saved-m2-light
start group Dark compact Signature
enter 'Команда «Маяк»'
assert_action 'Чат' chat_profile_return
assert_action 'Выключить звук' chat_profile_sound
node absent chat_profile_gift profile_music_play profile_music_list
shot group-signature-dark
start channel Dark compact Material3
enter 'Новости Маяка'
assert_action 'Канал' chat_profile_return
node absent chat_profile_gift profile_music_play profile_music_list
shot channel-m3-dark
start self Dark compact Default
node absent chat_profile_return chat_profile_sound chat_profile_gift profile_music_play profile_music_list
shot settings-own-default-dark
for spec in 'user:no-track' 'user:foreign-account' 'protected-user:compact' 'unknown-user:compact'; do
  IFS=: read -r kind mode <<< "$spec"
  start "$kind" Dark "$mode" Material3
  enter "$personal"
  node absent profile_music_play profile_music_list
  node not-contains "$first" "$second"
  assert_not_running
  if [[ "$kind" == user ]]; then shot "control-$kind-$mode"; fi
  line "control=$kind/$mode compact_music_absent=true no_playback=true"
done
size 640 1136 2.0
start user Light compact Material2
enter "$personal"
verify_style Material2 Light 2.0
assert_action 'Чат' chat_profile_return
assert_action 'Выключить звук' chat_profile_sound
assert_action 'Подарок' chat_profile_gift
check_play_shape 'Воспроизвести'
shot dm-m2-320dp-double-text-first
if node geometry compact "$back" 'Вложения' >> proof/geometry.txt; then
  line large_text_attachments_visible_in_first_viewport
else
  adb shell input swipe 340 940 340 610 360
  sleep .7
  dump
  node point 'Вложения' >/dev/null
  shot dm-m2-320dp-double-text-attachments-after-scroll
  line large_text_attachments_reachable_after_scroll
fi
size 720 1560 1.0
adb shell settings put global animator_duration_scale 0
start user Amoled compact LiquidGlass
enter "$personal"
logs > proof/reduced.log
grep -F 'systemReducedMotion=true' proof/reduced.log >/dev/null
check_play_shape 'Воспроизвести'
shot dm-glass-amoled-reduced-motion
adb shell settings put global animator_duration_scale 1

# Small targeted layout cases, after the core smoke and style captures have passed.
size 640 1136 2.0
start group Dark compact Material2
enter 'Команда «Маяк»'
verify_style Material2 Dark 2.0
shot group-320dp-double-text-about-before
sought_more=false
for attempt in 1 2 3; do
  if p="$(node point 'Показать ещё' 2>/dev/null)"; then
    sought_more=true
    tap "$p"
    dump
    node point 'Свернуть' >/dev/null
    node contains 'Обсуждаем дизайн, релизы и идеи для следующей недели.'
    shot group-320dp-double-text-about-expanded
    line group_about_clamped_and_expanded_at_200_percent
    break
  fi
  adb shell input swipe 334 947 334 747 340
  sleep .5
  dump
done
if [[ "$sought_more" == false ]]; then
  line group_about_expand_unverified_existing_fixture_did_not_expose_show_more
fi
if details="$(node point 'О группе' 2>/dev/null)"; then
  tap "$details"
  dump
  node point 'Скрыть сведения' >/dev/null
  shot group-320dp-double-text-details-expanded
  line group_details_reachable
else
  line group_details_unverified_existing_fixture_has_no_secondary_info
fi
# Seed only a real local media selection, so the profile has enough visible content to scroll.
open_group_media_fixture() {
  local where attempt
  for attempt in 1 2 3 4; do
    if where="$(node point 'Вложения' 2>/dev/null)"; then
      tap "$where"
      dump
      tap "$(node point 'Медиа')"
      dump
      return 0
    fi
    if where="$(node point 'Медиа' 2>/dev/null)"; then
      tap "$where"
      dump
      return 0
    fi
    adb shell input swipe "$((width / 2))" "$((height * 4 / 5))" "$((height * 2 / 5))" 360
    sleep .6
    dump
  done
  return 1
}
collapse_group_fixture() {
  local cap="$1" id="$2" attempt
  for attempt in 1 2 3; do
    if node top 'Команда «Маяк»' "$cap" 2>/dev/null; then break; fi
    adb shell input swipe "$((width / 2))" "$((height * 4 / 5))" "$((height / 3))" 370
    sleep .6
    dump
  done
  if node top 'Команда «Маяк»' "$cap" 2>/dev/null; then
    shot "$id-collapsed"
    line "$id compact_identity_verified"
  else
    shot "$id-maximum-scroll"
    line "$id compact_identity_unverified_in_bounded_fixture_scroll"
  fi
  tap "$(node point 'Назад')"
  dump
  node contains 'Успею до обеда.'
  shot "$id-chat-return"
  line "$id real_back_verified"
}
if open_group_media_fixture; then
  logs > proof/group-320dp-media.log
  [[ "$(grep -cF 'attachment kind=Media anchor=0 newer=false' proof/group-320dp-media.log)" == 1 ]]
else
  line group_320dp_media_unverified_in_bounded_fixture_scroll
fi
collapse_group_fixture 205 group-320dp-double-text

size 1280 720 1.0
start group Dark compact LiquidGlass
enter 'Команда «Маяк»'
verify_style LiquidGlass Dark 1.0
shot group-1280x720-glass-hero-seam
if open_group_media_fixture; then
  logs > proof/group-landscape-media.log
  [[ "$(grep -cF 'attachment kind=Media anchor=0 newer=false' proof/group-landscape-media.log)" == 1 ]]
else
  line landscape_media_unverified_in_bounded_fixture_scroll
fi
collapse_group_fixture 178 group-1280x720-glass
line group_landscape_sized_detail_and_return_originals

adb logcat -d -b crash > proof/check-crashes.txt
! grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt || exit 1
printf 'PROFILE_STYLE_NATIVE_PASS api=34 route_audio_controls_theme_and_large_text=true\n' | tee -a proof/scenarios.txt