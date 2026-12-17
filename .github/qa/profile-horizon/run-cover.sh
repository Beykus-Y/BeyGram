# Sourced once after exact APK installation, inside its own fail-closed shell.
# Keep untouched full frames; Python compares actual app pixels, not a simulated shader.
size 720 1560 1.0
py=python3
if ! "$py" -c 'from PIL import Image, ImageChops' 2>/dev/null; then
  "$py" -m venv "$RUNNER_TEMP/horizon-pixel-venv"
  py="$RUNNER_TEMP/horizon-pixel-venv/bin/python"
  "$py" -m pip --disable-pip-version-check --only-binary=:all: install Pillow==11.3.0
fi
"$py" -c 'from PIL import Image, ImageChops'
cover_button='Тест: пауза / продолжить'
cover_logs() { adb logcat -d -s 'BGProfileCoverFixture:I' 'BGProfileFixture:I' 'AndroidRuntime:E' '*:S'; }
cover_state() { cover_logs > "proof/cover-$1-log.txt"; assert_crash_free; }
cover_launch() {
  start user Dark true ru-RU --es coverProof "$1"
  sleep 1.25
  dump
  node "$personal" >/dev/null
  node 'Перейти в чат' >/dev/null
  node "$cover_button" >/dev/null
  cover_logs > "$RUNNER_TEMP/cover-launch-log.txt"
  grep -F 'localized Activity context and theme verified: ru-RU' "$RUNNER_TEMP/cover-launch-log.txt" >/dev/null
  grep -F "scenario=$1 systemReducedMotion=" "$RUNNER_TEMP/cover-launch-log.txt" >/dev/null
}
cover_frames() {
  local id="$1" frame
  for frame in 1 2 3; do
    shot "cover-$id-$frame"
    sleep .67
  done
  cover_state "$id"
}
cover_launch playing
cover_frames playing
if [[ "$SDK" == 34 ]]; then
  grep -F 'projection audible=true scenario=playing' proof/cover-playing-log.txt >/dev/null
  # A real UI tap pauses then resumes the synthetic stream in this *same* Activity instance.
  tap "$(node "$cover_button")"
  dump
  cover_frames tapped-pause
  grep -F 'projection audible=false scenario=playing' proof/cover-tapped-pause-log.txt >/dev/null
  tap "$(node "$cover_button")"
  sleep 1.2
  dump
  cover_frames resumed
  test "$(grep -cF 'projection audible=true scenario=playing' proof/cover-resumed-log.txt)" -ge 2

  adb logcat -c
  adb shell settings put global animator_duration_scale 0
  sleep 1.2
  dump
  cover_frames reduced
  grep -F 'scenario=playing systemReducedMotion=true' proof/cover-reduced-log.txt >/dev/null
  grep -F 'observe stop scenario=playing' proof/cover-reduced-log.txt >/dev/null
  adb shell settings put global animator_duration_scale 1
  sleep 1.3
  cover_logs > "$RUNNER_TEMP/cover-motion-restored.txt"
  grep -F 'scenario=playing systemReducedMotion=false' "$RUNNER_TEMP/cover-motion-restored.txt" >/dev/null
  grep -F 'projection audible=true scenario=playing' "$RUNNER_TEMP/cover-motion-restored.txt" >/dev/null

  adb logcat -c
  adb shell dumpsys battery unplug
  adb shell cmd power set-mode 1
  sleep 2
  saver="$(adb shell settings get global low_power | tr -d '\r')"
  test "$saver" = 1
  printf 'saver_on=%s\n' "$saver" >> proof/cover-settings.txt
  dump
  cover_frames saver
  grep -F 'observe stop scenario=playing' proof/cover-saver-log.txt >/dev/null
  adb shell cmd power set-mode 0
  adb shell dumpsys battery reset
  sleep 1.4
  saver="$(adb shell settings get global low_power | tr -d '\r')"
  test "$saver" = 0
  printf 'saver_off=%s\n' "$saver" >> proof/cover-settings.txt
  dump
  cover_frames saver-restored
  grep -F 'projection audible=true scenario=playing' proof/cover-saver-restored-log.txt >/dev/null

  # Prove foreground/lifecycle cessation without capturing the launcher or any external screen.
  adb logcat -c
  adb shell input keyevent KEYCODE_HOME
  sleep 1.5
  adb shell dumpsys activity activities > "$RUNNER_TEMP/cover-background-activities.txt"
  if grep -Ei '(topResumedActivity|mResumedActivity|mTopResumedActivity)[[:space:]]*[:=]' \
     "$RUNNER_TEMP/cover-background-activities.txt" | grep -F "$component "; then
    echo 'profile is still foreground after HOME' >&2; exit 1
  fi
  cover_state background
  grep -F 'observe stop scenario=playing' proof/cover-background-log.txt >/dev/null
  adb shell am start -W -f 0x24000000 -n "$component" --es kind user --es mode Dark \
    --es locale ru-RU --es coverProof playing > "$RUNNER_TEMP/cover-resume-result.txt"
  test "$(awk '/^Status:/{print $2}' "$RUNNER_TEMP/cover-resume-result.txt")" = ok
  sleep 1.5
  dump
  cover_frames foreground-restored
  grep -F 'projection audible=true scenario=playing' proof/cover-foreground-restored-log.txt >/dev/null

  # Android records continuation and genuine phase movement, not composited demo footage.
  command adb shell screenrecord --time-limit 8 --size 720x1560 /sdcard/horizon-live.mp4 \
    > "$RUNNER_TEMP/horizon-live-record.txt" 2>&1 &
  live_record=$!
  wait "$live_record"
  adb pull /sdcard/horizon-live.mp4 proof/cover-real-api34.mp4 >/dev/null
  "$py" - <<'PY'
from pathlib import Path
p = Path('proof/cover-real-api34.mp4').read_bytes()
assert len(p)>30_000 and p[4:8]==b'ftyp' and b'moov' in p and b'mdat' in p
PY
  if command -v ffprobe >/dev/null; then
    ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,nb_frames \
      -of json proof/cover-real-api34.mp4 > proof/cover-real-api34-video.json
    jq -e '.streams[0] | .codec_name=="h264" and .width==720 and .height==1560 and (.nb_frames|tonumber)>2' \
      proof/cover-real-api34-video.json >/dev/null
  fi

  for scenario in paused buffering other-owner other-account other-file no-track covered motion-off; do
    cover_launch "$scenario"
    cover_frames "$scenario"
    file="proof/cover-$scenario-log.txt"
    case "$scenario" in
      paused|buffering|other-owner|other-account|other-file)
        grep -F "projection audible=false scenario=$scenario" "$file" >/dev/null ;;
      *)
        ! grep -F 'observe start' "$file" || exit 1 ;;
    esac
    ! grep -F 'projection audible=true' "$file" || exit 1
  done
else
  test "$SDK" = 30
  ! grep -F 'observe start' proof/cover-playing-log.txt || exit 1
  cover_launch no-track
  cover_frames no-track
  ! grep -F 'observe start' proof/cover-no-track-log.txt || exit 1
fi

"$py" .github/qa/profile-horizon/check-cover.py "$SDK"
line cover_runtime_and_exact_static_controls_pass
