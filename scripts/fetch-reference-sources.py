#!/usr/bin/env python3
"""Clone selected reference sources, preserving existing checkouts and local work."""
import argparse
import concurrent.futures
import json
import os
import stat
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent

def git(*args, cwd=None, env=None):
    return subprocess.check_output(["git", *args], cwd=cwd, env=env, stderr=subprocess.STDOUT).decode().strip()

def verify_worktree(dest, env):
    """Accept attribute-only dirty reports only when raw bytes and mode match HEAD."""
    records = subprocess.check_output(
        ["git", "status", "--porcelain=v1", "-z"], cwd=dest, env=env)
    attribute_mismatches = []
    for record in records.split(b"\0"):
        if not record:
            continue
        if record[:3] != b" M ":
            raise RuntimeError(f"Checkout has local changes: {dest}")
        path = os.fsdecode(record[3:])
        entry = subprocess.check_output(
            ["git", "ls-tree", "-z", "HEAD", "--", path], cwd=dest, env=env)
        metadata = entry.split(b"\t", 1)[0].split()
        local = dest / path
        mode = local.lstat().st_mode
        if (len(metadata) != 3 or metadata[0] not in (b"100644", b"100755")
                or not stat.S_ISREG(mode)
                or bool(mode & 0o111) != (metadata[0] == b"100755")
                or git("hash-object", "--no-filters", "--", path, cwd=dest, env=env)
                != metadata[2].decode()):
            raise RuntimeError(f"Checkout has local changes: {dest / path}")
        attribute_mismatches.append(path)
    return attribute_mismatches

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jobs", type=int, default=3)
    parser.add_argument("--only", nargs="+", help="Reference paths from config/sources.json")
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error("--jobs must be positive")
    selected = json.loads((ROOT / "config/sources.json").read_text())["references"]
    if args.only:
        unknown = set(args.only) - {x["path"] for x in selected}
        if unknown:
            parser.error(f"Unknown reference paths: {sorted(unknown)}")
        selected = [x for x in selected if x["path"] in args.only]
    base = ROOT / "reference/upstreams"
    base.mkdir(parents=True, exist_ok=True)
    logdir = ROOT / "logs/reference-fetch"
    logdir.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ, GIT_TERMINAL_PROMPT="0", GIT_LFS_SKIP_SMUDGE="1")
    env["PATH"] = str(ROOT / ".work/tools") + os.pathsep + env.get("PATH", "")
    lockpath = ROOT / "config/reference-sources.lock.json"
    inventory = json.loads(lockpath.read_text()) if lockpath.exists() else {}
    failures = []

    def clone(item):
        rel = Path(item["path"])
        if rel.is_absolute() or ".." in rel.parts:
            raise ValueError(f"Unsafe reference path: {rel}")
        dest = base / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        logfile = logdir / (str(rel).replace("/", "__") + ".log")
        try:
            if dest.exists():
                if not (dest / ".git").exists():
                    raise RuntimeError(f"Existing non-Git directory: {dest}")
                origin = git("remote", "get-url", "origin", cwd=dest, env=env)
                if origin.removesuffix(".git") != item["url"].removesuffix(".git"):
                    raise RuntimeError(f"Origin mismatch: {dest}")
                if item["branch"] and git("symbolic-ref", "--short", "HEAD", cwd=dest, env=env) != item["branch"]:
                    raise RuntimeError(f"Branch mismatch: {dest}")
                print(f"EXISTS {rel}", flush=True)
            else:
                command = ["git"]
                http_version = item.get("http_version")
                if http_version:
                    if http_version not in ("HTTP/1.1", "HTTP/2"):
                        raise ValueError(f"Unsupported Git HTTP version: {http_version}")
                    command += ["-c", f"http.version={http_version}"]
                command += ["clone", "--depth=1", "--single-branch", "--no-tags"]
                if item["branch"]:
                    command += ["--branch", item["branch"]]
                command += [item["url"], str(dest)]
                print(f"CLONE {rel}", flush=True)
                with logfile.open("wb") as log:
                    subprocess.run(command, env=env, stdout=log, stderr=subprocess.STDOUT, check=True)
            revision = git("rev-parse", "HEAD", cwd=dest, env=env)
            branch = git("symbolic-ref", "--short", "HEAD", cwd=dest, env=env)
            attribute_mismatches = verify_worktree(dest, env)
            result = {"url": item["url"], "branch": branch, "revision": revision}
            if attribute_mismatches:
                result["upstream_attribute_mismatches"] = attribute_mismatches
                print(f"NOTE {rel}: raw files match HEAD; upstream attributes report changes: "
                      + ", ".join(attribute_mismatches), flush=True)
            print(f"OK {rel} {revision[:12]}", flush=True)
            return str(rel), result, None
        except Exception as error:
            print(f"FAIL {rel}: {error}; log={logfile}", flush=True)
            return str(rel), None, str(error)

    with concurrent.futures.ThreadPoolExecutor(max_workers=args.jobs) as executor:
        for rel, result, error in executor.map(clone, selected):
            if result:
                inventory[rel] = result
            else:
                inventory.pop(rel, None)
                failures.append({"path": rel, "error": error})
            lockpath.write_text(json.dumps(inventory, ensure_ascii=False, indent=2, sort_keys=True) + "\n")
    (logdir / "failures.json").write_text(json.dumps(failures, ensure_ascii=False, indent=2) + "\n")
    print(f"Selected={len(selected)} verified={len(selected)-len(failures)} failed={len(failures)}", flush=True)
    return bool(failures)

if __name__ == "__main__":
    sys.exit(main())
