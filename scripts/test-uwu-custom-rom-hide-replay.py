#!/usr/bin/env python3
"""Test Custom ROM Hide patches in disposable checkouts, preserving the real tree."""
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SERIES = ROOT / "patches/uwu/custom-rom-hide"


def main():
    projects = json.loads((SERIES / "series.json").read_text())["projects"]
    (ROOT / ".work").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="custom-rom-hide-replay-", dir=ROOT / ".work") as temporary:
        tree = Path(temporary)
        for project in projects:
            original = ROOT / "source" / project["path"]
            repo = tree / project["path"]
            repo.mkdir(parents=True)
            subprocess.run(["git", "init", "-q", str(repo)], check=True)
            objects = Path(subprocess.check_output(
                ["git", "-C", str(original), "rev-parse", "--git-path", "objects"],
                text=True).strip())
            if not objects.is_absolute():
                objects = (original / objects).resolve()
            (repo / ".git/objects/info/alternates").write_text(str(objects) + "\n")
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

        def run(action, success=True, require_applied=False):
            result = subprocess.run(
                ["python3", str(ROOT / "scripts/apply-uwu-custom-rom-hide.py"), action,
                 "--source-dir", str(tree)] + (["--require-applied"] if require_applied else []),
                capture_output=True, text=True)
            assert (result.returncode == 0) == success, result.stdout + result.stderr

        def snapshot():
            return {str(p.relative_to(tree)): hashlib.sha256(p.read_bytes()).hexdigest()
                    for p in tree.rglob("*") if p.is_file()
                    and ".git" not in p.relative_to(tree).parts}

        before = snapshot()
        conflict = tree / "bionic/libc/bionic/aurora_custom_rom_hide.cpp"
        conflict.parent.mkdir(parents=True, exist_ok=True)
        conflict.write_text("unrelated user work\n")
        with_conflict = snapshot()
        run("apply", False)
        assert snapshot() == with_conflict, "Preflight failure changed another project"
        conflict.unlink()
        sentinel = tree / "frameworks/base/user-work.txt"
        sentinel.write_text("preserve user edits\n")
        expected_original = snapshot()
        run("check")
        run("check", False, require_applied=True)
        run("apply")
        run("check", require_applied=True)
        applied = snapshot()
        assert applied != expected_original
        run("apply")
        run("check")
        assert snapshot() == applied, "Repeated application changed files"
        service = tree / "frameworks/base/services/core/java/com/android/server/customromhide/CustomRomHidePolicyService.java"
        service.write_text(service.read_text() + "// user edit\n")
        edited = snapshot()
        run("revert", False)
        assert snapshot() == edited, "Conflicting removal lost user edits"
        service.write_text(service.read_text().removesuffix("// user edit\n"))
        run("revert")
        run("revert")
        assert snapshot() == expected_original, "Removal did not restore originals"
        sentinel.unlink()
        assert snapshot() == before
        (tree / "frameworks/base/.git/HEAD").write_text("0" * 40 + "\n")
        run("apply", False)
        assert snapshot() == before
    print("PASS: replay, idempotence, full removal, conflict preflight, user-edit preservation, baseline rejection")


if __name__ == "__main__":
    main()
