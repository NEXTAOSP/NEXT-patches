#!/usr/bin/env python3
"""Apply/check/revert the Aurora feature patches on its pinned uwu baseline."""
import argparse
import fcntl
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent.parent
SERIES = ROOT / "patches/uwu/first-five"


def git(repo, *args, check=True):
    return subprocess.run(["git", "-C", str(repo), *args], check=check,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("check", "apply", "revert"))
    parser.add_argument("--source-dir", type=Path, default=ROOT / "source")
    parser.add_argument("--require-applied", action="store_true",
                        help="Fail if any patch is ready but not applied (check only)")
    parser.add_argument("--include-baseline", action="store_true",
                        help="Also remove build foundation patches when reverting")
    args = parser.parse_args()
    if args.require_applied and args.action != "check":
        parser.error("--require-applied is only valid with check")
    (ROOT / ".work").mkdir(exist_ok=True)
    with (ROOT / ".work/uwu-first-five.lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        operations = []
        for project in json.loads((SERIES / "series.json").read_text())["projects"]:
            if args.action == "revert" and project.get("baseline") and not args.include_baseline:
                print(f"{project['path']}: build foundation retained", flush=True)
                continue
            repo = args.source_dir.resolve() / project["path"]
            patch = SERIES / project["patch"]
            revision = git(repo, "rev-parse", "HEAD").stdout.strip()
            if revision != project["revision"]:
                raise RuntimeError(f"Baseline mismatch in {repo}: {revision}")
            applied = git(repo, "apply", "--reverse", "--check", str(patch), check=False)
            if applied.returncode == 0:
                state = "applied"
            else:
                ready = git(repo, "apply", "--check", str(patch), check=False)
                if ready.returncode:
                    raise RuntimeError(f"Patch conflicts with current files in {repo}:\n"
                                       + ready.stderr + applied.stderr)
                state = "ready"
            if args.require_applied and state != "applied":
                raise RuntimeError(f"Required patch is not applied in {repo}")
            print(f"{project['path']}: {state}", flush=True)
            if args.action == "apply" and state == "ready":
                operations.append((repo, patch, False))
            elif args.action == "revert" and state == "applied":
                operations.append((repo, patch, True))
        # All projects pass preflight before changing any file. Keep unrelated work intact.
        done = []
        try:
            for repo, patch, reverse in operations:
                git(repo, "apply", *(["--reverse"] if reverse else []), str(patch))
                done.append((repo, patch, reverse))
        except Exception:
            for repo, patch, reverse in reversed(done):
                git(repo, "apply", *([] if reverse else ["--reverse"]), str(patch))
            raise
        print(f"{args.action}: successful ({len(done)} repositories changed)")


if __name__ == "__main__":
    main()
