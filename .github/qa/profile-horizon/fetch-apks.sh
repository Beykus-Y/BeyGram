#!/usr/bin/env bash
set -euo pipefail

tmp="$(mktemp -d "$RUNNER_TEMP/horizon-input.XXXXXXXX")"
mkdir -p proof
pins=.github/qa/profile-horizon/pins.json
api="repos/$GITHUB_REPOSITORY"
test "$GITHUB_REPOSITORY" = "Beykus-Y/BeyGram"
test "$(git rev-parse HEAD)" = "$GITHUB_SHA"
tools="$(find "$ANDROID_HOME/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
test -x "$tools"

fetch_one() {
  local scenario="$1" row head base synthetic tree run id digest comment
  row="$(jq -cer --arg scenario "$scenario" '.[$scenario]' "$pins")"
  head="$(jq -er .head <<< "$row")"; base="$(jq -er .base <<< "$row")"
  synthetic="$(jq -er .checkout <<< "$row")"; tree="$(jq -er .tree <<< "$row")"
  run="$(jq -er .run <<< "$row")"; id="$(jq -er .artifact <<< "$row")"; digest="$(jq -er .digest <<< "$row")"
  [[ "$head" =~ ^[0-9a-f]{40}$ && "$base" =~ ^[0-9a-f]{40}$ && "$synthetic" =~ ^[0-9a-f]{40}$ && "$tree" =~ ^[0-9a-f]{40}$ ]]
  [[ "$run" =~ ^[0-9]+$ && "$id" =~ ^[0-9]+$ && "$digest" =~ ^[0-9a-f]{64}$ ]]
  gh api "$api/actions/runs/$run" > "$tmp/$scenario-run.json"
  jq -e --arg head "$head" '
      .event == "pull_request" and .workflow_id == 386697537 and
      .head_repository.full_name == "Beykus-Y/BeyGram" and
      .head_sha == $head and .status == "completed" and .conclusion == "success"
    ' "$tmp/$scenario-run.json" > /dev/null
  gh api "$api/git/commits/$synthetic" > "$tmp/$scenario-checkout.json"
  jq -e --arg b "$base" --arg h "$head" --arg t "$tree" '
    (.parents | map(.sha)) == [$b,$h] and .tree.sha == $t
    ' "$tmp/$scenario-checkout.json" >/dev/null
  test "$(gh api "$api/git/commits/$head" --jq .tree.sha)" = "$tree"
  gh api "$api/actions/runs/$run/artifacts?per_page=100" > "$tmp/$scenario-artifacts.json"
  jq -e --argjson id "$id" --arg d "sha256:$digest" --arg name "beygram-dev-debug-$synthetic" '
     [.artifacts[] | select(.id == $id and .name == $name and .digest == $d and .expired == false)] | length == 1
    ' "$tmp/$scenario-artifacts.json" >/dev/null
  gh api "$api/actions/artifacts/$id/zip" > "$tmp/$scenario.zip"
  printf '%s  %s\n' "$digest" "$tmp/$scenario.zip" | sha256sum -c
  python3 - "$tmp/$scenario.zip" "$tmp/$scenario.apk" <<'PY'
import shutil, sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    apk = [e for e in z.infolist() if e.filename == 'BeyGram-dev-debug.apk']
    assert len(apk) == 1 and 1_000_000 < apk[0].file_size < 200_000_000
    with z.open(apk[0]) as source, open(sys.argv[2], 'xb') as dest:
        shutil.copyfileobj(source, dest)
PY
  "$tools" verify --print-certs "$tmp/$scenario.apk" > "proof/$scenario-apksigner.txt"
  test "$(grep -c 'certificate SHA-256 digest:' "proof/$scenario-apksigner.txt")" -eq 1
  (
    cd "$tmp"
    sha256sum "$scenario.apk"
  ) >> proof/apk-sha256.txt
  jq -c --arg case "$scenario" '. + {case:$case}' <<< "$row" >> proof/source.ndjson
}

if [[ "$SDK" = "34" ]]; then fetch_one baseline; fi
fetch_one candidate
echo "HORIZON_APK_DIR=$tmp" >> "$GITHUB_ENV"
echo "fixture=synthetic local profiles and assets only; no Telegram account or guest network" >> proof/source.txt
