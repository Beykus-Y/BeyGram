import hashlib
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import dev_ota_gate  # noqa: E402

SIGNER = "e7b9e482b2c2feacda9edcef17f960576ed94e94ff8cf7991f89a16e33bf436d"
COMMIT = "a" * 40
APK_BYTES = b"signed-apk-payload"
APK_SHA = hashlib.sha256(APK_BYTES).hexdigest()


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

    def test_missing_or_invalid_min_storage_epoch_fails_closed(self) -> None:
        for bad in ("", "  ", "abc", "0", "-1"):
            with self.assertRaises(dev_ota_gate.GateError):
                dev_ota_gate.validate_epoch_gate(
                    manifest_storage_epoch=60,
                    min_storage_epoch_raw=bad,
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
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token="",
                pause_flag="true",
            )

    def test_epoch_downgrade_is_rejected(self) -> None:
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.validate_epoch_gate(
                manifest_storage_epoch=60,
                min_storage_epoch_raw="61",
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token="",
                pause_flag="",
            )

    def test_epoch_bump_requires_exact_acceptance_token(self) -> None:
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.validate_epoch_gate(
                manifest_storage_epoch=61,
                min_storage_epoch_raw="60",
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token="",
                pause_flag="",
            )
        with self.assertRaises(dev_ota_gate.GateError):
            dev_ota_gate.validate_epoch_gate(
                manifest_storage_epoch=61,
                min_storage_epoch_raw="60",
                apk_sha256=APK_SHA,
                commit=COMMIT,
                accepted_epoch_token=f"61:{'b'*64}:{COMMIT}",
                pause_flag="",
            )
        dev_ota_gate.validate_epoch_gate(
            manifest_storage_epoch=61,
            min_storage_epoch_raw="60",
            apk_sha256=APK_SHA,
            commit=COMMIT,
            accepted_epoch_token=f"61:{APK_SHA}:{COMMIT}",
            pause_flag="",
        )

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
                min_storage_epoch_raw="60",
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
                    min_storage_epoch_raw="60",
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
                    "min_storage_epoch_raw": "60",
                    "accepted_epoch_token": f"61:{APK_SHA}:{COMMIT}",
                    "pause_flag": "false",
                }
                base.update(kwargs)
                with self.assertRaises(dev_ota_gate.GateError):
                    dev_ota_gate.verify_promotion(**base)


if __name__ == "__main__":
    unittest.main()
