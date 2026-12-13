import hashlib
import json
import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path

from dev_ota_provenance import (APK, MANIFEST, WORKFLOW, artifact_name, resolve, select_artifact,
                                verify_archive, verify_badging, verify_source)


class DevOtaProvenanceTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.git("init", "--initial-branch=DEV", "--quiet")
        self.git("config", "user.name", "Fixture")
        self.git("config", "user.email", "fixture@example.invalid")
        self.git("commit", "--allow-empty", "-qm", "base")
        self.base = self.git("rev-parse", "HEAD")
        self.git("commit", "--allow-empty", "-qm", "trusted")
        self.dev = self.git("rev-parse", "HEAD")
        self.git("checkout", "-qb", "untrusted", self.base)
        self.git("commit", "--allow-empty", "-qm", "outside DEV")
        self.other = self.git("rev-parse", "HEAD")

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True).strip()

    def resolve(self, **overrides):
        args = dict(ref="refs/heads/DEV", event="workflow_dispatch", workflow_sha=self.dev,
                    dev_sha=self.dev, mode="candidate", candidate=self.base, cwd=self.root)
        return resolve(**(args | overrides))

    def test_only_dev_can_resolve_historical_closed_candidate(self):
        self.assertEqual(self.resolve(), ("candidate", self.base))
        self.assertEqual(self.resolve(event="push", mode="", candidate=""), ("publish", self.dev))
        for overrides in ({"ref": "refs/heads/main"}, {"ref": "refs/tags/demo"},
                          {"candidate": self.other}, {"workflow_sha": self.other},
                          {"mode": "publish"}, {"mode": "promote"}, {"candidate": "short"}):
            with self.subTest(overrides=overrides), self.assertRaises(ValueError):
                self.resolve(**overrides)

    def verify(self, source_overrides=None, **overrides):
        repo = "Beykus-Y/BeyGram"
        source = dict(id=14, workflow_id=24, path=WORKFLOW, head_branch="DEV", event="workflow_dispatch",
                      status="completed", conclusion="success", head_sha=self.dev, run_attempt=2, run_number=19,
                      repository={"full_name": repo}, head_repository={"full_name": repo})
        args = dict(run_id=14, workflow_id=24, repo=repo, commit=self.base, dev_sha=self.dev,
                    preflight_dev_sha=self.dev, workflow_sha=self.dev, cwd=self.root)
        verify_source(source | (source_overrides or {}), **(args | overrides))

    def test_source_run_bound_to_repo_workflow_and_dev(self):
        self.verify()
        for overrides in ({"id": 13}, {"workflow_id": 25}, {"head_branch": "main"}, {"path": "different.yml"},
                          {"event": "pull_request"}, {"head_sha": self.other}, {"conclusion": "cancelled"},
                          {"run_attempt": 0}, {"run_number": True},
                          {"head_repository": {"full_name": "other/repo"}}, {"repository": None}):
            with self.subTest(overrides=overrides), self.assertRaises(ValueError):
                self.verify(overrides)

    def test_promotion_rejects_replaced_dev_and_mismatched_push_commit(self):
        with self.assertRaises(ValueError):
            self.verify(dev_sha=self.other)
        with self.assertRaises(ValueError):
            self.verify(commit=self.other)
        with self.assertRaises(ValueError):
            self.verify({"event": "push"})
        self.verify({"event": "push"}, commit=self.dev)


    def artifact_fixture(self, manifest=None):
        run = dict(id=14, run_attempt=2, run_number=19, repository={"id": 51},
                   head_sha=self.dev, run_started_at="2026-12-13T04:02:00Z", updated_at="2026-12-13T04:05:00Z")
        archive = self.root / "fixture.zip"
        with zipfile.ZipFile(archive, "w") as packaged:
            packaged.writestr(APK, b"synthetic APK fixture")
            packaged.writestr(MANIFEST, json.dumps(manifest or {"runId": 14, "runAttempt": 2, "buildNumber": 19}))
        item = dict(id=345, name=artifact_name(run), expired=False, created_at="2026-12-13T04:04:00Z",
                    size_in_bytes=archive.stat().st_size,
                    digest="sha256:" + hashlib.sha256(archive.read_bytes()).hexdigest(),
                    workflow_run=dict(id=14, repository_id=51, head_repository_id=51,
                                      head_branch="DEV", head_sha=self.dev))
        return run, archive, {"total_count": 1, "artifacts": [item]}

    def test_artifact_selection_is_attempt_bound_and_unambiguous(self):
        run, _, listing = self.artifact_fixture()
        item = listing["artifacts"][0]
        self.assertEqual(select_artifact(run, listing)[0], 345)
        for override in ({"name": "dev-signed-14-1"}, {"name": "dev-signed-14"}, {"expired": True},
                         {"created_at": "2026-12-13T04:01:00Z"}, {"created_at": "2026-12-13T04:06:00Z"},
                         {"workflow_run": item["workflow_run"] | {"head_sha": self.other}}):
            with self.subTest(override=override), self.assertRaises(ValueError):
                select_artifact(run, {"total_count": 1, "artifacts": [item | override]})
        with self.assertRaises(ValueError):
            select_artifact(run, {"total_count": 2, "artifacts": [item, item]})

    def test_archive_rejects_mismatched_attempt_number_or_digest_before_extracting(self):
        dest = self.root / "extract"
        for override in ({"runId": 15}, {"runAttempt": 1}, {"buildNumber": 20}, {"runAttempt": True}):
            manifest = {"runId": 14, "runAttempt": 2, "buildNumber": 19} | override
            run, archive, listing = self.artifact_fixture(manifest)
            with self.subTest(override=override), self.assertRaises(ValueError):
                verify_archive(archive, dest, run, listing)
            self.assertFalse(dest.exists())
        run, archive, listing = self.artifact_fixture()
        bad = listing["artifacts"][0] | {"digest": "sha256:" + "f" * 64}
        with self.assertRaises(ValueError):
            verify_archive(archive, dest, run, {"total_count": 1, "artifacts": [bad]})
        self.assertFalse(dest.exists())
        verify_archive(archive, dest, run, listing)
        self.assertEqual((dest / APK).read_bytes(), b"synthetic APK fixture")

    def test_pre_sign_gate_rejects_non_dev_package_even_when_version_matches(self):
        valid = "package: name='com.beykus.beygram.dev' versionCode='80019' versionName='0.0.8.0-dev' platformBuildVersionName='16'"
        self.assertEqual(verify_badging(valid, "0.0.8.0", 19)["versionCode"], 80019)
        for invalid in (valid.replace(".beygram.dev", ".beygram"), valid.replace("80019", "80018"),
                        valid.replace("-dev", ""), valid + "\n" + valid):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                verify_badging(invalid, "0.0.8.0", 19)

        workflow = (Path(__file__).resolve().parents[1] / WORKFLOW).read_text()
        verify_unsigned = workflow.index("- name: Verify digest, DEV package and version before signing")
        signing = workflow.index("- name: Sign and verify DEV beta")
        self.assertIn("verify-badging", workflow[verify_unsigned:signing])
        self.assertNotIn("ANDROID_KEYSTORE", workflow[verify_unsigned:signing])
        self.assertIn("verify-badging", workflow[signing:workflow.index("- name: Upload signed DEV beta artifact")])
