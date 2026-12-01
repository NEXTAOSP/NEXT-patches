#!/usr/bin/env python3
"""Reject interrupted Repo checkouts even if a subsequent sync reports success."""
import argparse
import concurrent.futures
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    env = dict(os.environ, GIT_OPTIONAL_LOCKS="0", GIT_NO_LAZY_FETCH="1")
    projects = ET.parse(args.manifest).findall("project")

    def check(project):
        rel = project.get("path", project.get("name"))
        repo = args.source / rel
        def git(*command):
            return subprocess.check_output(["git", "-C", str(repo), *command], env=env,
                                           stderr=subprocess.STDOUT)
        try:
            if not git("ls-files", "-z") and git("ls-tree", "--name-only", "HEAD").strip():
                return f"{rel}: empty index on a nonempty commit"
            missing = git("ls-files", "--deleted", "-z")
            if missing:
                count = missing.count(bytes([0]))
                return f"{rel}: {count} tracked files missing"
        except (subprocess.CalledProcessError, FileNotFoundError) as error:
            return f"{rel}: {error}"
        return None

    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        failures = [result for result in pool.map(check, projects) if result]
    for failure in failures:
        print(failure)
    if failures:
        raise SystemExit(1)
    print(f"{len(projects)} worktrees: populated indexes, no missing tracked files")


if __name__ == "__main__":
    main()
