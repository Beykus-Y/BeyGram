#!/usr/bin/env python3
"""Read-only admission checks shared by DEV candidate build and promotion."""

import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from datetime import datetime
from pathlib import Path

from release_notes import android_version_code, read_version


WORKFLOW = ".github/workflows/android-dev-channel.yml"
FULL_SHA = re.compile(r"[0-9a-f]{40}")
ARCHIVE_DIGEST = re.compile(r"sha256:[0-9a-f]{64}")
DEV_PACKAGE = "com.beykus.beygram.dev"
APK = "BeyGram-dev-beta.apk"
MANIFEST = "manifest.json"
MAX_ARCHIVE_BYTES = 512 * 1024 * 1024
MAX_MANIFEST_BYTES = 64 * 1024


def sha(value):
    if not isinstance(value, str) or not FULL_SHA.fullmatch(value):
        raise ValueError("Expected a complete lowercase commit SHA")
    return value


def require_ancestor(commit, head, *, cwd=None):
    if subprocess.run(["git", "merge-base", "--is-ancestor", sha(commit), sha(head)],
                      cwd=cwd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
        raise ValueError("Expected commit is not proven to belong to the trusted DEV history")


def resolve(ref, event, workflow_sha, dev_sha, mode, candidate, *, cwd=None):
    if ref != "refs/heads/DEV" or event not in {"push", "workflow_dispatch"}:
        raise ValueError("This channel runs only from DEV push or DEV workflow dispatch")
    if event == "push":
        if mode or candidate:
            raise ValueError("Push must build its own DEV commit")
        mode = "publish"
    if mode not in {"candidate", "publish", "promote"}:
        raise ValueError("Unsupported DEV mode")
    require_ancestor(workflow_sha, dev_sha, cwd=cwd)
    if candidate:
        if mode != "candidate":
            raise ValueError("A historical commit is accepted only for a closed candidate")
        require_ancestor(candidate, workflow_sha, cwd=cwd)
    return mode, candidate or workflow_sha


def positive(value, field):
    if type(value) is not int or value <= 0:
        raise ValueError(f"Invalid source {field}")
    return value


def utc_timestamp(value):
    if not isinstance(value, str) or not re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ", value):
        raise ValueError("Invalid source artifact/run timestamp")
    return datetime.fromisoformat(value)


def artifact_name(run):
    return f"dev-signed-{positive(run.get('id'), 'run ID')}-{positive(run.get('run_attempt'), 'attempt')}"


def select_artifact(run, listing):
    attempt_start = utc_timestamp(run.get("run_started_at"))
    finished = utc_timestamp(run.get("updated_at"))
    artifacts = listing.get("artifacts")
    if (type(listing.get("total_count")) is not int or listing["total_count"] != 1
            or not isinstance(artifacts, list) or len(artifacts) != 1):
        raise ValueError("Expected exactly one artifact from the verified DEV run attempt")
    item = artifacts[0]
    source = item.get("workflow_run") or {}
    created = utc_timestamp(item.get("created_at"))
    size = positive(item.get("size_in_bytes"), "artifact size")
    digest = item.get("digest")
    repository_id = positive((run.get("repository") or {}).get("id"), "repository ID")
    if (item.get("name") != artifact_name(run) or item.get("expired") is not False
            or (source.get("id"), source.get("repository_id"), source.get("head_repository_id"),
                source.get("head_branch"), source.get("head_sha"))
                != (run["id"], repository_id, repository_id, "DEV", run.get("head_sha"))
            or not attempt_start <= created <= finished or size > MAX_ARCHIVE_BYTES
            or not isinstance(digest, str) or not ARCHIVE_DIGEST.fullmatch(digest)):
        raise ValueError("Signed artifact does not belong to this completed DEV run attempt")
    return positive(item.get("id"), "artifact ID"), digest, size


def validate_packaged_provenance(manifest, run):
    expected = (positive(run.get("id"), "run ID"), positive(run.get("run_attempt"), "attempt"),
                positive(run.get("run_number"), "run number"))
    actual = tuple(manifest.get(field) for field in ("runId", "runAttempt", "buildNumber"))
    if any(type(value) is not int for value in actual) or actual != expected:
        raise ValueError("Signed manifest is not bound to the exact DEV run, attempt and build number")


def verify_archive(archive, dest, run, listing):
    _, digest, size = select_artifact(run, listing)
    if archive.stat().st_size != size:
        raise ValueError("Downloaded DEV archive size does not match GitHub metadata")
    with archive.open("rb") as stream:
        if "sha256:" + hashlib.file_digest(stream, "sha256").hexdigest() != digest:
            raise ValueError("Downloaded DEV archive digest does not match GitHub metadata")
    with zipfile.ZipFile(archive) as packaged:
        if sorted(packaged.namelist()) != sorted((APK, MANIFEST)):
            raise ValueError("Expected exactly an APK and manifest in the signed DEV artifact")
        for name, limit in ((APK, MAX_ARCHIVE_BYTES), (MANIFEST, MAX_MANIFEST_BYTES)):
            if not 0 < packaged.getinfo(name).file_size <= limit:
                raise ValueError("Unexpected file size in the signed DEV artifact")
        validate_packaged_provenance(json.loads(packaged.read(MANIFEST)), run)
        dest.mkdir(exist_ok=False)
        # Exact entry names, never extract unknown paths from the archive.
        packaged.extract(MANIFEST, dest)
        packaged.extract(APK, dest)


def verify_badging(badging, base_version, build_number):
    code = android_version_code(base_version) + positive(build_number, "build number")
    package = [line for line in badging.splitlines() if line.startswith("package:")]
    parsed = re.fullmatch(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'(?:\s.*)?",
                         package[0]) if len(package) == 1 else None
    if not parsed or parsed.groups() != (DEV_PACKAGE, str(code), f"{base_version}-dev"):
        raise ValueError("APK package, versionCode or versionName does not match the authorized DEV build")
    return {"package": DEV_PACKAGE, "versionCode": code, "versionName": f"{base_version}-dev"}


def verify_source(run, *, run_id, workflow_id, repo, commit, dev_sha, preflight_dev_sha, workflow_sha, cwd=None):
    # Push can produce a signed closed candidate on a soft-blocked epoch. A
    # workflow_dispatch can also produce one via mode=candidate.
    if (run.get("id") != run_id or run.get("workflow_id") != workflow_id
            or run.get("path") != WORKFLOW or run.get("head_branch") != "DEV"
            or run.get("event") not in {"push", "workflow_dispatch"}
            or run.get("status") != "completed" or run.get("conclusion") != "success"
            or (run.get("repository") or {}).get("full_name") != repo
            or (run.get("head_repository") or {}).get("full_name") != repo):
        raise ValueError("Candidate run is not a successful build from this repository's DEV workflow")
    positive(run.get("run_attempt"), "attempt")
    positive(run.get("run_number"), "run number")
    require_ancestor(workflow_sha, preflight_dev_sha, cwd=cwd)
    require_ancestor(workflow_sha, dev_sha, cwd=cwd)
    require_ancestor(run.get("head_sha"), dev_sha, cwd=cwd)
    require_ancestor(commit, run.get("head_sha"), cwd=cwd)
    if run["event"] == "push" and commit != run["head_sha"]:
        raise ValueError("A DEV push must build the commit that triggered it")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    check = commands.add_parser("resolve")
    for field in ("ref", "event", "workflow-sha", "dev-sha", "mode", "candidate"):
        check.add_argument(f"--{field}", required=True)
    source = commands.add_parser("verify-source")
    for field in ("repo", "commit", "dev-sha", "preflight-dev-sha", "workflow-sha"):
        source.add_argument(f"--{field}", required=True)
    source.add_argument("--run-id", type=int, required=True)
    source.add_argument("--workflow-id", type=int, required=True)
    source.add_argument("--run-json", type=Path, required=True)
    for command in ("artifact-id", "extract-artifact"):
        artifact = commands.add_parser(command)
        artifact.add_argument("--run-json", type=Path, required=True)
        artifact.add_argument("--artifact-list", type=Path, required=True)
        if command == "extract-artifact":
            artifact.add_argument("--archive", type=Path, required=True)
            artifact.add_argument("--dest", type=Path, required=True)
    metadata = commands.add_parser("verify-badging")
    metadata.add_argument("--badging", type=Path, required=True)
    metadata.add_argument("--version-properties", type=Path, required=True)
    metadata.add_argument("--build-number", type=int, required=True)
    args = vars(parser.parse_args())
    command = args.pop("command")
    try:
        if command == "resolve":
            mode, commit = resolve(**args)
            print(f"mode={mode}\ncommit={commit}\ndev_head={args['dev_sha']}")
        elif command == "verify-badging":
            result = verify_badging(args["badging"].read_text(encoding="utf-8"),
                                    read_version(args["version_properties"]), args["build_number"])
            print(json.dumps(result))
        else:
            run = json.loads(args.pop("run_json").read_text(encoding="utf-8"))
            if command == "verify-source":
                verify_source(run, **args)
                print(artifact_name(run))
            else:
                listing = json.loads(args.pop("artifact_list").read_text(encoding="utf-8"))
                if command == "artifact-id":
                    print(select_artifact(run, listing)[0])
                else:
                    verify_archive(args["archive"], args["dest"], run, listing)
    except (ValueError, OSError, AttributeError, zipfile.BadZipFile) as error:
        parser.exit(1, f"::error::{error}\n")


if __name__ == "__main__":
    main()
