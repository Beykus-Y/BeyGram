#!/usr/bin/env python3
"""Checks the committed TDLib binaries against docs/tdlib-artifacts.json.

The record is the only provenance the repository has for libtdjni.so and tdlib-java.jar. A binary that changes
without the manifest changing is either an unreviewed replacement or a corrupted checkout; CI must stop on both
instead of silently shipping a native library nobody can reproduce.

Usage:
    python3 scripts/verify_tdlib_artifacts.py [--manifest docs/tdlib-artifacts.json] [--root .]
        [--apk path/to/app.apk] [--min-storage-epoch 60] [--require-storage-epoch]
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import struct
import sys
import zipfile
from pathlib import Path

MAX_JDK17_CLASS_MAJOR = 61
MAX_JDK21_CLASS_MAJOR = 65
PAGE_SIZE_16K = 0x4000
ELF_MAGIC = b"\x7fELF"
ELFCLASS64 = 2
EM_AARCH64 = 183
ET_DYN = 3
PT_LOAD = 1
MANDATORY_ARTIFACTS = (
    "app/libs/tdlib-java.jar",
    "app/src/main/jniLibs/arm64-v8a/libtdjni.so",
)


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verify_jar_bytecode(path: Path, max_major: int = MAX_JDK17_CLASS_MAJOR) -> list[str]:
    """Ensures every .class entry in a JAR targets <= max_major."""
    errors: list[str] = []
    try:
        with zipfile.ZipFile(path, "r") as zf:
            class_entries = [n for n in zf.namelist() if n.endswith(".class")]
            if not class_entries:
                return [f"{path.name}: contains no .class entries"]
            for name in class_entries:
                hdr = zf.read(name)[:8]
                if len(hdr) < 8 or hdr[:4] != b"\xca\xfe\xba\xbe":
                    errors.append(f"{path.name}: invalid class header in {name}")
                    break
                major = struct.unpack(">H", hdr[6:8])[0]
                if major > max_major:
                    errors.append(f"{path.name}: {name} has class major {major} > {max_major}")
                    break
    except zipfile.BadZipFile as error:
        errors.append(f"{path.name}: invalid JAR archive: {error}")
    return errors


def verify_elf_16k(path: Path, min_align: int = PAGE_SIZE_16K) -> list[str]:
    """Parses ELF64 header and all PT_LOAD segments for AArch64 16 KiB alignment."""
    errors: list[str] = []
    data = path.read_bytes()
    if len(data) < 64 or data[:4] != ELF_MAGIC:
        return [f"{path.name}: not an ELF file"]
    if data[4] != ELFCLASS64 or data[5] != 1:
        return [f"{path.name}: expected ELF64 little-endian"]
    e_type, e_machine = struct.unpack_from("<HH", data, 16)
    if e_type != ET_DYN or e_machine != EM_AARCH64:
        return [f"{path.name}: expected ET_DYN/AArch64, got type={e_type} machine={e_machine}"]
    e_phoff = struct.unpack_from("<Q", data, 32)[0]
    e_phentsize, e_phnum = struct.unpack_from("<HH", data, 54)
    load_count = 0
    for idx in range(e_phnum):
        off = e_phoff + idx * e_phentsize
        if off + 56 > len(data):
            errors.append(f"{path.name}: truncated program header {idx}")
            break
        p_type = struct.unpack_from("<I", data, off)[0]
        if p_type != PT_LOAD:
            continue
        load_count += 1
        p_offset, p_vaddr, _p_paddr, _p_filesz, _p_memsz, p_align = struct.unpack_from("<QQQQQQ", data, off + 8)
        if p_align < min_align:
            errors.append(f"{path.name}: PT_LOAD[{idx}] p_align=0x{p_align:x} < 0x{min_align:x}")
        if (p_offset % min_align) != (p_vaddr % min_align):
            errors.append(
                f"{path.name}: PT_LOAD[{idx}] offset/vaddr mod 0x{min_align:x} mismatch "
                f"(0x{p_offset:x} vs 0x{p_vaddr:x})"
            )
    if load_count == 0 and not errors:
        errors.append(f"{path.name}: no PT_LOAD segments found")
    return errors


def verify_apk_tdlib(apk_path: Path, manifest: dict) -> list[str]:
    """Verifies that an APK packages the exact libtdjni.so recorded in the manifest."""
    errors: list[str] = []
    if not apk_path.is_file():
        return [f"APK not found: {apk_path}"]
    so_entry = next(
        (a for a in manifest.get("artifacts", []) if str(a.get("path", "")).endswith("libtdjni.so")),
        None,
    )
    if not so_entry:
        return ["manifest has no libtdjni.so entry"]
    abi = so_entry.get("abi", "arm64-v8a")
    expected_sha = so_entry.get("sha256", "")
    expected_member = f"lib/{abi}/libtdjni.so"
    try:
        with zipfile.ZipFile(apk_path, "r") as zf:
            tdjni_members = [n for n in zf.namelist() if n.startswith("lib/") and n.endswith("/libtdjni.so")]
            if tdjni_members != [expected_member]:
                return [f"APK libtdjni.so ABIs {tdjni_members} != [{expected_member}]"]
            actual_sha = hashlib.sha256(zf.read(expected_member)).hexdigest()
            if actual_sha != expected_sha:
                errors.append(f"APK {expected_member}: sha256 {actual_sha} != recorded {expected_sha}")
    except zipfile.BadZipFile as error:
        errors.append(f"invalid APK archive {apk_path}: {error}")
    return errors


def verify_manifest(
    manifest: dict,
    root: Path,
    min_storage_epoch: int = 0,
    require_storage_epoch: bool = False,
    max_jar_major: int | None = None,
) -> list[str]:
    """Returns one human-readable error per mismatch; an empty list means every artifact matches."""
    errors: list[str] = []
    if require_storage_epoch and min_storage_epoch <= 0:
        errors.append("min-storage-epoch is required and must be > 0 (fail-closed)")
    tdlib_meta = manifest.get("tdlib") or {}
    epoch = tdlib_meta.get("storageEpoch")
    if min_storage_epoch > 0:
        if not isinstance(epoch, int) or epoch < min_storage_epoch:
            errors.append(
                f"tdlib.storageEpoch {epoch!r} < required minimum {min_storage_epoch} (downgrade blocked)"
            )
    effective_max_jar = (
        max_jar_major
        if max_jar_major is not None
        else (MAX_JDK17_CLASS_MAJOR if isinstance(epoch, int) and epoch >= 61 else MAX_JDK21_CLASS_MAJOR)
    )
    artifacts = manifest.get("artifacts")
    if not isinstance(artifacts, list) or not artifacts:
        return errors + ["manifest has no artifacts"]
    seen_paths: set[str] = set()
    for artifact in artifacts:
        relative = artifact.get("path")
        if not isinstance(relative, str) or not relative:
            errors.append("artifact without a path")
            continue
        seen_paths.add(relative)
        path = root / relative
        if not path.is_file():
            errors.append(f"{relative}: file is missing")
            continue
        expected_size = artifact.get("size")
        if isinstance(expected_size, int) and path.stat().st_size != expected_size:
            errors.append(f"{relative}: size {path.stat().st_size} != recorded {expected_size}")
        expected_sha = artifact.get("sha256")
        if not isinstance(expected_sha, str) or not expected_sha:
            errors.append(f"{relative}: manifest has no sha256")
            continue
        actual = sha256_of(path)
        if actual != expected_sha:
            errors.append(f"{relative}: sha256 {actual} != recorded {expected_sha}")
        if relative.endswith(".jar"):
            errors.extend(verify_jar_bytecode(path, max_major=effective_max_jar))
        elif relative.endswith(".so"):
            errors.extend(verify_elf_16k(path))
    for required in MANDATORY_ARTIFACTS:
        if required not in seen_paths:
            errors.append(f"manifest missing mandatory artifact: {required}")
    return errors


def load_manifest(path: Path) -> dict:
    with path.open(encoding="utf-8") as handle:
        return json.load(handle)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", default="docs/tdlib-artifacts.json")
    parser.add_argument("--root", default=".")
    parser.add_argument("--apk", default=None)
    parser.add_argument("--min-storage-epoch", type=int, default=0)
    parser.add_argument("--require-storage-epoch", action="store_true")
    args = parser.parse_args(argv)

    manifest_path = Path(args.manifest)
    if not manifest_path.is_file():
        print(f"error: manifest {manifest_path} is missing", file=sys.stderr)
        return 1
    try:
        manifest = load_manifest(manifest_path)
    except (OSError, json.JSONDecodeError) as error:
        print(f"error: cannot read {manifest_path}: {error}", file=sys.stderr)
        return 1

    errors = verify_manifest(
        manifest,
        Path(args.root),
        min_storage_epoch=args.min_storage_epoch,
        require_storage_epoch=args.require_storage_epoch,
    )
    if args.apk:
        errors.extend(verify_apk_tdlib(Path(args.apk), manifest))
    if errors:
        for error in errors:
            print(f"error: {error}", file=sys.stderr)
        print("TDLib artifacts do not match docs/tdlib-artifacts.json", file=sys.stderr)
        return 1

    names = ", ".join(sorted(os.path.basename(item["path"]) for item in manifest["artifacts"]))
    print(f"TDLib artifacts match the recorded sha256, size, ELF 16 KiB, and bytecode policy: {names}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
