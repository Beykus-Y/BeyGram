#!/usr/bin/env bash
set -euo pipefail

mkdir -p proof
[[ "$SDK" == 34 ]]
cp input/{receipt.txt,SHA256SUMS,signer.txt,native-libs.txt} proof/
(cd input && sha256sum --strict -c SHA256SUMS)
MUSIC_APK_DIR="$GITHUB_WORKSPACE/input"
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
  timeout 12 adb logcat -d -s 'BGProfileFixture:I' 'BGProfileMusicFixture:I' 'AndroidRuntime:E' '*:S' > proof/fixture-log.txt 2>&1 || true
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
back='Перейти в чат'
logs() { adb logcat -d -s 'BGProfileFixture:I' 'BGProfileMusicFixture:I' 'AndroidRuntime:E' '*:S'; }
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
node() { python3 .github/qa/profile-music-native/ui.py "$xml" "$width" "$height" "$@"; }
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
  local kind="$1" theme="$2" mode="$3" wait
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start -W -n "$component" --es kind "$kind" --es mode "$theme" \
    --ez horizon true --ez attachments true --es locale ru-RU --es musicProof "$mode" > "$RUNNER_TEMP/am-start.txt"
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

# Verify the exact fixed lifecycle within the actual Android app before evaluating controls.
start user Dark compact
shot smoke-chat-before-recreation
pid="$(adb shell pidof -s "$pkg" | tr -d '\r')"
[[ "$pid" =~ ^[0-9]+$ ]]
adb shell settings put system font_scale 1.10
await_state 'session=restored mode=compact fixture=user' proof/recreation-first.log
[[ "$(adb shell pidof -s "$pkg" | tr -d '\r')" == "$pid" ]]
adb shell settings put system font_scale 1.0
for attempt in {1..18}; do
  logs > proof/recreation-final.log
  if [[ "$(grep -cF 'session=restored mode=compact fixture=user' proof/recreation-final.log)" -ge 2 ]]; then break; fi
  sleep .55
done
[[ "$(grep -cF 'session=restored mode=compact fixture=user' proof/recreation-final.log)" -ge 2 ]]
[[ "$(adb shell pidof -s "$pkg" | tr -d '\r')" == "$pid" ]]
! grep -Eq 'FATAL EXCEPTION|file=(701|702)' proof/recreation-final.log || exit 1
dump
shot smoke-chat-after-recreation
line actual_configuration_recreation_same_pid_synthetic_owner_no_autoplay
enter "$personal"
shot dm-dark-before-play
tap "$(node point profile_music_play)"
await_state 'file=701 playing=true started=true progressed=true queue=\[701, 702\] failed=false' proof/play.log
dump
check_play_shape 'Пауза'
shot dm-dark-playing
tap "$(node point profile_music_play)"
await_state 'file=701 playing=false started=true progressed=true queue=\[701, 702\] failed=false' proof/pause.log
dump
check_play_shape 'Воспроизвести'
shot dm-dark-paused
tap "$(node point profile_music_list)"
dump
node point 'Музыка в профиле' >/dev/null
node contains "$first"
node contains "$second"
shot dm-dark-playlist
tap "$(node contains-point "$second")"
await_state 'file=702 playing=true started=true progressed=true queue=\[701, 702\] failed=false' proof/second.log
dump
check_play_shape 'Пауза'
shot dm-dark-second-track
tap "$(node point profile_music_play)"
await_state 'file=702 playing=false started=true progressed=true queue=\[701, 702\] failed=false' proof/second-pause.log
line explicit_real_pcm_play_pause_and_playlist_pass
dump
tap "$(node point "$back")"
dump
node point "$personal" >/dev/null
node absent profile_music_play profile_music_list
shot dm-dark-real-return-to-chat
line real_return_to_chat_pass

for theme in Light Dark Amoled; do
  for mode in legacy compact; do
    start user "$theme" "$mode"
    enter "$personal"
    shot "dm-$theme-$mode-first"
    if [[ "$mode" == compact ]]; then
      node geometry compact "$back" 'Медиа' 'Файлы' 'Ссылки' >> proof/geometry.txt
      check_play_shape 'Воспроизвести'
    else
      node absent profile_music_play profile_music_list
      node point "$back" >/dev/null
      node point 'Файлы' >/dev/null
      for n in 1 2 3; do
        if node contains "$first"; then break; fi
        adb shell input swipe 380 1260 380 630 350
        sleep .6
        dump
      done
      # Legacy text puts the long title into its combined artist/title accessibility label.
      node contains "$first"
      shot "dm-$theme-legacy-music"
    fi
  done
done
line matched_light_dark_amoled_legacy_and_compact

start saved Light compact
enter 'Избранное'
check_play_shape 'Воспроизвести'
node geometry compact "$back" 'Медиа' 'Файлы' 'Ссылки' >> proof/geometry.txt
shot saved-light-compact
start self Dark compact
node absent "$back" profile_music_play profile_music_list
shot settings-dark-control
for spec in 'user:no-track:Лена Волкова' 'user:foreign-account:Лена Волкова' \
  'group:compact:Команда «Маяк»' 'channel:compact:Новости Маяка' \
  'protected-user:compact:Лена Волкова' 'unknown-user:compact:Лена Волкова'; do
  IFS=: read -r kind mode title <<< "$spec"
  start "$kind" Dark "$mode"
  enter "$title"
  node absent profile_music_play profile_music_list
  node not-contains "$first" "$second"
  # Protected and unknown states retain only sanitized presence and engine log receipts.
  if [[ "$kind" != protected-user && "$kind" != unknown-user ]]; then shot "control-$kind-$mode"; fi
  logs > "$RUNNER_TEMP/control.log"
  ! grep -Eq 'file=(701|702)|FATAL EXCEPTION|denied fixture' "$RUNNER_TEMP/control.log" || exit 1
  line "control=$kind/$mode compact_music_absent=true no_playback=true"
done
size 640 1136 1.65
start user Light compact
enter "$personal"
check_play_shape 'Воспроизвести'
shot dm-320dp-large-text-first
if node geometry compact "$back" 'Вложения' >> proof/geometry.txt; then
  line large_text_attachments_visible_in_first_viewport
else
  # The large-font/short case may need scroll; prove reachability, not all-at-once layout.
  adb shell input swipe 340 940 340 610 360
  sleep .7
  dump
  node point 'Вложения' >/dev/null
  shot dm-320dp-large-text-attachments-after-scroll
  line large_text_attachments_reachable_after_scroll
fi
size 720 1560 1.0
adb shell settings put global animator_duration_scale 0
start user Amoled compact
enter "$personal"
logs > proof/reduced.log
grep -F 'systemReducedMotion=true' proof/reduced.log >/dev/null
check_play_shape 'Воспроизвести'
shot dm-amoled-reduced-motion
adb shell settings put global animator_duration_scale 1
line saved_settings_permission_compact_and_reduced_controls_pass
adb logcat -d -b crash > proof/check-crashes.txt
! grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt || exit 1
printf 'PROFILE_MUSIC_NATIVE_PASS api=34 exact_local_play_pause_playlist_and_hierarchy=true\n' | tee -a proof/scenarios.txt
