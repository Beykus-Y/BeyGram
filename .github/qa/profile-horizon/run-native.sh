#!/usr/bin/env bash
set -euo pipefail

export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
image="system-images;android-$SDK;google_apis;x86_64"
mkdir -p proof
test -c /dev/kvm
# This is an isolated GitHub-hosted VM, not a local or shared machine.
if [[ ! -r /dev/kvm || ! -w /dev/kvm ]]; then
  sudo chgrp "$(id -gn)" /dev/kvm
  sudo chmod g+rw /dev/kvm
fi
"$sdk/sdkmanager" --install emulator platform-tools "$image" </dev/null
emulator -accel-check
export ANDROID_AVD_HOME="$RUNNER_TEMP/horizon-$SDK"
mkdir -p "$ANDROID_AVD_HOME"
timeout 45 "$sdk/avdmanager" create avd --name horizon --package "$image" --device pixel_2 </dev/null
emulator -avd horizon -no-window -no-audio -no-snapshot -no-boot-anim -accel on \
  -gpu swiftshader_indirect -port 5554 > "$RUNNER_TEMP/emulator.txt" 2>&1 &
emu=$!
export ANDROID_SERIAL=emulator-5554
cleanup() {
  timeout 12 adb logcat -d -b crash > proof/crashes.txt 2>&1 || true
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
# Protect against guest egress before installing/launching the synthetic Activity.
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$SDK"
adb root
adb wait-for-device
test "$(adb shell id -u | tr -d '\r')" = 0
adb shell 'iptables -I OUTPUT 1 ! -o lo -j REJECT && ip6tables -I OUTPUT 1 ! -o lo -j REJECT'
adb shell 'iptables -C OUTPUT ! -o lo -j REJECT && ip6tables -C OUTPUT ! -o lo -j REJECT'
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put system screen_off_timeout 600000
adb shell settings put global animator_duration_scale 1
adb shell dumpsys SurfaceFlinger > "$RUNNER_TEMP/surface.txt"
grep -im1 'SwiftShader' "$RUNNER_TEMP/surface.txt" >> proof/source.txt
printf 'api=%s\n' "$SDK" >> proof/source.txt

pkg=com.beykus.beygram.dev
component="$pkg/com.beykus.beygram.ChatProfilePreviewHarnessActivity"
group='Команда «Маяк»'
personal='Лена Волкова'
channel='Новости Маяка'
xml="$RUNNER_TEMP/horizon-window.xml"
width=720 height=1560
size() {
  width="$1"; height="$2"
  adb shell wm size "${width}x${height}"
  adb shell wm density 320
  adb shell settings put system font_scale "$3"
}
line() { printf '%s\n' "$*" >> proof/scenarios.txt; }
dump() {
  adb shell uiautomator dump /sdcard/horizon-window.xml > /dev/null
  adb exec-out cat /sdcard/horizon-window.xml > "$xml"
  test -s "$xml"
}
node() {
  python3 - "$xml" "$@" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1])
