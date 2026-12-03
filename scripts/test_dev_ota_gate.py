import hashlib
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
                    {"storageEpoch": 61},  # root-only, missing nested tdlib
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

    def test_missing_or_invalid_epoch_vars_fail_closed(self) -> None:
        for bad in ("", "  ", "abc", "0", "-1"):
            with self.assertRaises(dev_ota_gate.GateError):
                dev_ota_gate.validate_epoch_gate(
                    manifest_storage_epoch=60,
                    min_storage_epoch_raw=bad,
                    released_storage_epoch_raw="60",
                    apk_sha256=APK_SHA,
                    commit=COMMIT,
                    accepted_epoch_token="",
                    pause_flag="",
                )
            with self.assertRaises(dev_ota_gate.GateError):
                dev_ota_gate.validate_epoch_gate(
                    manifest_storage_epoch=60,
                    min_storage_epoch_raw="60",
                    released_storage_epoch_raw=bad,
                    apk_sha256=APK_SHA,
                    commit=COMMIT,
                    accepted_epoch_token="",
                    pause_flag="",
                )

    def test_pause_flag_blocks_same_epoch_and_promotion(self) -> None:
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.validate_epoch_gate(
                manifest_storage_epoch=60,
                min_storage_epoch_raw="60",
                released_storage_epoch_raw="60",
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token="",
                pause_flag="true",
            )

    def test_zero_window_rollout_raises_floor_before_first_epoch61_and_keeps_acceptance_mandatory(self) -> None:
        # Before unpausing/promoting epoch 61: floor is already 61, released is still 60.
        # 1. Any concurrent push/revert of epoch 60 is IMMEDIATELY denied!
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.validate_epoch_gate(
                manifest_storage_epoch=60,
                min_storage_epoch_raw="61",
                released_storage_epoch_raw="60",
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token="",
                pause_flag="false",
            )
        # 2. Epoch 61 STILL requires exact acceptance token even though epoch == floor (61 == 61)!
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.validate_epoch_gate(
                manifest_storage_epoch=61,
                min_storage_epoch_raw="61",
                released_storage_epoch_raw="60",
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token="",
                pause_flag="false",
            )
        # 3. Exact acceptance token allows the first epoch 61 release!
        dev_ota_gate.validate_epoch_gate(
            manifest_storage_epoch=61,
            min_storage_epoch_raw="61",
            released_storage_epoch_raw="60",
            apk_sha256=APK_SHA,
            commit=COMMIT,
            accepted_epoch_token=f"61:{APK_SHA}:{COMMIT}",
            pause_flag="false",
        )
        # 4. After first epoch 61 is live, released_storage_epoch is raised to 61: normal epoch 61 passes, epoch 60 stays denied.
        dev_ota_gate.validate_epoch_gate(
            manifest_storage_epoch=61,
            min_storage_epoch_raw="61",
            released_storage_epoch_raw="61",
            apk_sha256=APK_SHA,
            commit=COMMIT,
            accepted_epoch_token="",
            pause_flag="false",
        )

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

            # Candidate manifest matches candidate APK even when base DEV manifest has a different hash
            self.assertEqual([], verify_tdlib_artifacts.verify_apk_tdlib(apk_path, candidate_manifest))
            base_manifest = {
                "tdlib": {"storageEpoch": 60},
                "artifacts": [
                    {
                        "path": "app/src/main/jniLibs/arm64-v8a/libtdjni.so",
                        "abi": "arm64-v8a",
                        "sha256": hashlib.sha256(b"base-1.8.65-so").hexdigest(),
                    }
                ],
            }
            self.assertTrue(verify_tdlib_artifacts.verify_apk_tdlib(apk_path, base_manifest))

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
                min_storage_epoch_raw="61",
                released_storage_epoch_raw="60",
                accepted_epoch_token=f"61:{APK_SHA}:{COMMIT}",
                pause_flag="false",
            )
            self.assertEqual(summary["tag"], "dev-970")
            self.assertEqual(summary["commit"], COMMIT)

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
                    min_storage_epoch_raw="61",
                    released_storage_epoch_raw="60",
                    accepted_epoch_token=f"61:{APK_SHA}:{COMMIT}",
                    pause_flag="false",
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
                    "min_storage_epoch_raw": "61",
                    "released_storage_epoch_raw": "60",
                    "accepted_epoch_token": f"61:{APK_SHA}:{COMMIT}",
                    "pause_flag": "false",
                }
                base.update(kwargs)
                with self.assertRaises(dev_ota_gate.GateError):
                    dev_ota_gate.verify_promotion(**base)


if __name__ == "__main__":
    unittest.main()
