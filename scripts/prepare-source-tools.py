#!/usr/bin/env python3
"""Install the pinned source-download tools into ignored .work/tools."""
import hashlib
import json
import os
from pathlib import Path
import platform
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / ".work/tools"

def download(spec):
    path = TOOLS / spec["filename"]
    if not path.exists() or hashlib.sha256(path.read_bytes()).hexdigest() != spec["sha256"]:
        temporary = path.with_suffix(path.suffix + ".download")
        print(f"Downloading {spec['url']}", flush=True)
        urllib.request.urlretrieve(spec["url"], temporary)
        if hashlib.sha256(temporary.read_bytes()).hexdigest() != spec["sha256"]:
            temporary.unlink()
            raise RuntimeError(f"Checksum mismatch: {spec['filename']}")
        os.replace(temporary, path)
    return path

def main():
    config = json.loads((ROOT / "config/sources.json").read_text())["tools"]
    TOOLS.mkdir(parents=True, exist_ok=True)
    repo = download(config["repo"])
    repo.chmod(0o755)
    if platform.system() != "Linux" or platform.machine() not in ("x86_64", "AMD64"):
        raise RuntimeError("This pinned Git LFS binary targets Linux x86_64; install a host-compatible Git LFS.")
    archive = download(config["git_lfs"])
    target = TOOLS / "git-lfs"
    with tarfile.open(archive) as tf:
        member = next(m for m in tf if m.name.endswith("/git-lfs") and m.isfile())
        target.write_bytes(tf.extractfile(member).read())
    target.chmod(0o755)
    print(f"Verified Repo launcher and Git LFS: {TOOLS}")

if __name__ == "__main__":
    main()
