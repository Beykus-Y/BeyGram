"""Tests for scripts/verify_tdlib_artifacts.py."""

import hashlib
import struct
import tempfile
import unittest
import zipfile
from pathlib import Path

from verify_tdlib_artifacts import (
    verify_apk_tdlib,
    verify_elf_16k,
    verify_jar_bytecode,
    verify_manifest,
)


def write(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def make_jar(path: Path, class_major: int) -> bytes:
    path.parent.mkdir(parents=True, exist_ok=True)
    class_bytes = b"\xca\xfe\xba\xbe" + struct.pack(">HH", 0, class_major) + b"\x00\x00"
    with zipfile.ZipFile(path, "w") as zf:
        zf.writestr("org/drinkless/tdlib/TdApi.class", class_bytes)
    return path.read_bytes()


def make_elf64(path: Path, p_align: int = 0x4000, p_offset: int = 0x0, p_vaddr: int = 0x0) -> bytes:
    ehdr = bytearray(64)
    ehdr[0:4] = b"\x7fELF"
    ehdr[4] = 2  # ELFCLASS64
    ehdr[5] = 1  # ELFDATA2LSB
    ehdr[6] = 1
    struct.pack_into("<HH", ehdr, 16, 3, 183)  # ET_DYN, EM_AARCH64
    struct.pack_into("<Q", ehdr, 32, 64)  # e_phoff
    struct.pack_into("<HH", ehdr, 54, 56, 1)  # e_phentsize, e_phnum

    phdr = bytearray(56)
    struct.pack_into("<I", phdr, 0, 1)  # PT_LOAD
    struct.pack_into("<QQQQQQ", phdr, 8, p_offset, p_vaddr, p_vaddr, 0x100, 0x100, p_align)

    blob = bytes(ehdr + phdr)
    write(path, blob)
    return blob


class TdlibArtifactTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.jar_bytes = make_jar(self.root / "app" / "libs" / "tdlib-java.jar", 61)
        self.elf_bytes = make_elf64(self.root / "app" / "src" / "main" / "jniLibs" / "arm64-v8a" / "libtdjni.so", 0x4000)

    def manifest(self, **overrides):
        jar = hashlib.sha256(self.jar_bytes).hexdigest()
        elf = hashlib.sha256(self.elf_bytes).hexdigest()
        entries = [
            {"path": "app/libs/tdlib-java.jar", "size": len(self.jar_bytes), "sha256": jar},
            {
                "path": "app/src/main/jniLibs/arm64-v8a/libtdjni.so",
                "size": len(self.elf_bytes),
                "sha256": elf,
                "abi": "arm64-v8a",
            },
        ]
        for index, change in overrides.items():
            entries[int(index)].update(change)
        return {"tdlib": {"storageEpoch": 61}, "artifacts": entries}

    def test_matching_artifacts_pass(self):
        self.assertEqual([], verify_manifest(self.manifest(), self.root))

    def test_changed_binary_is_reported(self):
        write(self.root / "app" / "src" / "main" / "jniLibs" / "arm64-v8a" / "libtdjni.so", b"ELF")
        errors = verify_manifest(self.manifest(), self.root)
        self.assertTrue(any("sha256" in e for e in errors))

    def test_invalid_magic_with_matching_hash_is_rejected(self):
        jar_path = self.root / "app" / "libs" / "tdlib-java.jar"
        so_path = self.root / "app" / "src" / "main" / "jniLibs" / "arm64-v8a" / "libtdjni.so"
        bad_jar = b"not-a-jar"
        bad_so = b"not-an-elf"
        write(jar_path, bad_jar)
        write(so_path, bad_so)
        manifest = {
            "tdlib": {"storageEpoch": 61},
            "artifacts": [
                {"path": "app/libs/tdlib-java.jar", "size": len(bad_jar), "sha256": hashlib.sha256(bad_jar).hexdigest()},
                {
                    "path": "app/src/main/jniLibs/arm64-v8a/libtdjni.so",
                    "size": len(bad_so),
                    "sha256": hashlib.sha256(bad_so).hexdigest(),
                    "abi": "arm64-v8a",
                },
            ],
        }
        errors = verify_manifest(manifest, self.root)
        self.assertTrue(any("invalid JAR archive" in e for e in errors))
        self.assertTrue(any("not an ELF file" in e for e in errors))

    def test_missing_mandatory_artifact_in_manifest_is_rejected(self):
        m = self.manifest()
        m["artifacts"] = [m["artifacts"][0]]
        errors = verify_manifest(m, self.root)
        self.assertTrue(any("mandatory artifact" in e for e in errors))

    def test_missing_binary_is_reported(self):
        (self.root / "app" / "libs" / "tdlib-java.jar").unlink()
        errors = verify_manifest(self.manifest(), self.root)
        self.assertEqual(1, len(errors))
        self.assertIn("missing", errors[0])

    def test_manifest_without_artifacts_is_rejected(self):
        self.assertEqual(["manifest has no artifacts"], verify_manifest({}, self.root))

    def test_recorded_size_is_enforced(self):
        errors = verify_manifest(self.manifest(**{"0": {"size": 4}}), self.root)
        self.assertEqual(1, len(errors))
        self.assertIn("size", errors[0])

    def test_jar_bytecode_version_accepts_jdk17_and_rejects_jdk25(self):
        jar_path = self.root / "app" / "libs" / "tdlib-java.jar"
        make_jar(jar_path, 61)
        self.assertEqual([], verify_jar_bytecode(jar_path))
        make_jar(jar_path, 69)
        errors = verify_jar_bytecode(jar_path)
        self.assertEqual(1, len(errors))
        self.assertIn("69 > 61", errors[0])

    def test_elf_16k_alignment_accepts_16k_and_rejects_4k_or_misaligned_vaddr(self):
        so_path = self.root / "app" / "src" / "main" / "jniLibs" / "arm64-v8a" / "libtdjni.so"
        make_elf64(so_path, p_align=0x4000, p_offset=0x1000, p_vaddr=0x5000)
        self.assertEqual([], verify_elf_16k(so_path))

        make_elf64(so_path, p_align=0x1000, p_offset=0x0, p_vaddr=0x0)
        self.assertTrue(any("0x1000 < 0x4000" in e for e in verify_elf_16k(so_path)))

        make_elf64(so_path, p_align=0x4000, p_offset=0x1000, p_vaddr=0x2000)
        self.assertTrue(any("mismatch" in e for e in verify_elf_16k(so_path)))

    def test_min_storage_epoch_and_fail_closed_require_flag(self):
        self.assertEqual([], verify_manifest(self.manifest(), self.root, min_storage_epoch=61, require_storage_epoch=True))
        errors = verify_manifest(self.manifest(), self.root, min_storage_epoch=62, require_storage_epoch=True)
        self.assertEqual(1, len(errors))
        self.assertIn("storageEpoch", errors[0])

        missing_epoch = verify_manifest(self.manifest(), self.root, min_storage_epoch=0, require_storage_epoch=True)
        self.assertTrue(any("fail-closed" in e for e in missing_epoch))

    def test_apk_tdlib_verification(self):
        apk_path = self.root / "test.apk"
        with zipfile.ZipFile(apk_path, "w") as zf:
            zf.writestr("lib/arm64-v8a/libtdjni.so", self.elf_bytes)
        self.assertEqual([], verify_apk_tdlib(apk_path, self.manifest()))

        with zipfile.ZipFile(apk_path, "w") as zf:
            zf.writestr("lib/arm64-v8a/libtdjni.so", b"tampered")
        self.assertTrue(any("sha256" in e for e in verify_apk_tdlib(apk_path, self.manifest())))


if __name__ == "__main__":
    unittest.main()
