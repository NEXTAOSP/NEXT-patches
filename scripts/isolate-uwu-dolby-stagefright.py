#!/usr/bin/env python3
"""Give Dolby's Android 13 Stagefright library and its callers private ELF names."""

import argparse
from pathlib import Path
import shutil
import struct
import subprocess

from elftools.elf.elffile import ELFFile
from elftools.elf.hash import GNUHashTable

OLD = "libstagefright_foundation-v33.so"
PRIVATE = "libaurora_dolby_stagefright_v33.so"
PREFIX = "QZ"


def readelf(path, option):
    return subprocess.check_output(["readelf", "-W", option, str(path)], text=True)


def symbols(path):
    defined, undefined = set(), set()
    for line in readelf(path, "--dyn-syms").splitlines():
        fields = line.split()
        if len(fields) < 8 or not fields[0].removesuffix(":").isdigit():
            continue
        if fields[4] not in {"GLOBAL", "WEAK", "UNIQUE"}:
            continue
        name = fields[7].split("@", 1)[0]
        (undefined if fields[6] == "UND" else defined).add(name)
    return defined, undefined


def run_patchelf(*args):
    subprocess.run(["patchelf", *map(str, args)], check=True)


def dynamic_names(path, tag):
    return {
        line.split("[", 1)[1].split("]", 1)[0]
        for line in readelf(path, "-d").splitlines()
        if f"({tag})" in line
    }


def is_elf(path):
    with path.open("rb") as handle:
        return handle.read(4) == b"\x7fELF"


def private_name(name):
    return PREFIX + name[2:]


def relocation_layout(path):
    with path.open("rb") as handle:
        elf = ELFFile(handle)
        sections = tuple(
            (name, section.data())
            for name in (".text", ".rela.dyn", ".rela.plt", ".relr.dyn")
            if (section := elf.get_section_by_name(name)) is not None
        )
        dynsym = elf.get_section_by_name(".dynsym")
        entries = tuple(
            (sym["st_value"], sym["st_size"], sym["st_info"],
             sym["st_other"], sym["st_shndx"])
            for sym in dynsym.iter_symbols()
        )
        return sections, entries


