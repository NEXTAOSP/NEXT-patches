# SPDX-License-Identifier: Apache-2.0
"""Server invariants required by Android's durable publication retry journal."""
import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from store import Vault


class TransferResumeTests(unittest.TestCase):
    def test_ambiguous_publication_retries_same_snapshot_after_restart(self):
        with tempfile.TemporaryDirectory() as root:
            vault = Vault(root, 1024 * 1024)
            ciphertext = b"opaque encrypted block"
            digest = hashlib.sha256(ciphertext).hexdigest()
            vault.upload_chunk(digest, ciphertext)
            # The client may lose the response after this durable publication.
            manifest = b"unchanged encrypted manifest from client publication journal"
            snapshot = vault.publish([digest], manifest)
            used = vault.used
            restarted = Vault(root, 1024 * 1024)
            self.assertTrue(restarted.has_chunk(digest))
            self.assertFalse(restarted.upload_chunk(digest, ciphertext))
            self.assertEqual(restarted.publish([digest], manifest), snapshot)
            self.assertEqual(restarted.list_snapshots(), [snapshot])
            self.assertEqual(restarted.used, used)
            self.assertEqual(restarted.get_snapshot(snapshot), ([digest], manifest))

    def test_resume_probe_refreshes_unpublished_block_grace_period(self):
        with tempfile.TemporaryDirectory() as root:
            vault = Vault(root, 1024 * 1024)
            block = b"unpublished encrypted data"
            digest = hashlib.sha256(block).hexdigest()
            vault.upload_chunk(digest, block)
            path = Path(root) / "chunks" / digest
            with patch("store.os.utime") as touch:
                self.assertTrue(vault.has_chunk(digest))
                touch.assert_called_once_with(path, None)
            with patch("store.os.utime") as touch:
                self.assertFalse(vault.has_chunk("0" * 64))
                touch.assert_not_called()

    def test_missing_block_cannot_be_published_on_resume(self):
        with tempfile.TemporaryDirectory() as root:
            vault = Vault(root, 1024 * 1024)
            with self.assertRaises(FileNotFoundError):
                vault.publish(["0" * 64], b"encrypted manifest")
            self.assertEqual(vault.list_snapshots(), [])
            self.assertEqual(vault.used, 0)

    def test_failed_upload_does_not_replace_valid_existing_data(self):
        with tempfile.TemporaryDirectory() as root:
            vault = Vault(root, 1024 * 1024)
            data = b"valid encrypted block"
            digest = hashlib.sha256(data).hexdigest()
            vault.upload_chunk(digest, data)
            with self.assertRaises(ValueError):
                vault.upload_chunk(digest, b"corrupt retry")
            self.assertEqual(vault.get_chunk(digest), data)
            self.assertEqual(vault.used, len(data))


if __name__ == "__main__":
    unittest.main()
