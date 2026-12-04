import contextlib
import hashlib
import io
import json
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import dev_ota_gate  # noqa: E402
import verify_tdlib_artifacts  # noqa: E402

SIGNER = "e7b9e482b2c2feacda9edcef17f960576ed94e94ff8cf7991f89a16e33bf436d"
COMMIT = "a" * 40
APK_BYTES = b"signed-apk-payload"
APK_SHA = hashlib.sha256(APK_BYTES).hexdigest()
REPO_ROOT = Path(__file__).resolve().parents[1]


class DevOtaGateTests(unittest.TestCase):
    def _write_candidate(self, root: Path, **overrides) -> tuple[Path, Path]:
        apk_path = root / "BeyGram-dev-beta.apk"
        apk_path.write_bytes(APK_BYTES)
        manifest = {
            "package": "com.beykus.beygram.dev",
            "versionCode": 100000970,
            "sha256": APK_SHA,
            "size": len(APK_BYTES),
            "commit": COMMIT,
            "signerSha256": SIGNER,
            "versionName": "1.0.0.0-dev",
            "buildNumber": 970,
            "baseVersion": "1.0.0.0",
            "runId": 47100000001,
            "storageEpoch": 60,
        }
        manifest.update(overrides)
        manifest_path = root / "manifest.json"
        manifest_path.write_text(json.dumps(manifest), encoding="utf-8")
        return manifest_path, apk_path

    def test_read_storage_epoch_from_real_repo_manifest_and_rejects_invalid(self) -> None:
        epoch = dev_ota_gate.read_storage_epoch(REPO_ROOT / "docs" / "tdlib-artifacts.json")
        self.assertGreaterEqual(epoch, 60)

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for idx, payload in enumerate(
                [
                    {"storageEpoch": 61},
                    {"tdlib": {}},
                    {"tdlib": {"storageEpoch": 0}},
                    {"tdlib": {"storageEpoch": True}},
                    {"tdlib": {"storageEpoch": "61"}},
                ]
            ):
                bad_manifest = root / f"bad-{idx}.json"
                bad_manifest.write_text(json.dumps(payload), encoding="utf-8")
                with self.assertRaises(dev_ota_gate.GateError):
                    dev_ota_gate.read_storage_epoch(bad_manifest)

    def test_parse_epoch_tags_isolates_dev_and_stable_channels(self) -> None:
        sample = "\n".join(
            [
                "1111111111111111111111111111111111111111\trefs/tags/tdlib-dev-epoch-60",
                "2222222222222222222222222222222222222222\trefs/tags/tdlib-dev-epoch-61",
                "3333333333333333333333333333333333333333\trefs/tags/tdlib-stable-epoch-60",
                "4444444444444444444444444444444444444444\trefs/tags/v0.0.0.2",
            ]
        )
        self.assertEqual(61, dev_ota_gate.parse_epoch_tags(sample, "dev"))
        self.assertEqual(60, dev_ota_gate.parse_epoch_tags(sample, "stable"))
        self.assertEqual(0, dev_ota_gate.parse_epoch_tags("", "dev"))

    def test_automatic_normal_updates_publish_without_manual_variables(self) -> None:
        # 1. Bootstrap when no remote epoch tag exists yet (tag_floor = 0, candidate = 60)
        res1 = dev_ota_gate.evaluate_publish_gate(candidate_epoch=60, tag_floor=0, latest_manifest_epoch=0)
        self.assertTrue(res1["allowed"])
        self.assertTrue(res1["recordEpochTag"])

        # 2. Subsequent normal push at epoch 60 publishes automatically with no tag update
        res2 = dev_ota_gate.evaluate_publish_gate(candidate_epoch=60, tag_floor=60, latest_manifest_epoch=60)
        self.assertTrue(res2["allowed"])
        self.assertFalse(res2["recordEpochTag"])

        # 3. Normal push after epoch 61 is already live (tag_floor = 61) publishes automatically
        res3 = dev_ota_gate.evaluate_publish_gate(candidate_epoch=61, tag_floor=61, latest_manifest_epoch=61)
        self.assertTrue(res3["allowed"])
        self.assertFalse(res3["recordEpochTag"])

    def test_incompatible_epoch_bump_requires_promotion_and_blocks_revert_even_if_releases_deleted(self) -> None:
        # Automatic push with epoch 61 when floor is 60 is blocked
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.evaluate_publish_gate(
                candidate_epoch=61,
                tag_floor=60,
                latest_manifest_epoch=60,
                allow_epoch_bump=False,
            )

        # Soft-block mode on DEV push returns allowed=False without failing the closed artifact run,
        # while still hard-failing on downgrade/revert!
        soft = dev_ota_gate.evaluate_publish_gate(
            candidate_epoch=61,
            tag_floor=60,
            latest_manifest_epoch=60,
            allow_epoch_bump=False,
            soft_block_epoch_bump=True,
        )
        self.assertFalse(soft["allowed"])
        self.assertFalse(soft["recordEpochTag"])
        self.assertEqual("epoch_bump_requires_promotion", soft["reason"])

        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.evaluate_publish_gate(
                candidate_epoch=60,
                tag_floor=61,
                latest_manifest_epoch=0,
                allow_epoch_bump=False,
                soft_block_epoch_bump=True,
            )

        # Explicit promotion/approval allows epoch 61 and marks tag for recording before release creation
        promo = dev_ota_gate.evaluate_publish_gate(
            candidate_epoch=61,
            tag_floor=60,
            latest_manifest_epoch=60,
            allow_epoch_bump=True,
        )
        self.assertTrue(promo["recordEpochTag"])
        self.assertEqual(61, promo["nextFloor"])

        # Git revert to epoch 60 (even if GitHub releases were deleted so latest_manifest_epoch=0) is BLOCKED by tag_floor=61
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.evaluate_publish_gate(
                candidate_epoch=60,
                tag_floor=61,
                latest_manifest_epoch=0,
                allow_epoch_bump=True,
            )

        # Defense-in-depth: even if tag_floor=0, latest_manifest_epoch=61 still blocks epoch 60
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.evaluate_publish_gate(
                candidate_epoch=60,
                tag_floor=0,
                latest_manifest_epoch=61,
                allow_epoch_bump=True,
            )

    def test_epoch_bump_soft_block_is_for_push_only_manual_publish_fails_closed(self) -> None:
        # A manual `publish` invocation omits the push-only soft-block flag and must fail closed.
        stderr = io.StringIO()
        with contextlib.redirect_stderr(stderr):
            manual_exit = dev_ota_gate.main([
                "check-publish",
                "--candidate-epoch", "61",
                "--tag-floor", "60",
                "--latest-manifest-epoch", "60",
            ])
        self.assertEqual(1, manual_exit)
        self.assertIn("requires closed-candidate acceptance and explicit promotion/approval", stderr.getvalue())

        # Automatic push keeps the signed candidate run successful without publishing its OTA.
        stdout = io.StringIO()
        with contextlib.redirect_stdout(stdout):
            push_exit = dev_ota_gate.main([
                "check-publish",
                "--candidate-epoch", "61",
                "--tag-floor", "60",
                "--latest-manifest-epoch", "60",
                "--soft-block-epoch-bump",
            ])
        self.assertEqual(0, push_exit)
        self.assertEqual({
            "allowed": False,
            "reason": "epoch_bump_requires_promotion",
            "durableFloor": 60,
            "nextFloor": 61,
            "recordEpochTag": False,
        }, json.loads(stdout.getvalue()))

    def test_cross_manifest_apk_provenance_supports_different_tdlib_hash_from_base_dev(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            candidate_so = b"candidate-1.8.71-so"
            candidate_sha = hashlib.sha256(candidate_so).hexdigest()
            candidate_manifest = {
                "tdlib": {"storageEpoch": 61},
                "artifacts": [
                    {
                        "path": "app/src/main/jniLibs/arm64-v8a/libtdjni.so",
                        "abi": "arm64-v8a",
                        "sha256": candidate_sha,
                    }
                ],
            }
            apk_path = root / "candidate.apk"
            with zipfile.ZipFile(apk_path, "w") as zf:
                zf.writestr("lib/arm64-v8a/libtdjni.so", candidate_so)

            self.assertEqual([], verify_tdlib_artifacts.verify_apk_tdlib(apk_path, candidate_manifest))

    def test_verify_promotion_accepts_monotonic_candidate_and_rejects_stale_or_mismatched(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest_path, apk_path = self._write_candidate(root, storageEpoch=61)
            summary = dev_ota_gate.verify_promotion(
                manifest_path=manifest_path,
                apk_path=apk_path,
                expected_apk_sha256=APK_SHA,
                expected_commit=COMMIT,
                expected_signer_sha256=SIGNER,
                actual_apk_package="com.beykus.beygram.dev",
                actual_apk_version_code=100000970,
                actual_apk_version_name="1.0.0.0-dev",
                actual_apk_signers=[SIGNER],
                actual_run_id="47100000001",
                latest_published_build_number=969,
                latest_published_version_code=100000969,
                tag_floor=60,
                latest_manifest_epoch=60,
            )
            self.assertEqual(summary["tag"], "dev-970")
            self.assertTrue(summary["recordEpochTag"])

            # Stale candidate buildNumber <= latest published must fail
            with self.assertRaises(dev_ota_gate.GateError):
                dev_ota_gate.verify_promotion(
                    manifest_path=manifest_path,
                    apk_path=apk_path,
                    expected_apk_sha256=APK_SHA,
                    expected_commit=COMMIT,
                    expected_signer_sha256=SIGNER,
                    actual_apk_package="com.beykus.beygram.dev",
                    actual_apk_version_code=100000970,
                    actual_apk_version_name="1.0.0.0-dev",
                    actual_apk_signers=[SIGNER],
                    actual_run_id="47100000001",
                    latest_published_build_number=970,
                    latest_published_version_code=100000969,
                    tag_floor=60,
                    latest_manifest_epoch=60,
                )

            # Wrong runId, wrong signer, or wrong commit must fail
            for kwargs in (
                {"actual_run_id": "47100000002"},
                {"expected_commit": "b" * 40},
                {"actual_apk_signers": ["c" * 64]},
                {"actual_apk_version_code": 100000971},
            ):
                base = {
                    "manifest_path": manifest_path,
                    "apk_path": apk_path,
                    "expected_apk_sha256": APK_SHA,
                    "expected_commit": COMMIT,
                    "expected_signer_sha256": SIGNER,
                    "actual_apk_package": "com.beykus.beygram.dev",
                    "actual_apk_version_code": 100000970,
                    "actual_apk_version_name": "1.0.0.0-dev",
                    "actual_apk_signers": [SIGNER],
                    "actual_run_id": "47100000001",
                    "latest_published_build_number": 969,
                    "latest_published_version_code": 100000969,
                    "tag_floor": 60,
                    "latest_manifest_epoch": 60,
                }
                base.update(kwargs)
                with self.assertRaises(dev_ota_gate.GateError):
                    dev_ota_gate.verify_promotion(**base)


if __name__ == "__main__":
    unittest.main()
