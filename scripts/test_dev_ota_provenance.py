import subprocess
import tempfile
import unittest
from pathlib import Path

from dev_ota_provenance import WORKFLOW, resolve, verify_source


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
                      status="completed", conclusion="success", head_sha=self.dev,
                      repository={"full_name": repo}, head_repository={"full_name": repo})
        args = dict(run_id=14, workflow_id=24, repo=repo, commit=self.base, dev_sha=self.dev,
                    preflight_dev_sha=self.dev, workflow_sha=self.dev, cwd=self.root)
        verify_source(source | (source_overrides or {}), **(args | overrides))

    def test_source_run_bound_to_repo_workflow_and_dev(self):
        self.verify()
        for overrides in ({"id": 13}, {"workflow_id": 25}, {"head_branch": "main"}, {"path": "different.yml"},
                          {"event": "pull_request"}, {"head_sha": self.other}, {"conclusion": "cancelled"},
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