options = sys.argv[2:]
for n in root.iter('node'):
    labels = [n.get('text',''), n.get('content-desc','')]
    if not any(t in [v,*[p.strip() for p in re.split(r'[,\n]',v)]] for v in labels for t in options):
        continue
    l,t,r,b = map(int,re.findall(r'\d+',n.get('bounds','')))
    if r>l and b>t:
        print((l+r)//2,(t+b)//2)
        break
else:
    sys.exit(1)
PY
}
seek() {
  local where attempt
  for attempt in 1 2 3 4; do
    dump
    if where="$(node "$@")"; then printf '%s\n' "$where"; return 0; fi
    adb shell input swipe "$((width / 2))" "$((height * 4 / 5))" "$((width / 2))" "$((height / 3))" 350
    sleep .75
  done
  printf 'missing UI node: %s\n' "$*" >&2
  return 1
}
tap() {
  local a b
  read -r a b <<< "$1"
  test -n "$a"; test -n "$b"
  adb shell input tap "$a" "$b"
  sleep .8
}
check_absent() {
  if node "$@" >/dev/null; then printf 'unexpected UI node: %s\n' "$*" >&2; return 1; fi
}
shot() {
  local name="$1"
  adb exec-out screencap -p > "proof/$name.png"
  python3 - "proof/$name.png" "$width" "$height" <<'PY'
import pathlib, struct, sys
p=pathlib.Path(sys.argv[1]).read_bytes()
assert len(p)>10_000 and p[:8]==b'\x89PNG\r\n\x1a\n' and p[12:16]==b'IHDR'
assert struct.unpack('>II',p[16:24])==(int(sys.argv[2]),int(sys.argv[3]))
PY
  cp "$xml" "proof/$name.xml"
}
show_logs() { adb logcat -d -s 'BGProfileFixture:I' 'AndroidRuntime:E' '*:S'; }
assert_crash_free() {
  adb logcat -d -b crash > proof/check-crashes.txt
  if grep -Eq 'FATAL EXCEPTION|AndroidRuntime.*Process:' proof/check-crashes.txt; then
    echo "Android crashed during the synthetic profile controls" >&2
    return 1
  fi
}
start() {
  local kind="$1" mode="$2" hero="$3" locale="${4:-ru-RU}"
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start -W -n "$component" --es kind "$kind" --es mode "$mode" \
    --ez horizon "$hero" --ez attachments true --es locale "$locale" "${@:5}" > "$RUNNER_TEMP/am-start.txt"
  test "$(awk '/^Status:/{print $2}' "$RUNNER_TEMP/am-start.txt")" = ok
  local pass=0 attempt
  for attempt in 1 2 3 4 5; do
    adb shell dumpsys activity activities > "$RUNNER_TEMP/resumed.txt"
    if grep -Ei '(topResumedActivity|mResumedActivity|mTopResumedActivity)[[:space:]]*[:=]' "$RUNNER_TEMP/resumed.txt" |
      grep -F "$component " > "$RUNNER_TEMP/resumed-match.txt"; then
      cat "$RUNNER_TEMP/resumed-match.txt" >> proof/resumed-activity.txt
      pass=1; break
    fi
    sleep 1
  done
  test "$pass" = 1
}
enter() {
  tap "$(seek "$1")"
  sleep 1
  dump
}
install_exact() {
  local file="$1" expected installed_path installed_hash
  adb install -t "$HORIZON_APK_DIR/$file.apk"
  expected="$(sha256sum "$HORIZON_APK_DIR/$file.apk" | awk '{print $1}')"
  installed_path="$(adb shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p')"
  [[ "$installed_path" == *.apk && "$installed_path" != *$'\n'* ]]
  installed_hash="$(adb shell sha256sum "$installed_path" | awk '{print $1}')"
  test "$installed_hash" = "$expected"
  printf '%s_installed_apk_sha256=%s\n' "$file" "$installed_hash" >> proof/source.txt
}
assert_primary() {
  node 'Медиа' >/dev/null; node 'Файлы' >/dev/null; node 'Ссылки' >/dev/null
}
first_viewport_receipt() {
  local scenario="$1" return_label="$2" action media files links
  action="$(node "$return_label" | awk '{print $2}')"
  media="$(node 'Медиа' | awk '{print $2}')"
  files="$(node 'Файлы' | awk '{print $2}')"
  links="$(node 'Ссылки' | awk '{print $2}')"
  if ! (test "$media" -gt "$action" && test "$files" -gt "$action" && test "$links" -gt "$action" &&
    test "$media" -lt "$height" && test "$files" -lt "$height" && test "$links" -lt "$height"); then
    echo "Attachment actions are not all in the initial viewport after the return button" >&2
    return 1
  fi
  python3 - "$xml" "$return_label" <<'PY'
import sys, xml.etree.ElementTree as ET
xml, label = sys.argv[1:]
bounds = {n.get('bounds') for n in ET.parse(xml).iter('node')
          if label in (n.get('text'), n.get('content-desc')) and n.get('bounds')}
assert len(bounds) == 1, (label, bounds)
PY
  printf '%s return_center_y=%s media_y=%s files_y=%s links_y=%s initial_viewport=%s x %s\n' \
    "$scenario" "$action" "$media" "$files" "$links" "$width" "$height" >> proof/first-viewport.txt
}
assert_no_attachment_search() {
  show_logs > "$RUNNER_TEMP/profile-log.txt"
  if grep -F 'attachment kind=' "$RUNNER_TEMP/profile-log.txt"; then
    echo "attachment search started before explicit selection" >&2
    return 1
  fi
}
size 720 1560 1.0