def rename_exports(path, exported):
    # patchelf's symbol renamer reorders .dynsym without updating Bionic APS2
    # packed relocation indices. Keep all symbol indices and relocation data.
    with path.open("rb") as handle:
        elf = ELFFile(handle)
        if elf.elfclass != 64 or not elf.little_endian:
            raise RuntimeError(f"Expected a little-endian ELF64: {path}")
        dynsym = elf.get_section_by_name(".dynsym")
        strings = elf.get_section(dynsym["sh_link"])
        names = [symbol.name for symbol in dynsym.iter_symbols()]
        if any(name.startswith(PREFIX) for name in names):
            raise RuntimeError(f"Private name prefix already in use: {path}")
        replacements = {
            strings["sh_offset"] + symbol["st_name"]: private_name(symbol.name)
            for symbol in dynsym.iter_symbols() if symbol.name in exported
        }
        gnu = elf.get_section_by_name(".gnu.hash")
        if gnu is None or elf.get_section_by_name(".hash") is not None:
            raise RuntimeError(f"Expected GNU-only symbol hashing: {path}")
        _, first, count, shift = struct.unpack_from("<4I", gnu.data())
        if not count or count & (count - 1) or first >= len(names):
            raise RuntimeError(f"Unexpected GNU hash layout: {path}")
        gnu_offset, gnu_size = gnu["sh_offset"], gnu["sh_size"]

    # A single GNU hash bucket preserves the original dynsym order. The bloom
    # filter still quickly rejects missing names before the short bucket scan.
    bloom = [0] * count
    hashes = []
    for name in names[first:]:
        h = GNUHashTable.gnu_hash(private_name(name) if name in exported else name)
        bloom[(h // 64) & (count - 1)] |= (1 << (h % 64)) | (1 << ((h >> shift) % 64))
        hashes.append(h & ~1)
    hashes[-1] |= 1
    data = struct.pack("<4I", 1, first, count, shift)
    data += struct.pack(f"<{count}Q", *bloom)
    data += struct.pack(f"<{len(hashes) + 1}I", first, *hashes)
    if len(data) > gnu_size:
        raise RuntimeError(f"GNU hash does not fit in {path}")
    with path.open("r+b") as handle:
        for offset, name in replacements.items():
            handle.seek(offset)
            handle.write(name.encode("ascii"))
        handle.seek(gnu_offset)
        handle.write(data.ljust(gnu_size, b"\0"))

    with path.open("rb") as handle:
        elf = ELFFile(handle)
        updated = elf.get_section_by_name(".dynsym")
        lookup = elf.get_section_by_name(".gnu.hash")
        expected = [private_name(name) if name in exported else name for name in names]
        if [symbol.name for symbol in updated.iter_symbols()] != expected:
            raise RuntimeError(f"Unexpected dynamic string aliases in {path}")
        chains = struct.unpack_from(f"<{len(hashes)}I", lookup.data(), 20 + count * 8)
        for name, chain in zip(expected[first:], chains):
            h = GNUHashTable.gnu_hash(name)
            if (chain | 1) != (h | 1) or not lookup._matches_bloom(h):
                raise RuntimeError(f"GNU hash lookup failed for {name} in {path}")


def isolate(legacy, stage):
    exported, _ = symbols(legacy)
    if (dynamic_names(legacy, "SONAME") != {OLD}
            or "_ZN7android7ALooperC1Ev" not in exported
            or any(not name.startswith("_Z") for name in exported)):
        raise RuntimeError(f"Unexpected legacy Stagefright ABI: {legacy}")

    blob_dir = stage / "proprietary" / "vendor"
    callers = [
        path for path in sorted(blob_dir.rglob("*"))
        if path.is_file() and is_elf(path) and OLD in dynamic_names(path, "NEEDED")
    ]
    if not any(path.name == "libdlbpreg.so" for path in callers):
        raise RuntimeError("Dolby Pregain does not declare the expected v33 dependency")

    private = blob_dir / "lib64" / PRIVATE
    legacy_layout = relocation_layout(legacy)
    shutil.copyfile(legacy, private)
    run_patchelf("--set-soname", PRIVATE, private)
    rename_exports(private, exported)
    if relocation_layout(private) != legacy_layout:
        raise RuntimeError("Private Stagefright relocation layout changed")
    private_exports, _ = symbols(private)
    if private_exports != {private_name(name) for name in exported}:
        raise RuntimeError("Private Stagefright exports do not match the original ABI")
    if dynamic_names(private, "SONAME") != {PRIVATE}:
        raise RuntimeError("Private Stagefright SONAME missing")

    for caller in callers:
        needed = dynamic_names(caller, "NEEDED")
        defined, undefined = symbols(caller)
        layout = relocation_layout(caller)
        run_patchelf("--replace-needed", OLD, PRIVATE, caller)
        rename_exports(caller, exported)
        if relocation_layout(caller) != layout:
            raise RuntimeError(f"Relocation layout changed in {caller}")
        new_defined, new_undefined = symbols(caller)
        expected = lambda names: {
            private_name(name) if name in exported else name for name in names
        }
        if new_defined != expected(defined) or new_undefined != expected(undefined):
            raise RuntimeError(f"Unexpected symbol rewrite in {caller}")
        if dynamic_names(caller, "NEEDED") != (needed - {OLD}) | {PRIVATE}:
            raise RuntimeError(f"Unexpected dependency rewrite in {caller}")

    print(f"Isolated {len(exported)} Stagefright symbols for {len(callers)} Dolby binaries")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("legacy", type=Path)
    parser.add_argument("stage", type=Path)
    args = parser.parse_args()
    isolate(args.legacy, args.stage)
