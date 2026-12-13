#!/usr/bin/env python3
"""Read-only admission checks shared by DEV candidate build and promotion."""

import argparse
import json
import re
import subprocess
from pathlib import Path


WORKFLOW = ".github/workflows/android-dev-channel.yml"
FULL_SHA = re.compile(r"[0-9a-f]{40}")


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
    args = vars(parser.parse_args())
    command = args.pop("command")
    try:
        if command == "resolve":
            mode, commit = resolve(**args)
            print(f"mode={mode}\ncommit={commit}\ndev_head={args['dev_sha']}")
        else:
            run = json.loads(args.pop("run_json").read_text(encoding="utf-8"))
            verify_source(run, **args)
    except (ValueError, OSError, AttributeError) as error:
        parser.exit(1, f"::error::{error}\n")


if __name__ == "__main__":
    main()
