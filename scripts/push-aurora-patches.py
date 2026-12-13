#!/usr/bin/env python3
"""Commit local AuroraAOSP changes in uwuAOSP-forked repos and push to github.com/AuroraAOSP."""
import argparse
import os
import subprocess
import sys
from pathlib import Path

SOURCE_ROOT = Path("/data/AuroraAOSP/source")
TOKEN_PATH = Path("/data/GITHUBTOKEN.txt")
AUTHOR_NAME = "ycrrongos"
AUTHOR_EMAIL = "innovatorycr@gmail.com"
TARGET_ORG = "AuroraAOSP"


def run_git(repo_dir: Path, args: list[str], env=None, check=True) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["git", "-C", str(repo_dir), *args],
        env=env,
        capture_output=True,
        text=True,
        check=check,
    )


def get_uwu_repo_name(repo_dir: Path) -> str | None:
    res = run_git(repo_dir, ["remote", "-v"], check=False)
    for line in res.stdout.splitlines():
        if line.startswith("uwuAOSP\t") and "(fetch)" in line:
            url = line.split()[1]
            name = url.rstrip("/").rsplit("/", 1)[-1]
            if name.endswith(".git"):
                name = name[:-4]
            return name
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dry-run", action="store_true", help="List repos that would be committed/pushed without modifying anything")
    parser.add_argument("--branch", default="uwu-17.0", help="Target branch on AuroraAOSP (default: uwu-17.0)")
    parser.add_argument("--message", default="AuroraAOSP: sync local patches", help="Commit message")
    args = parser.parse_args()

    if not TOKEN_PATH.exists():
        print(f"FAIL: token file not found: {TOKEN_PATH}", file=sys.stderr)
        return 1
    token = TOKEN_PATH.read_text().strip()
    if not token:
        print("FAIL: token file is empty", file=sys.stderr)
        return 1

    projects = (SOURCE_ROOT / ".repo/project.list").read_text().splitlines()
    commit_env = os.environ.copy()
    commit_env.update({
        "GIT_AUTHOR_NAME": AUTHOR_NAME,
        "GIT_AUTHOR_EMAIL": AUTHOR_EMAIL,
        "GIT_COMMITTER_NAME": AUTHOR_NAME,
        "GIT_COMMITTER_EMAIL": AUTHOR_EMAIL,
    })

    targets = []
    for rel in projects:
        repo_dir = SOURCE_ROOT / rel
        if not (repo_dir / ".git").exists():
            continue
        repo_name = get_uwu_repo_name(repo_dir)
        if not repo_name:
            continue
        status = run_git(repo_dir, ["status", "--porcelain"]).stdout.strip()
        head_email = run_git(repo_dir, ["log", "-1", "--format=%ae"], check=False).stdout.strip()
        if status or head_email == AUTHOR_EMAIL:
            targets.append((rel, repo_dir, repo_name, len(status.splitlines())))

    print(f"Found {len(targets)} modified uwuAOSP repositories:")
    for rel, _, repo_name, cnt in targets:
        print(f"  {rel} -> {TARGET_ORG}/{repo_name} ({cnt} changed)")

    if args.dry_run:
        return 0

    ok = 0
    failed = []
    for rel, repo_dir, repo_name, _ in targets:
        try:
            run_git(repo_dir, ["add", "-A"])
            diff_cached = run_git(repo_dir, ["diff", "--cached", "--quiet"], check=False)
            if diff_cached.returncode != 0:
                run_git(repo_dir, ["commit", "-m", args.message], env=commit_env)

            push_url = f"https://x-access-token:{token}@github.com/{TARGET_ORG}/{repo_name}.git"
            res = subprocess.run(
                ["git", "-C", str(repo_dir), "push", push_url, f"HEAD:refs/heads/{args.branch}"],
                capture_output=True,
                text=True,
            )
            if res.returncode != 0:
                err = res.stderr.replace(token, "***").strip()
                failed.append((rel, repo_name, err))
                print(f"FAIL {rel}: {err}", flush=True)
            else:
                ok += 1
                print(f"OK   {rel} -> {TARGET_ORG}/{repo_name}:{args.branch}", flush=True)
        except subprocess.CalledProcessError as exc:
            err = (exc.stderr or str(exc)).replace(token, "***").strip()
            failed.append((rel, repo_name, err))
            print(f"FAIL {rel}: {err}", flush=True)

    print(f"\nSUMMARY: ok={ok}/{len(targets)}, failed={len(failed)}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
