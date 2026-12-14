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
    # Test APK only. Offline FFmpeg lavfi bars/tone recipe is recorded in the
    # preceding QA version, with no external media. The digest binds the proven
    # H.264/AAC stream properties and 24/96/520 KiB prefix PTS.
    python3 - "$clip" <<'PY'
import hashlib, pathlib, struct, sys
data = pathlib.Path(sys.argv[1]).read_bytes()
assert len(data) == 763_927, "unexpected QA fixture size"
digest = hashlib.sha256(data).hexdigest()
assert digest == "8d618f81349968e7e1cdedfa0e56900a84e58bde451e4f54ba2289130fa5a9d1", "unexpected QA fixture digest"
atoms = {}
pos = 0
while pos < len(data):
    size, kind = struct.unpack_from(">I4s", data, pos)
    assert size >= 8 and pos + size <= len(data), "invalid QA fixture atom"
    assert kind not in atoms, "duplicate QA fixture atom"
    atoms[kind] = (pos, size)
    pos += size
moov, length = atoms[b"moov"]
assert (moov, length) == (32, 12_423), "QA fixture moov changed"
assert moov < atoms[b"mdat"][0] and moov + length < 24 * 1024, "initial prefix must include the complete moov"
print(f"BG_VIDEO_QA_FIXTURE_OK sha256={digest} bytes={len(data)} moov={moov}:{length}")
PY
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
