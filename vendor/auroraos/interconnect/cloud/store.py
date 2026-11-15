# SPDX-License-Identifier: Apache-2.0
"""Local storage for one Aurora backup vault. All payloads are client ciphertext."""

import hashlib
import json
import os
from pathlib import Path
import re
import tempfile
import threading
import time

MAX_CHUNK = 8 * 1024 * 1024
MAX_MANIFEST = 4 * 1024 * 1024
MAX_REFERENCES = 100_000
DIGEST = re.compile(r"[a-f0-9]{64}")


def checked_digest(value):
    if not isinstance(value, str) or not DIGEST.fullmatch(value):
        raise ValueError("Expected a lowercase SHA-256 digest")
    return value


class Vault:
    """Immutable encrypted chunks and snapshots, managed by one server process."""

    def __init__(self, root, quota_bytes):
        if quota_bytes <= 0:
            raise ValueError("Quota must be positive")
        self.root = Path(root)
        self.quota = quota_bytes
        self.lock = threading.Lock()
        for directory in ("chunks", "snapshots"):
            (self.root / directory).mkdir(mode=0o700, parents=True, exist_ok=True)
        self.used = sum(file.stat().st_size for directory in ("chunks", "snapshots")
                        for file in (self.root / directory).iterdir()
                        if DIGEST.fullmatch(file.name))

    def _store(self, directory, digest, data):
        destination = self.root / directory / digest
        if destination.exists():
            if destination.read_bytes() != data:
                raise ValueError("Stored object does not match the supplied bytes")
            return False
        if len(data) > self.quota - self.used:
            raise OSError("Vault quota exceeded")
        fd, temporary = tempfile.mkstemp(prefix=".upload-", dir=destination.parent)
        try:
            with os.fdopen(fd, "wb") as pending:
                pending.write(data)
                pending.flush()
                os.fsync(pending.fileno())
            os.replace(temporary, destination)
            self.used += len(data)
            if os.name != "nt":
                directory_fd = os.open(destination.parent, os.O_RDONLY)
                try:
                    os.fsync(directory_fd)
                finally:
                    os.close(directory_fd)
        finally:
            Path(temporary).unlink(missing_ok=True)
        return True

    def upload_chunk(self, digest, ciphertext):
        checked_digest(digest)
        if not 0 < len(ciphertext) <= MAX_CHUNK:
            raise ValueError("Invalid chunk size")
        if hashlib.sha256(ciphertext).hexdigest() != digest:
            raise ValueError("Chunk checksum mismatch")
        with self.lock:
            created = self._store("chunks", digest, ciphertext)
            if not created:
                os.utime(self.root / "chunks" / digest, None)
            return created

    def publish(self, references, manifest_ciphertext):
        if not 0 < len(manifest_ciphertext) <= MAX_MANIFEST:
            raise ValueError("Invalid manifest size")
        if len(references) > MAX_REFERENCES:
            raise ValueError("Too many chunk references")
        encoded = json.dumps([checked_digest(ref) for ref in references],
                             separators=(",", ":")).encode() + b"\n" + manifest_ciphertext
        digest = hashlib.sha256(encoded).hexdigest()
        with self.lock:
            if any(not (self.root / "chunks" / ref).is_file() for ref in references):
                raise FileNotFoundError("Snapshot references a missing chunk")
            self._store("snapshots", digest, encoded)
        return digest

    def list_snapshots(self):
        with self.lock:
            return sorted(file.name for file in (self.root / "snapshots").iterdir()
                          if DIGEST.fullmatch(file.name))

    def snapshot_catalog(self):
        with self.lock:
            entries = [{"id": file.name, "created_ms": file.stat().st_mtime_ns // 1_000_000}
                       for file in (self.root / "snapshots").iterdir()
                       if DIGEST.fullmatch(file.name)]
        return sorted(entries, key=lambda entry: (entry["created_ms"], entry["id"]), reverse=True)

    def get_snapshot(self, digest):
        with self.lock:
            data = (self.root / "snapshots" / checked_digest(digest)).read_bytes()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError("Stored snapshot checksum mismatch")
        header, _, manifest = data.partition(b"\n")
        return json.loads(header), manifest

    def has_chunk(self, digest):
        # An authenticated resume probe gives the upload another grace period.
        chunk = self.root / "chunks" / checked_digest(digest)
        with self.lock:
            if not chunk.is_file():
                return False
            os.utime(chunk, None)
            return True

    def get_chunk(self, digest):
        with self.lock:
            data = (self.root / "chunks" / checked_digest(digest)).read_bytes()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError("Stored chunk checksum mismatch")
        return data

    def prune(self, snapshots_before, uploads_before):
        """Remove expired snapshots and unreferenced chunks older than the upload grace period."""
        if uploads_before >= time.time():
            raise ValueError("Upload cutoff must be in the past")
        with self.lock:
            retained = set()
            expired = []
            for file in (self.root / "snapshots").iterdir():
                if not DIGEST.fullmatch(file.name):
                    continue
                if snapshots_before is not None and file.stat().st_mtime < snapshots_before:
                    expired.append(file)
                else:
                    data = file.read_bytes()
                    if hashlib.sha256(data).hexdigest() != file.name:
                        raise ValueError("Stored snapshot checksum mismatch")
                    retained.update(json.loads(data.partition(b"\n")[0]))
            for file in expired:
                self._remove(file)
            for directory in ("chunks", "snapshots"):
                for file in (self.root / directory).glob(".upload-*"):
                    if file.stat().st_mtime < uploads_before:
                        file.unlink()
            for file in (self.root / "chunks").iterdir():
                if (DIGEST.fullmatch(file.name) and file.name not in retained
                        and file.stat().st_mtime < uploads_before):
                    self._remove(file)

    def _remove(self, file):
        size = file.stat().st_size
        file.unlink()
        self.used -= size
