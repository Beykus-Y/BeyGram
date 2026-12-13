#!/usr/bin/env bash
# Called only by the serialized, trusted Stable publish job after artifact/signature/package validation.
set -euo pipefail

tag="v$VERSION"
apk_name="BeyGram-$VERSION-prod-release.apk"
notes_file="$RUNNER_TEMP/beygram-release-notes.md"
test -s "$notes_file"
test -s "apks/$apk_name"
jq -e --arg apk "$apk_name" --arg version "$VERSION" \
  '.apkName == $apk and .versionName == $version' apks/BeyGram-stable-update.json >/dev/null

# Read-only tag/release preflight, including idempotent public release retries.
tag_err="$RUNNER_TEMP/tag.err"
if tag_sha=$(gh api --method GET "repos/$GITHUB_REPOSITORY/commits/$tag" --jq .sha 2>"$tag_err"); then
  [[ "$tag_sha" =~ ^[0-9a-f]{40}$ ]]
elif grep -qE 'HTTP (404|422)' "$tag_err"; then
  tag_sha=""
else
  echo '::error::Cannot verify the Stable release tag.' >&2
  exit 1
fi
if [ -n "$tag_sha" ] && [ "$tag_sha" != "$GITHUB_SHA" ]; then
  echo '::error::Stable version tag points to another commit.' >&2
  exit 1
fi

release_err="$RUNNER_TEMP/release.err"
release_exists=false
if release=$(gh release view "$tag" --repo "$GITHUB_REPOSITORY" --json isDraft,assets 2>"$release_err"); then
  release_exists=true
  draft=$(jq -er '.isDraft | if type == "boolean" then tostring else error("invalid isDraft") end' <<< "$release")
  if [ "$draft" = false ]; then
    # Public releases are immutable and a retry must not advance any durable epoch.
    jq -e --arg apk "$apk_name" '([.assets[].name] | index($apk) != null) and
      ([.assets[].name] | index("BeyGram-stable-update.json") != null)' <<< "$release" >/dev/null
    echo "::notice::Release $tag is already published; leaving it unchanged."
    exit 0
  fi
elif ! grep -qiE '(^release not found$|HTTP 404)' "$release_err"; then
  echo '::error::Cannot verify whether a Stable release already exists.' >&2
  exit 1
fi

# Re-read the floor directly before mutation, inside the single Stable publisher lock.
remote="https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
tags=$(git ls-remote --tags "$remote" 'refs/tags/tdlib-stable-epoch-*')
tag_floor=$(printf '%s\n' "$tags" | python3 scripts/dev_ota_gate.py parse-epoch-tags --channel stable)
epoch=$(python3 scripts/dev_ota_gate.py read-storage-epoch --manifest docs/tdlib-artifacts.json)
approval=()
if [ "$GITHUB_EVENT_NAME" = workflow_dispatch ] && [ "${APPROVE_STORAGE_EPOCH:-}" = "$epoch" ]; then
  approval+=(--allow-epoch-bump)
fi
gate=$(python3 scripts/dev_ota_gate.py check-publish --candidate-epoch "$epoch" \
  --tag-floor "$tag_floor" --latest-manifest-epoch 0 "${approval[@]}")
record=$(jq -er '.recordEpochTag | if type == "boolean" then tostring else error("invalid epoch gate") end' <<< "$gate")
if [ "$record" = true ]; then
  git push "$remote" "$GITHUB_SHA:refs/tags/tdlib-stable-epoch-$epoch"
fi

if [ "$release_exists" = true ]; then
  gh release edit "$tag" --repo "$GITHUB_REPOSITORY" \
    --title "BeyGram $VERSION" --notes-file "$notes_file"
else
  gh release create "$tag" --repo "$GITHUB_REPOSITORY" \
    --target "$GITHUB_SHA" --title "BeyGram $VERSION" --notes-file "$notes_file" --draft
fi
gh release upload "$tag" "apks/$apk_name" "apks/BeyGram-stable-update.json" \
  --repo "$GITHUB_REPOSITORY" --clobber
assets=$(gh release view "$tag" --repo "$GITHUB_REPOSITORY" --json assets)
jq -e --arg apk "$apk_name" '([.assets[].name] | index($apk) != null) and
  ([.assets[].name] | index("BeyGram-stable-update.json") != null)' <<< "$assets" >/dev/null
gh release edit "$tag" --repo "$GITHUB_REPOSITORY" --draft=false
