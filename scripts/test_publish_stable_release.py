import json
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


SCRIPTS = Path(__file__).parent.resolve()
TARGET = "a" * 40


@unittest.skipUnless(shutil.which("jq") and shutil.which("bash"), "Linux runner shell tools required")
class StableReleaseMutationTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        for directory in ("apks", "docs", "scripts", "bin"):
            (self.root / directory).mkdir()
        (self.root / "apks/BeyGram-0.0.8.0-prod-release.apk").write_text("synthetic signed input from previous step")
        (self.root / "apks/BeyGram-stable-update.json").write_text(json.dumps({
            "apkName": "BeyGram-0.0.8.0-prod-release.apk", "versionName": "0.0.8.0",
        }))
        (self.root / "beygram-release-notes.md").write_text("fixture notes")
        (self.root / "docs/tdlib-artifacts.json").write_text(json.dumps({"tdlib": {"storageEpoch": 61}}))
        shutil.copy(SCRIPTS / "dev_ota_gate.py", self.root / "scripts")
        self.write_bin("git", r"""
        if [ "$1" = ls-remote ]; then exit 0; fi
        if [ "$1" = push ]; then echo "floor" >> "$MUTATIONS"; exit 0; fi
        exit 12
        """)
        self.write_bin("gh", r"""
        if [ "$1" = api ]; then echo "$TAG_SHA"; exit 0; fi
        if [ "$1 $2" = "release view" ]; then
          if [ "$VIEW" = inaccessible ]; then echo "HTTP 403" >&2; exit 1; fi
          if [ "$VIEW" = public ]; then
            echo '{"isDraft":false,"assets":[{"name":"BeyGram-0.0.8.0-prod-release.apk"},{"name":"BeyGram-stable-update.json"}]}'
            exit 0
          fi
          if [ -f "$MUTATIONS" ] && grep -q 'release upload' "$MUTATIONS"; then
            echo '{"assets":[{"name":"BeyGram-0.0.8.0-prod-release.apk"},{"name":"BeyGram-stable-update.json"}]}'
            exit 0
          fi
          echo "release not found" >&2; exit 1
        fi
        echo "$1 $2" >> "$MUTATIONS"
        """)

    def write_bin(self, name, content):
        path = self.root / "bin" / name
        path.write_text("#!/usr/bin/env bash\n" + content)
        path.chmod(0o700)

    def invoke(self, **overrides):
        mutations = self.root / "mutations"
        mutations.unlink(missing_ok=True)
        env = dict(os.environ, PATH=f"{self.root / 'bin'}:{os.environ['PATH']}", GH_TOKEN="fixture",
                   GITHUB_REPOSITORY="fixture/example", GITHUB_EVENT_NAME="workflow_dispatch",
                   GITHUB_SHA=TARGET, TAG_SHA=TARGET, VERSION="0.0.8.0", VIEW="missing",
                   APPROVE_STORAGE_EPOCH="61", MUTATIONS=str(mutations), RUNNER_TEMP=str(self.root))
        result = subprocess.run(["bash", str(SCRIPTS / "publish_stable_release.sh")],
                                env=env | overrides, cwd=self.root, capture_output=True, text=True)
        return result, mutations.read_text().splitlines() if mutations.exists() else []

    def test_conflict_unverifiable_state_and_missing_approval_do_not_mutate(self):
        for kwargs in ({"TAG_SHA": "b" * 40}, {"VIEW": "inaccessible"}, {"APPROVE_STORAGE_EPOCH": ""},
                       {"GITHUB_EVENT_NAME": "push"}):
            with self.subTest(kwargs=kwargs):
                result, mutations = self.invoke(**kwargs)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(mutations, [])

    def test_invalid_embedded_manifest_does_not_mutate(self):
        (self.root / "apks/BeyGram-stable-update.json").write_text('{"apkName":"wrong.apk","versionName":"0.0.7.3"}')
        result, mutations = self.invoke()
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(mutations, [])

    def test_already_public_does_not_advance_floor(self):
        result, mutations = self.invoke(VIEW="public")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(mutations, [])

    def test_approved_preflight_records_floor_before_release_mutations(self):
        result, mutations = self.invoke()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(mutations, ["floor", "release create", "release upload", "release edit"])
