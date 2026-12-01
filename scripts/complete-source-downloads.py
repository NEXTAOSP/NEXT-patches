#!/usr/bin/env python3
"""Finish and verify source downloads in the background; keep logs and bounded retries."""
import argparse
import concurrent.futures
import fcntl
import json
import os
from pathlib import Path
import subprocess
import threading
import time

ROOT = Path(__file__).resolve().parent.parent
STATE = ROOT / "logs/source-download-state.json"
mutex = threading.Lock()
state = {}

def update(name, **fields):
    with mutex:
        state.setdefault(name, {}).update(fields)
        temporary = STATE.with_suffix(".tmp")
        temporary.write_text(json.dumps(state, ensure_ascii=False, indent=2) + "\n")
        os.replace(temporary, STATE)

def wait_for_existing(pid):
    if not pid:
        return
    path = Path(f"/proc/{pid}/stat")
    try:
        initial = path.read_text().split(") ", 1)[1].split()[19]
    except FileNotFoundError:
        return
    while path.exists():
        try:
            fields = path.read_text().split(") ", 1)[1].split()
            if fields[0] == "Z" or fields[19] != initial:
                return
        except FileNotFoundError:
            return
        time.sleep(15)

def download(name, pid, command, env):
    update(name, status="waiting" if pid else "starting", previous_pid=pid)
    wait_for_existing(pid)
    logfile = ROOT / f"logs/{name}-download-resume.log"
    for attempt in range(1, 4):
        update(name, status="running", attempt=attempt, log=str(logfile))
        with logfile.open("a") as log:
            log.write(f"\nDownload attempt {attempt}\n")
            log.flush()
            child = subprocess.Popen(command, cwd=ROOT, env=env, stdin=subprocess.DEVNULL,
                                     stdout=log, stderr=subprocess.STDOUT)
            update(name, pid=child.pid)
            code = child.wait()
        update(name, exit_code=code)
        if code == 0:
            update(name, status="verified")
            return True
        if attempt < 3:
            time.sleep(15)
    update(name, status="failed")
    return False

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--wait-uwu-pid", type=int, default=0)
    parser.add_argument("--wait-references-pid", type=int, default=0)
    args = parser.parse_args()
    (ROOT / ".work").mkdir(exist_ok=True)
    (ROOT / "logs").mkdir(exist_ok=True)
    with (ROOT / ".work/source-downloads.lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        (ROOT / ".work/source-downloads.pid").write_text(str(os.getpid()) + "\n")
        env = dict(os.environ, JOBS=os.environ.get("JOBS", "8"))
        source = ["bash", str(ROOT / "scripts/init-uwu-source.sh"), "sync"]
        references = ["bash", "-c",
            'source "$1/scripts/proxy-env.sh"; exec python3 "$1/scripts/fetch-reference-sources.py" --jobs 3',
            "bash", str(ROOT)]
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            futures = [pool.submit(download, "uwu", args.wait_uwu_pid, source, env),
                       pool.submit(download, "references", args.wait_references_pid, references, env)]
            success = all([future.result() for future in futures])
        update("overall", status="verified" if success else "failed")
        return 0 if success else 1

if __name__ == "__main__":
    raise SystemExit(main())
