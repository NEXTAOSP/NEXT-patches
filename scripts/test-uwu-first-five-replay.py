#!/usr/bin/env python3
"""Exercise patch replay/removal on disposable indexes borrowing baseline objects."""
import json
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SERIES = ROOT / "patches/uwu/first-five"


def main():
    projects = json.loads((SERIES / "series.json").read_text())["projects"]
    with tempfile.TemporaryDirectory(prefix="first-five-test-", dir=ROOT / ".work") as temporary:
        tree = Path(temporary)
        for project in projects:
            original = ROOT / "source" / project["path"]
            repo = tree / project["path"]
            repo.mkdir(parents=True)
            subprocess.run(["git", "init", "-q", str(repo)], check=True)
            objects = subprocess.check_output(
                ["git", "-C", str(original), "rev-parse", "--git-path", "objects"], text=True).strip()
            objects_path = Path(objects)
            if not objects_path.is_absolute():
                objects_path = (original / objects_path).resolve()
            (repo / ".git/objects/info/alternates").write_text(str(objects_path) + "\n")
            (repo / ".git/HEAD").write_text(project["revision"] + "\n")
            subprocess.run(["git", "-C", str(repo), "read-tree", "HEAD"], check=True)
            stats = subprocess.check_output(
                ["git", "apply", "--numstat", "-z", str(SERIES / project["patch"])])
            paths = [entry.split(b"\t", 2)[2] for entry in stats.split(b"\0") if entry]
            existing = [path for path in paths if subprocess.run(
                ["git", "-C", str(repo), "cat-file", "-e", "HEAD:" + path.decode()],
                stderr=subprocess.DEVNULL).returncode == 0]
            subprocess.run(["git", "-C", str(repo), "checkout-index", "--stdin", "-z"],
                           input=b"\0".join(existing) + b"\0", check=True)

        def run(action, success=True, include_baseline=False):
            result = subprocess.run(
                ["python3", str(ROOT / "scripts/apply-uwu-first-five.py"), action,
                 "--source-dir", str(tree)] + (["--include-baseline"] if include_baseline else []),
                capture_output=True, text=True)
            assert (result.returncode == 0) == success, result.stdout + result.stderr

        before = (tree / "build/make/target/product/gsi/Android.bp").read_bytes()
        conflict = tree / "packages/apps/Settings/res/values/aurora_strings.xml"
        conflict.parent.mkdir(parents=True, exist_ok=True)
        conflict.write_text("user work\n")
        run("apply", False)
        assert (tree / "build/make/target/product/gsi/Android.bp").read_bytes() == before
        assert conflict.read_text() == "user work\n"
        conflict.unlink()
        sentinel = tree / "frameworks/base/unrelated-user-work.txt"
        sentinel.write_text("preserve me\n")
        run("check")
        run("apply")
        run("apply")
        run("check")
        foundation = (tree / "build/make/target/product/gsi/Android.bp").read_bytes()
        run("revert")
        run("revert")
        run("check")
        assert sentinel.read_text() == "preserve me\n"
        assert not conflict.exists()
        assert (tree / "build/make/target/product/gsi/Android.bp").read_bytes() == foundation
        run("revert", include_baseline=True)
        run("check")
        assert (tree / "build/make/target/product/gsi/Android.bp").read_bytes() == before
        (tree / "build/make/.git/HEAD").write_text("0" * 40 + "\n")
        run("apply", False)
    print("PASS: apply/revert, retained build foundation, idempotence, conflict preflight, unrelated work, baseline rejection")


if __name__ == "__main__":
    main()
