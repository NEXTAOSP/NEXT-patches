# SPDX-License-Identifier: Apache-2.0
"""Host regression checks for automatic backup-server advertisement."""

import json
import http.client
from pathlib import Path
import ssl
import subprocess
import tempfile
import threading
import unittest

from device_directory import load_directory, register_device
from server import VaultServer


class ServerAdvertisementTests(unittest.TestCase):
    def test_advertisement_is_queryable_over_authenticated_https(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            cert, key = root / "cert.pem", root / "key.pem"
            subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                            "-keyout", str(key), "-out", str(cert), "-days", "1",
                            "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost"],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            context.load_cert_chain(cert, key)
            from store import Vault
            with VaultServer(("127.0.0.1", 0), Vault(root / "vault", 1_000_000),
                             b"1" * 64, context, directory_file=root / "devices.json",
                             directory_token=b"2" * 64,
                             advertised_device=dict(name="Desktop", fingerprint="a" * 64,
                                                    address="10.5.0.3", port=8443,
                                                    capabilities=["backup"])) as server:
                worker = threading.Thread(target=server.serve_forever)
                worker.start()
                try:
                    for token, expected in (("1" * 64, 401), ("2" * 64, 200)):
                        connection = http.client.HTTPSConnection(
                            "localhost", server.server_port, timeout=3,
                            context=ssl.create_default_context(cafile=str(cert)))
                        try:
                            connection.request("GET", "/v1/devices", headers={
                                "Authorization": "Bearer " + token})
                            response = connection.getresponse()
                            body = response.read()
                            self.assertEqual(response.status, expected)
                            if expected == 200:
                                self.assertEqual(json.loads(body)["devices"][0]["port"],
                                                 server.server_port)
                        finally:
                            connection.close()
                finally:
                    server.shutdown()
                    worker.join()

    def test_restart_updates_existing_certificate_and_keeps_other_devices(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "devices.json"
            other = dict(name="Other", fingerprint="b" * 64, address="10.5.0.2",
                         port=8443, capabilities=["backup"])
            register_device(path, other, "10.5.0.2")
            entry = dict(name="Desktop", fingerprint="a" * 64, address="10.5.0.3",
                         port=8443, capabilities=["backup"])
            for address in ("10.5.0.3", "fd00::4"):
                entry["address"] = address
                with VaultServer(("127.0.0.1", 0), None, b"1" * 64, None,
                                 directory_file=path, directory_token=b"2" * 64,
                                 advertised_device=entry) as server:
                    devices = json.loads(load_directory(path))["devices"]
                    self.assertEqual(len(devices), 2)
                    advertised = next(d for d in devices if d["fingerprint"] == "a" * 64)
                    self.assertEqual(advertised["address"], address)
                    self.assertEqual(advertised["port"], server.server_port)
                    self.assertIn(other, devices)
            self.assertFalse(list(path.parent.glob(".devices-*")))

    def test_failed_registration_preserves_existing_directory(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "devices.json"
            register_device(path, dict(name="Other", fingerprint="b" * 64,
                                      address="10.5.0.2", port=8443,
                                      capabilities=["backup"]), "10.5.0.2")
            previous = path.read_bytes()
            with self.assertRaises(ValueError):
                VaultServer(("127.0.0.1", 0), None, b"1" * 64, None,
                            directory_file=path, directory_token=b"2" * 64,
                            advertised_device=dict(name="Invalid", fingerprint="bad"))
            self.assertEqual(path.read_bytes(), previous)

    def test_without_advertisement_does_not_create_directory(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "devices.json"
            with VaultServer(("127.0.0.1", 0), None, b"1" * 64, None,
                             directory_file=path, directory_token=b"2" * 64):
                self.assertFalse(path.exists())


if __name__ == "__main__":
    unittest.main()

from device_directory import select_rebind_address


class RebindSelectionTest(unittest.TestCase):
    def test_keeps_current_address_when_still_present(self):
        self.assertEqual(
            select_rebind_address("10.147.20.2", "zt0", {"zt0": ["10.147.20.2", "10.147.20.3"]}),
            "10.147.20.2")

    def test_prefers_same_version_on_the_same_interface(self):
        self.assertEqual(
            select_rebind_address(
                "10.147.20.2",
                "zt0",
                {"zt0": ["fd00::2", "10.147.20.9"], "wlan0": ["192.0.2.8"]}),
            "10.147.20.9")

    def test_returns_none_when_the_interface_has_no_routable_address(self):
        self.assertIsNone(select_rebind_address("10.147.20.2", "zt0", {"zt0": ["127.0.0.1"]}))


class FollowInterfaceTests(unittest.TestCase):
    def test_listener_closes_during_address_loss_and_reopens_on_new_address(self):
        from unittest.mock import Mock, call, patch
        from server import serve_on_interface

        original, replacement = Mock(), Mock()
        create = Mock(side_effect=[original, replacement])
        observations = [
            {"zt0": ["10.5.0.2"]},
            {"zt0": [], "eth0": ["10.5.0.9"]},
            {"zt0": ["10.5.0.3"]},
            KeyboardInterrupt(),
        ]
        with (
            patch("server.interface_addresses", side_effect=observations),
            patch("server.time.monotonic", side_effect=[0, 5, 10, 15]),
            patch("server.time.sleep"),
            self.assertRaises(KeyboardInterrupt),
        ):
            serve_on_interface(create, "10.5.0.2", "zt0")
        self.assertEqual(create.call_args_list, [call("10.5.0.2"), call("10.5.0.3")])
        original.handle_request.assert_called_once()
        original.server_close.assert_called_once()
        replacement.handle_request.assert_called_once()
        replacement.server_close.assert_called_once()
