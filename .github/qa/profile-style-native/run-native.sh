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
title_defect=0
title_frame() {
  local phase="$1" file="glass-amoled-320dp-double-text-collapse-$1"
  shot "$file"
  if ! node title-anchor "$personal" "$phase" | tee -a proof/title-collapse.txt; then
    title_defect=1
  fi
}
size 640 1136 2.0
start user Amoled compact LiquidGlass
enter "$personal"
verify_style LiquidGlass Amoled 2.0
title_frame expanded
if node touch-geometry profile_music_play profile_music_list >> proof/geometry.txt \
    && check_play_shape 'Воспроизвести' \
    && node music-lines "$first" "$artist" 96 88 >> proof/geometry.txt; then
  line adjacent_play_still_reachable_at_320dp_200_percent_before_scroll
else
  title_defect=1
  line FAIL_preexisting_adjacent_play_or_metadata_not_reachable_before_scroll_retained
fi

# Reproduce the exact same three settled intermediate swipes as the original diagnosis.
for delta in 102 126 146; do
  case "$delta" in 102) stage=1 ;; 126) stage=2 ;; *) stage=3 ;; esac
  adb shell input swipe 328 969 328 "$((969-delta))" 380
  sleep .65
  dump
  title_frame "step-$stage"
done
# A persistent accessible toolbar node is present from the start; it is NOT proof
# of a physically collapsed screen, so advance beyond the hero controls.
steady=false
for attempt in 1 2 3; do
  adb shell input swipe 328 969 328 455 380
  sleep .65
  dump
  shot "glass-amoled-320dp-double-text-collapse-final-attempt-$attempt"
  if node absent chat_profile_return chat_profile_sound chat_profile_gift 2>/dev/null; then
    steady=true
    break
  fi
done
title_frame steady
line title_collapse_expanded_three_intermediate_and_steady_originals_retained
if [[ "$steady" != true ]]; then
  title_defect=1
  line FAIL_profile_steady_scroll_never_left_expanded_hero_controls
fi
if ! python3 - proof/title-collapse.txt <<'PY'
import json,sys
rows=[json.loads(line) for line in open(sys.argv[1], encoding='utf-8')]
assert [r['phase'] for r in rows]==['expanded','step-1','step-2','step-3','steady'],rows
assert all(r['valid'] for r in rows),rows
# Same exact origin, width, semantics role/parent/order in each phase. Only the settled
# rectangle may shrink at its bottom as static toolbar chrome disappears; no visual acceptance here.
first=rows[0]['nodes'][0]
left,top,right,bottom=first['bounds']
h0=bottom-top
for i,r in enumerate(rows):
 n=r['nodes'][0]
 assert all(n[k]==first[k] for k in ('class','text','description','sibling_index','parent')),r
 l,t,x,b=n['bounds']
 assert (l,t,x)==(left,top,right),r
 assert b-t>=96 and x-l>=96 and t<=260,r
 if i<4:
  assert b==bottom,r
 else:
  assert 0<=bottom-b<=min(32,0.2*h0),r
print('one named native toolbar endpoint, same anchor each phase, bounded steady lower edge only (visual review required)')
PY
then
  title_defect=1
  line FAIL_profile_title_missing_duplicated_or_moved_relative_to_fixed_toolbar
fi

# Settled endpoint only; these stills do not validate in-flight Back animation.
if back_point="$(node point 'Назад' 2>/dev/null)"; then
  tap "$back_point"
  dump
  shot glass-amoled-320dp-double-text-collapse-back-chat
  if node contains 'Успею до обеда.' >/dev/null 2>&1 && node absent profile_music_play profile_music_list chat_profile_return; then
    line native_back_endpoint_original_chat_pass_not_motion_proof
  else
    title_defect=1
    line FAIL_native_back_did_not_return_to_original_synthetic_chat
  fi
else
  title_defect=1
  line FAIL_native_back_endpoint_not_found
fi

# Same prior fabricated facts / style at normal scale, one final original only.
size 720 1560 1.0
start user Amoled compact LiquidGlass
enter "$personal"
shot glass-amoled-360dp-first
verify_style LiquidGlass Amoled 1.0
node point "$personal" >/dev/null
node touch-geometry chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
node aligned-actions LiquidGlass/Amoled chat_profile_return chat_profile_sound chat_profile_gift >> proof/geometry.txt
check_play_shape 'Воспроизвести'
node counts chat_profile_attachment_media chat_profile_attachment_files chat_profile_attachment_links >> proof/geometry.txt
line matched_glass_amoled_360dp_after_original_retained

adb logcat -d -b crash > proof/check-crashes.txt
! grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt || exit 1
[[ "$title_defect" == 0 ]] || exit 1
printf 'PROFILE_COLLAPSE_NATIVE_PASS api=34 same_accessible_name_five_frames_and_matched_after=true\n' | tee -a proof/scenarios.txt
