#!/usr/bin/env bash
set -euo pipefail
out="${1:-app/src/androidTest/assets/soundcloud-fixture}"
mkdir -p -- "$out"

# Deterministic synthetic tones only. The media enters the instrumentation APK, not the app or a release.
ffmpeg -nostdin -hide_banner -loglevel error -y -f lavfi \
  -i 'sine=frequency=660:sample_rate=44100:duration=24' -codec:a aac -b:a 64k \
  -f hls -hls_time 4 -hls_list_size 0 -hls_playlist_type vod -hls_segment_type fmp4 \
  -hls_segment_filename "$out/segment%02d.m4s" "$out/variant.m3u8"
ffmpeg -nostdin -hide_banner -loglevel error -y -f lavfi \
  -i 'sine=frequency=440:sample_rate=44100:duration=12' -codec:a aac -b:a 64k -movflags +faststart \
  "$out/progressive.m4a"
test -s "$out/segment05.m4s"
