#!/usr/bin/env python3
"""KISS/YAGNI DEV & Stable OTA gate backed by durable remote epoch tags (zero manual repo variables)."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Any

HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
HEX40_RE = re.compile(r"^[0-9a-f]{40}$")
DEV_PACKAGE = "com.beykus.beygram.dev"
DEFAULT_BASELINE_EPOCH = 60


class GateError(ValueError):
    """Raised when an OTA gate check fails."""


def _parse_positive_int(raw: Any, field: str) -> int:
    if raw is None or isinstance(raw, bool):
        raise GateError(f"Missing or invalid positive integer for {field}: {raw!r}.")
    if isinstance(raw, int):
        value = raw
    else:
        text = str(raw).strip()
        if not text or not re.fullmatch(r"[0-9]+", text):
            raise GateError(f"Invalid integer value for {field}: {raw!r}.")
        value = int(text)
    if value <= 0:
        raise GateError(f"{field} must be > 0, got {value}.")
    return value


def _require_hex(raw: str | None, pattern: re.Pattern[str], field: str) -> str:
    value = (raw or "").strip().lower()
    if not pattern.match(value):
        raise GateError(f"Invalid {field}: {raw!r}.")
    return value


def read_storage_epoch(manifest_path: Path) -> int:
    """Read and validate nested tdlib.storageEpoch from docs/tdlib-artifacts.json."""
    if not manifest_path.is_file():
        raise GateError(f"Missing TDLib manifest: {manifest_path}")
    try:
        data = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise GateError(f"Cannot read TDLib manifest {manifest_path}: {exc}") from exc
    if not isinstance(data, dict):
        raise GateError("TDLib manifest must be a JSON object.")
    tdlib = data.get("tdlib")
    if not isinstance(tdlib, dict):
        raise GateError("TDLib manifest is missing nested 'tdlib' object.")
    epoch = tdlib.get("storageEpoch")
    if type(epoch) is not int or epoch <= 0:
        raise GateError(f"Invalid tdlib.storageEpoch: {epoch!r}.")
    return epoch


def parse_epoch_tags(ls_remote_output: str, channel: str) -> int:
    """Return highest N from `refs/tags/tdlib-<channel>-epoch-<N>` lines, or 0 if none exist."""
    pattern = re.compile(rf"refs/tags/tdlib-{re.escape(channel)}-epoch-([0-9]+)$")
    highest = 0
    for line in ls_remote_output.splitlines():
        parts = line.strip().split()
        if len(parts) < 2:
            continue
        match = pattern.match(parts[1])
        if match:
            highest = max(highest, int(match.group(1)))
    return highest


def evaluate_publish_gate(
    *,
    candidate_epoch: int,
    tag_floor: int,
    latest_manifest_epoch: int = 0,
    allow_epoch_bump: bool = False,
    soft_block_epoch_bump: bool = False,
    baseline_epoch: int = DEFAULT_BASELINE_EPOCH,
) -> dict[str, Any]:
    """
    Evaluate whether an OTA release may be published:
    - Normal updates (candidate_epoch == durable_floor) publish automatically.
    - Incompatible downgrades/reverts (candidate_epoch < durable_floor) are always blocked.
    - StorageEpoch bumps (candidate_epoch > durable_floor) are blocked on automatic push and
      allowed only via explicit promotion/approval (recording the new durable tag first).
      When soft_block_epoch_bump=True, returns allowed=False so closed artifact runs succeed
      and can be promoted directly without rebuilding.
    """
    epoch = _parse_positive_int(candidate_epoch, "candidate_epoch")
    if tag_floor < 0 or latest_manifest_epoch < 0 or baseline_epoch <= 0:
        raise GateError("Epoch floors must be non-negative (baseline > 0).")

    durable_floor = max(tag_floor, latest_manifest_epoch, baseline_epoch)
    if epoch < durable_floor:
        raise GateError(
            f"Candidate storageEpoch {epoch} is below durable floor {durable_floor}; refusing incompatible downgrade/revert."
        )
    if epoch > durable_floor and not allow_epoch_bump:
        if soft_block_epoch_bump:
            return {
                "allowed": False,
                "reason": "epoch_bump_requires_promotion",
                "durableFloor": durable_floor,
                "nextFloor": epoch,
                "recordEpochTag": False,
            }
        raise GateError(
            f"storageEpoch bump ({durable_floor} -> {epoch}) requires closed-candidate acceptance and explicit promotion/approval."
        )
    return {
        "allowed": True,
        "durableFloor": durable_floor,
        "nextFloor": epoch,
        "recordEpochTag": (tag_floor < epoch),
    }


def verify_promotion(
    *,
    manifest_path: Path,
    apk_path: Path,
    expected_apk_sha256: str,
    expected_commit: str,
    expected_signer_sha256: str,
    actual_apk_package: str,
    actual_apk_version_code: int,
    actual_apk_version_name: str,
    actual_apk_signers: list[str],
    actual_run_id: str,
    latest_published_build_number: int,
    latest_published_version_code: int,
    tag_floor: int,
    latest_manifest_epoch: int = 0,
) -> dict[str, Any]:
    """Validate an already-signed closed candidate artifact before public prerelease promotion."""
    if not manifest_path.is_file():
        raise GateError(f"Missing candidate manifest: {manifest_path}")
    if not apk_path.is_file():
        raise GateError(f"Missing candidate APK: {apk_path}")

    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        raise GateError(f"Malformed manifest JSON: {exc}") from exc

    if not isinstance(manifest, dict):
        raise GateError("Candidate manifest must be a JSON object.")

    exp_sha = _require_hex(expected_apk_sha256, HEX64_RE, "expected_apk_sha256")
    exp_commit = _require_hex(expected_commit, HEX40_RE, "expected_commit")
    exp_signer = _require_hex(expected_signer_sha256, HEX64_RE, "expected_signer_sha256")
    exp_run_id = _parse_positive_int(actual_run_id, "actual_run_id")

    if manifest.get("package") != DEV_PACKAGE:
        raise GateError(f"Unexpected manifest package: {manifest.get('package')!r}")

    man_signer = _require_hex(manifest.get("signerSha256"), HEX64_RE, "manifest.signerSha256")
    if man_signer != exp_signer:
        raise GateError(f"manifest.signerSha256 {man_signer} != expected {exp_signer}.")

    man_sha = _require_hex(manifest.get("sha256"), HEX64_RE, "manifest.sha256")
    if man_sha != exp_sha:
        raise GateError(f"manifest.sha256 {man_sha} != expected {exp_sha}.")

    man_commit = _require_hex(manifest.get("commit"), HEX40_RE, "manifest.commit")
    if man_commit != exp_commit:
        raise GateError(f"manifest.commit {man_commit} != expected {exp_commit}.")

    man_run_id = _parse_positive_int(manifest.get("runId"), "manifest.runId")
    if man_run_id != exp_run_id:
        raise GateError(f"manifest.runId {man_run_id} != promoted runId {exp_run_id}.")

    man_build = _parse_positive_int(manifest.get("buildNumber"), "manifest.buildNumber")
    man_code = _parse_positive_int(manifest.get("versionCode"), "manifest.versionCode")
    man_size = _parse_positive_int(manifest.get("size"), "manifest.size")
    man_epoch = _parse_positive_int(manifest.get("storageEpoch"), "manifest.storageEpoch")
    man_vname = str(manifest.get("versionName") or "").strip()
    if not man_vname:
        raise GateError("manifest.versionName is empty.")

    actual_bytes = apk_path.read_bytes()
    actual_sha = hashlib.sha256(actual_bytes).hexdigest().lower()
    if actual_sha != exp_sha:
        raise GateError(f"APK sha256 {actual_sha} != expected {exp_sha}.")
    if len(actual_bytes) != man_size:
        raise GateError(f"APK size {len(actual_bytes)} != manifest.size {man_size}.")

    if actual_apk_package != DEV_PACKAGE:
        raise GateError(f"APK package {actual_apk_package!r} != {DEV_PACKAGE!r}.")
    if actual_apk_version_code != man_code:
        raise GateError(f"APK versionCode {actual_apk_version_code} != manifest.versionCode {man_code}.")
    if actual_apk_version_name != man_vname:
        raise GateError(f"APK versionName {actual_apk_version_name!r} != manifest.versionName {man_vname!r}.")

    normalized_signers = sorted({s.strip().lower() for s in actual_apk_signers if s.strip()})
    if normalized_signers != [exp_signer]:
        raise GateError(f"APK signers {normalized_signers!r} != [{exp_signer!r}].")

    if latest_published_build_number < 0 or latest_published_version_code < 0:
        raise GateError("Latest published buildNumber and versionCode must be >= 0.")
    if man_build <= latest_published_build_number:
        raise GateError(
            f"Candidate buildNumber {man_build} is not newer than latest published {latest_published_build_number}."
        )
    if man_code <= latest_published_version_code:
        raise GateError(
            f"Candidate versionCode {man_code} is not newer than latest published {latest_published_version_code}."
        )

    gate = evaluate_publish_gate(
        candidate_epoch=man_epoch,
        tag_floor=tag_floor,
        latest_manifest_epoch=latest_manifest_epoch,
        allow_epoch_bump=True,
    )

    return {
        "buildNumber": man_build,
        "tag": f"dev-{man_build}",
        "commit": man_commit,
        "versionCode": man_code,
        "versionName": man_vname,
        "storageEpoch": man_epoch,
        "sha256": actual_sha,
        "size": man_size,
        "runId": man_run_id,
        "recordEpochTag": gate["recordEpochTag"],
    }


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="DEV & Stable OTA release gate checks")
    sub = parser.add_subparsers(dest="command", required=True)

    p_read = sub.add_parser("read-storage-epoch")
    p_read.add_argument("--manifest", type=Path, required=True)

    p_tags = sub.add_parser("parse-epoch-tags")
    p_tags.add_argument("--channel", choices=["dev", "stable"], required=True)

    p_check = sub.add_parser("check-publish")
    p_check.add_argument("--candidate-epoch", type=int, required=True)
    p_check.add_argument("--tag-floor", type=int, required=True)
    p_check.add_argument("--latest-manifest-epoch", type=int, default=0)
    p_check.add_argument("--allow-epoch-bump", action="store_true")
    p_check.add_argument("--soft-block-epoch-bump", action="store_true")

    p_promo = sub.add_parser("verify-promotion")
    p_promo.add_argument("--manifest", type=Path, required=True)
    p_promo.add_argument("--apk", type=Path, required=True)
    p_promo.add_argument("--expected-apk-sha256", required=True)
    p_promo.add_argument("--expected-commit", required=True)
    p_promo.add_argument("--expected-signer-sha256", required=True)
    p_promo.add_argument("--actual-apk-package", required=True)
    p_promo.add_argument("--actual-apk-version-code", type=int, required=True)
    p_promo.add_argument("--actual-apk-version-name", required=True)
    p_promo.add_argument("--actual-apk-signers", required=True)
    p_promo.add_argument("--actual-run-id", required=True)
    p_promo.add_argument("--latest-published-build-number", type=int, required=True)
    p_promo.add_argument("--latest-published-version-code", type=int, required=True)
    p_promo.add_argument("--tag-floor", type=int, required=True)
    p_promo.add_argument("--latest-manifest-epoch", type=int, default=0)
    return parser


def main(argv: list[str] | None = None) -> int:
    args = _build_parser().parse_args(argv)
    try:
        if args.command == "read-storage-epoch":
            print(read_storage_epoch(args.manifest))
            return 0
        if args.command == "parse-epoch-tags":
            print(parse_epoch_tags(sys.stdin.read(), args.channel))
            return 0
        if args.command == "check-publish":
            result = evaluate_publish_gate(
                candidate_epoch=args.candidate_epoch,
                tag_floor=args.tag_floor,
                latest_manifest_epoch=args.latest_manifest_epoch,
                allow_epoch_bump=args.allow_epoch_bump,
                soft_block_epoch_bump=args.soft_block_epoch_bump,
            )
            print(json.dumps(result))
            return 0
        if args.command == "verify-promotion":
            summary = verify_promotion(
                manifest_path=args.manifest,
                apk_path=args.apk,
                expected_apk_sha256=args.expected_apk_sha256,
                expected_commit=args.expected_commit,
                expected_signer_sha256=args.expected_signer_sha256,
                actual_apk_package=args.actual_apk_package,
                actual_apk_version_code=args.actual_apk_version_code,
                actual_apk_version_name=args.actual_apk_version_name,
                actual_apk_signers=args.actual_apk_signers.split(","),
                actual_run_id=args.actual_run_id,
                latest_published_build_number=args.latest_published_build_number,
                latest_published_version_code=args.latest_published_version_code,
                tag_floor=args.tag_floor,
                latest_manifest_epoch=args.latest_manifest_epoch,
            )
            print(json.dumps(summary))
            return 0
    except GateError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1
    return 1


if __name__ == "__main__":
    sys.exit(main())