install_exact baseline
start group Dark false
enter "$group"
node 'Перейти в чат' >/dev/null
shot group-exact-aggregate-baseline
assert_crash_free
adb uninstall "$pkg"

install_exact candidate

run_static_profile() {
start group Dark true
enter "$group"
node 'Перейти в чат' >/dev/null
assert_primary
assert_no_attachment_search
shot group-horizon-dark
tap "$(seek 'Медиа')"
show_logs > "$RUNNER_TEMP/explicit-media.txt"
test "$(grep -c 'attachment kind=Media anchor=0 newer=false' "$RUNNER_TEMP/explicit-media.txt")" -eq 1
if grep -Eq 'attachment kind=(Files|Links)' "$RUNNER_TEMP/explicit-media.txt"; then
  echo "unselected attachment category was queried" >&2; exit 1
fi
dump
shot group-horizon-media
tap "$(seek 'Файлы')"
tap "$(seek 'Показать в чате')"
dump
node 'Сообщение 402' >/dev/null
show_logs > proof/canonical-file.txt
grep -F 'canonical chat=201 message=402 topic=52' proof/canonical-file.txt >/dev/null
shot group-horizon-canonical-return
assert_crash_free
line group_media_file_and_canonical_return_pass

start group Dark true
enter "$group"
tap "$(seek 'Все участники · 42' 'Все участники, 42' 'Все участники')"
sleep 1
dump
node 'Владелец' >/dev/null; node 'Администратор' >/dev/null; node 'Модератор' >/dev/null
shot group-horizon-member-roles
assert_crash_free
line confirmed_member_roles_pass

if [[ "$SDK" = 34 ]]; then
  for hero in false true; do
    tag=legacy-shell
    [[ "$hero" = false ]] || tag=horizon
    start user Light "$hero"
    enter "$personal"
    node 'Перейти в чат' >/dev/null
    if [[ "$hero" = true ]]; then
      assert_primary
      assert_no_attachment_search
      first_viewport_receipt generic-dm 'Перейти в чат'
    fi
    shot "dm-$tag-light"
    start channel Amoled "$hero"
    enter "$channel"
    node 'Перейти в канал' >/dev/null
    if [[ "$hero" = true ]]; then
      assert_primary
      assert_no_attachment_search
      first_viewport_receipt generic-channel 'Перейти в канал'
    fi
    shot "channel-$tag-amoled"
  done
  start self Light true
  dump
  check_absent 'Перейти в чат' 'Перейти в канал'
  shot self-settings-origin-control
  start saved Light true
  enter 'Избранное'
  node 'Перейти в чат' >/dev/null
  assert_primary
  assert_no_attachment_search
  first_viewport_receipt saved-chat-origin 'Перейти в чат'
  check_absent 'Секретный чат' 'Отправить подарок' 'Подарить подарок'
  shot self-chat-origin-horizon
  # The overflow may offer the ordinary chat delete action, but not foreign-peer actions.
  if point="$(node 'Ещё' 'Меню')"; then
    tap "$point"
    dump
    check_absent 'Заблокировать' 'Разблокировать' 'Пожаловаться' 'Жалоба'
    adb shell input keyevent KEYCODE_BACK
  fi
  tap "$(seek 'Перейти в чат')"
  dump
  node 'Успею до обеда.' >/dev/null
  assert_crash_free

  start group Dark true
  dump
  tap_in="$(node "$group")"
  command adb shell screenrecord --time-limit 12 --size 720x1560 /sdcard/horizon-return.mp4 \
    > "$RUNNER_TEMP/horizon-record.txt" 2>&1 &
  recorder=$!
  sleep 1
  tap "$tap_in"
  tap "$(seek 'Перейти в чат')"
  dump
  node 'Успею до обеда.' >/dev/null
  wait "$recorder"
  adb pull /sdcard/horizon-return.mp4 proof/group-real-return.mp4 >/dev/null
  python3 - <<'PY'
from pathlib import Path
p=Path('proof/group-real-return.mp4').read_bytes()
assert len(p)>30_000 and p[4:8]==b'ftyp' and b'moov' in p and b'mdat' in p
PY
  if command -v ffprobe >/dev/null; then
    ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,nb_frames \
      -of json proof/group-real-return.mp4 > proof/group-real-return-video.json
    jq -e '.streams[0] | .codec_name=="h264" and .width==720 and .height==1560 and (.nb_frames|tonumber)>2' \
      proof/group-real-return-video.json >/dev/null
  fi
  line same_fixture_dm_channel_self_and_screenrecord_pass
fi

guard_protected() {
  local fixture="$1" title="$2" id="$3"
  start "$fixture" Light true
  enter "$title"
  assert_no_attachment_search
  tap "$(seek 'Медиа')"
  tap "$(seek 'Открыть в чате')"
  dump
  node 'Сообщение 401' >/dev/null
  show_logs > "$RUNNER_TEMP/protected-$fixture.txt"
  grep -F "canonical chat=$id message=401 topic=51" "$RUNNER_TEMP/protected-$fixture.txt" \
    >> proof/protected-callbacks-only.txt
  if grep -Eq 'inline content opened|viewer rights|download file=|FATAL EXCEPTION' "$RUNNER_TEMP/protected-$fixture.txt"; then
    echo "Restricted fixture produced an unexpected callback" >&2
    return 1
  fi
  assert_crash_free
  line "$fixture canonical_only_no_sensitive_capture_pass"
}
guard_unknown() {
  local fixture="$1" title="$2"
  start "$fixture" Light true
  enter "$title"
  local i
  for i in 1 2 3; do
    check_absent 'Медиа' 'Файлы' 'Ссылки' 'Вложения' 'Все участники' 'Открыть в чате'
    adb shell input swipe "$((width / 2))" "$((height * 4 / 5))" "$((width / 2))" "$((height / 3))" 350
    sleep .8
    dump
  done
  assert_no_attachment_search
  assert_crash_free
  line "$fixture no_member_or_attachment_query_no_sensitive_capture_pass"
}
guard_protected protected "$group" 201
guard_unknown unknown "$group"
if [[ "$SDK" = 34 ]]; then
  guard_protected protected-user "$personal" 203
  guard_protected protected-channel "$channel" 202
  guard_unknown unknown-user "$personal"
  guard_unknown unknown-channel "$channel"
fi

start revoked Dark true
enter "$group"
tap "$(seek 'Все участники · 42' 'Все участники, 42' 'Все участники')"
pos="$(seek 'Список участников скрыт')"
test -n "$pos"
check_absent 'Анна Орлова' 'Владелец' 'Администратор'
show_logs > proof/revoked-callbacks-only.txt
grep -F 'members authorization revoked' proof/revoked-callbacks-only.txt >/dev/null
test "$(grep -c 'members offset=0 allowed=true' proof/revoked-callbacks-only.txt)" -eq 1
if grep -Fq 'allowed=false' proof/revoked-callbacks-only.txt; then
  echo "Denied membership unexpectedly started paging" >&2; exit 1
fi
assert_crash_free
line member_permission_revocation_pass

size 1280 720 1.0
for short in group user; do
  title="$group"
  [[ "$short" = group ]] || title="$personal"
  start "$short" Light true
  enter "$title"
  check_absent 'Медиа' 'Файлы' 'Ссылки' 'Другие вложения'
  tap "$(seek 'Вложения')"
  dump
  assert_primary
  assert_no_attachment_search
  shot "$short-wide-short-selector"
  assert_crash_free
done
line wide_short_group_and_generic_selector_pass

size 640 1136 1.65
start group Light true de-DE
enter "$group"
show_logs > proof/german-compact-localization.txt
grep -F 'localized Activity context and theme verified: de-DE' proof/german-compact-localization.txt >/dev/null
font="$(adb shell settings get system font_scale | tr -d '\r')"
test "$font" = 1.65
printf 'api=%s locale=de-DE font_scale=%s requested_screen=%sx%s\n' "$SDK" "$font" "$width" "$height" > proof/german-compact-scenario.txt
dump
shot group-compact-165-de-before
anchor="$(seek 'Anhänge')"
tap "$anchor"

# The system's accessibility tree contains the actual popup, not the underlying profile.
# Check native visible clickable rows (or climb to their clickable, enabled menu item parent).
german_menu_snapshot() {
  python3 - "$xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
parents = {child: parent for parent in root.iter() for child in list(parent)}
def box(node):
    if node is None:
        return None
    v = tuple(map(int, re.findall(r'\d+', node.get('bounds', ''))))
    return v if len(v)==4 and 0<=v[0]<v[2]<=640 and 0<=v[1]<v[3]<=1136 else None
for label in ('Medien', 'Dateien', 'Links'):
    for node in root.iter('node'):
        if (node.get('package') != 'com.beykus.beygram.dev' or label not in
                (node.get('text',''), node.get('content-desc','')) or box(node) is None):
            continue
        row = node
        while row is not None and row.get('clickable') != 'true':
            row = parents.get(row)
        row_box = box(row)
        if row_box and row.get('enabled') == 'true':
            l,t,r,b = row_box
            print(f'visible {label} {(l+r)//2} {(t+b)//2}')
seen = ('Medien', 'Dateien', 'Links')
for node in root.iter('node'):
    bounds = box(node)
    if node.get('package') == 'com.beykus.beygram.dev' and node.get('scrollable') == 'true' and bounds and any(
        item.get('text') in seen or item.get('content-desc') in seen for item in node.iter('node')
    ):
        l,t,r,b = bounds
        if b-t >= 112:
            print(f'scroll {(l+r)//2} {t+(b-t)*3//4} {t+(b-t)//4}')
            break
PY
}
seen_german=()
for attempt in 1 2 3 4; do
  dump
  shot "group-compact-165-de-popup-$attempt"
  german_menu_snapshot > "proof/german-compact-menu-$attempt.txt"
  for label in Medien Dateien Links; do
    if grep -Fq "visible $label " "proof/german-compact-menu-$attempt.txt"; then
      case " ${seen_german[*]} " in
        *" $label "*) ;;
        *) seen_german+=("$label") ;;
      esac
    fi
  done
  if [[ "${#seen_german[@]}" == 3 ]]; then
    printf 'german_visible_labels=%s first_draw=%s\n' "${seen_german[*]}" "$([[ "$attempt" == 1 ]] && echo yes || echo no)" >> proof/german-compact-scenario.txt
    break
  fi
  # Give the first popup one additional accessibility frame before scrolling.
  if [[ "$attempt" == 2 || "$attempt" == 3 ]]; then
    if scroll="$(awk '$1=="scroll" { print $2, $3, $4; exit }' "proof/german-compact-menu-$attempt.txt")" && [[ -n "$scroll" ]]; then
      read -r sx sy ey <<< "$scroll"
      [[ "$attempt" != 3 ]] || { tmp="$sy"; sy="$ey"; ey="$tmp"; }
      adb shell input swipe "$sx" "$sy" "$sx" "$ey" 400
      printf 'popup_scroll_after=%s %s,%s->%s\n' "$attempt" "$sx" "$sy" "$ey" >> proof/german-compact-scenario.txt
    fi
  fi
  sleep .6
done
if [[ "${#seen_german[@]}" != 3 ]]; then
  printf 'German popup missing reachable labels; observed: %s\n' "${seen_german[*]:-none}" >&2
  exit 1
fi
assert_crash_free
line german_compact_165_selector_pass

line static_profile_pass
}

# A failure in either surface retains its diagnostics and must never pass the combined gate.
# Run each in its own errexit scope, not in an if/&& list that suppresses Bash errexit in functions.
set +e
( set -e; run_static_profile )
static_rc=$?
adb logcat -d -b crash > proof/static-crashes.txt 2>&1
( set -e; source .github/qa/profile-horizon/run-cover.sh )
cover_rc=$?
adb logcat -d -b crash > proof/cover-crashes.txt 2>&1
set -e
line "static_rc=$static_rc cover_rc=$cover_rc"
[[ "$static_rc" == 0 && "$cover_rc" == 0 ]]
printf 'PROFILE_HORIZON_NATIVE_PASS api=%s protocol=3\n' "$SDK" | tee -a proof/scenarios.txt
