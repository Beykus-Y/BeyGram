#!/usr/bin/env bash
set -euo pipefail

validator=scripts/qa/verify-video-buffer-1121.cjs
clip=app/src/androidTest/assets/video-buffer-qa-1121.mp4
qa_dir="$RUNNER_TEMP/bgvideo-buffer-qa"
mkdir -p "$qa_dir"

case "${1:-}" in
  fixture)
    node "$validator" --fixtures
    test "$GITHUB_EVENT_NAME" = pull_request
    grep -qx 'telegramApiId=0' secrets.properties
    grep -qx 'telegramApiHash=' secrets.properties
    grep -qx 'yandexMusicClientId=' secrets.properties
    grep -qx 'yandexMusicClientSecret=' secrets.properties
    grep -qx 'yandexMusicLyricsSignKey=' secrets.properties
    printf 'diagnosticsApiBaseUrl=\n' >> secrets.properties
    mkdir -p "$(dirname "$clip")"
    # Synthetic bars and tone, generated entirely offline; no downloaded media.
    ffmpeg -hide_banner -loglevel error -y \
      -f lavfi -i testsrc2=size=320x180:rate=24:duration=16 \
      -f lavfi -i sine=frequency=440:sample_rate=48000:duration=16 \
      -map 0:v:0 -map 1:a:0 -c:v libx264 -pix_fmt yuv420p -b:v 320k \
      -minrate 320k -maxrate 320k -bufsize 320k -x264-params 'nal-hrd=cbr:force-cfr=1:scenecut=0' \
      -g 24 -keyint_min 24 -threads:v 1 -c:a aac -b:a 48k -movflags +faststart -map_metadata -1 \
      -f mp4 "$clip"
    ffprobe -v error -show_entries stream=codec_name,width,height,r_frame_rate,duration -of json "$clip" > "$qa_dir/fixture.json"
    python3 - "$clip" "$qa_dir/fixture.json" <<'PY'
import hashlib, json, pathlib, struct, subprocess, sys
data = pathlib.Path(sys.argv[1]).read_bytes()
streams = json.loads(pathlib.Path(sys.argv[2]).read_text())["streams"]
assert 650_000 <= len(data) <= 900_000, "duration/bitrate changed"
assert [(s["codec_name"], round(float(s["duration"]))) for s in streams] == [("h264",16),("aac",16)]
assert [streams[0][key] for key in ["width","height","r_frame_rate"]] == [320,180,"24/1"]
atoms = {}
pos = 0
while pos < len(data):
    size, kind = struct.unpack_from(">I4s", data, pos)
    assert size >= 8 and pos + size <= len(data)
    atoms[kind] = (pos, size)
    pos += size
moov, length = atoms[b"moov"]
assert moov < atoms[b"mdat"][0] and moov + length < 24 * 1024, "initial prefix must include the complete moov"
packets = json.loads(subprocess.check_output([
    "ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
    "packet=pts_time,pos,size", "-of", "json", sys.argv[1]
]))["packets"]
def last_pts(cut):
    return max(float(p["pts_time"]) for p in packets if int(p["pos"]) + int(p["size"]) <= cut)
pts = [last_pts(cut * 1024) for cut in (24, 96, 520)]
assert 0 <= pts[0] < 0.5 and 1 < pts[1] < 4 and 8 < pts[2] < 12, "invalid prefill/starvation/seek prefixes"
print(f"BG_VIDEO_QA_FIXTURE_OK sha256={hashlib.sha256(data).hexdigest()} bytes={len(data)} moov={moov}:{length} prefix_pts_s={pts}")
PY
    ffmpeg -version | sed -n '1p'
    ;;
  device)
    test "$GITHUB_EVENT_NAME" = pull_request
    sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
    avdmanager="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
    export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
    system_image='system-images;android-30;google_apis;x86_64'
    test -c /dev/kvm
    sudo chmod a+rw /dev/kvm
    "$sdkmanager" --install emulator platform-tools "$system_image"
    emulator -accel-check
    ANDROID_AVD_HOME="$(mktemp -d "$qa_dir/avd.XXXXXX")"
    export ANDROID_AVD_HOME
    timeout 45 "$avdmanager" create avd --name video_buffer_qa --package "$system_image" --device pixel_2 </dev/null
    test -s "$ANDROID_AVD_HOME/video_buffer_qa.ini"
    timeout 15 emulator -list-avds | grep -Fx video_buffer_qa
    emulator -avd video_buffer_qa -no-window -no-audio -no-snapshot -no-boot-anim \
      -accel on -gpu swiftshader_indirect -port 5554 > "$qa_dir/emulator.txt" 2>&1 &
    pid=$!
    trap 'kill "$pid" 2>/dev/null || true' EXIT
    export ANDROID_SERIAL=emulator-5554
    if ! timeout 300 bash -c '
      while kill -0 "$1" 2>/dev/null; do
        if [[ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" == 1 ]]; then exit 0; fi
        sleep 3
      done
      exit 1
    ' qa-boot "$pid"; then
      tail -n 120 "$qa_dir/emulator.txt"
      exit 1
    fi
    guest_abis="$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')"
    [[ ",$guest_abis," == *",arm64-v8a,"* ]]
    adb root
    timeout 30 adb wait-for-device
    test "$(adb shell id -u | tr -d '\r')" = 0
    adb shell 'iptables -I OUTPUT 1 ! -o lo -j REJECT && ip6tables -I OUTPUT 1 ! -o lo -j REJECT'
    adb shell 'iptables -C OUTPUT ! -o lo -j REJECT && ip6tables -C OUTPUT ! -o lo -j REJECT'
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    app=app/build/outputs/apk/dev/debug/app-dev-debug.apk
    test_apk=app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk
    test -s "$app" && test -s "$test_apk"
    adb install -t "$app"
    adb install -t "$test_apk"
    timeout 380 adb shell am instrument -w -r \
      -e class com.beykus.beygram.ui.screens.chat.VideoStartBufferQaTest \
      com.beykus.beygram.dev.test/androidx.test.runner.AndroidJUnitRunner | tee "$qa_dir/raw.txt"
    adb logcat -d -v raw -s 'BGVideoBufferQa:I' '*:S' | tr -d '\r' |
      grep -E '^BG_VIDEO_QA_(ROW |CONTROLS_OK )' > "$qa_dir/rows.txt"
    node "$validator" "$qa_dir/raw.txt" "$qa_dir/rows.txt" | tee "$qa_dir/summary.json"
    echo "BG_VIDEO_QA_EMULATED_ACCEPTED guest_abis=$guest_abis"
    ;;
  *) exit 2 ;;
esac
