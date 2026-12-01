# SPDX-License-Identifier: Apache-2.0
"""HTTPS endpoint for an owner's Aurora backup vault."""

import argparse
import base64
import hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
import hmac
import ipaddress
import json
import logging
import os
from pathlib import Path
import re
import socket
import ssl
import subprocess
import time

from device_directory import load_directory, normalize_entry, register_device, select_rebind_address
from store import MAX_CHUNK, MAX_MANIFEST, MAX_REFERENCES, Vault

MAX_REGISTRATION = 8 * 1024


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_args):
        # Request URLs may contain snapshot and object identifiers.
        pass

    def reply(self, status, body=b"", content_type="application/octet-stream"):
        self.send_response(status)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Content-Type", content_type)
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def read_payload(self, limit):
        if self.headers.get("Transfer-Encoding"):
            raise ValueError("Transfer-Encoding is not supported")
        lengths = self.headers.get_all("Content-Length", [])
        if len(lengths) != 1 or not re.fullmatch(r"[0-9]{1,9}", lengths[0]):
            raise ValueError("Content-Length is required")
        size = int(lengths[0])
        if size > limit:
            raise OverflowError
        body = self.rfile.read(size)
        if len(body) != size:
            raise ValueError("Incomplete request body")
        return body

    def do_HEAD(self):
        self.dispatch("HEAD")

    def do_GET(self):
        self.dispatch("GET")

    def do_PUT(self):
        self.dispatch("PUT")

    def do_POST(self):
        self.dispatch("POST")

    def dispatch(self, method):
        authorization = self.headers.get_all("Authorization", [])
        if self.path == "/v1/devices":
            if self.server.directory_file is None:
                self.reply(404)
            elif method == "GET":
                self.dispatch_directory_read(authorization)
            elif method == "POST":
                self.dispatch_directory_register(authorization)
            else:
                self.reply(404)
            return
        if len(authorization) != 1 or not hmac.compare_digest(
                authorization[0].encode("latin-1"), self.server.authorization):
            self.reply(401)
            return

        vault = self.server.vault
        parts = self.path.split("/")
        try:
            if method == "GET" and parts == ["", "v1", "snapshot-catalog"]:
                self.reply(200, json.dumps(vault.snapshot_catalog()).encode(), "application/json")
                return
            if parts == ["", "v1", "snapshots"]:
                if method == "GET":
                    self.reply(200, json.dumps(vault.list_snapshots()).encode(),
                               "application/json")
                    return
                if method == "POST":
                    body = self.read_payload(MAX_MANIFEST + MAX_REFERENCES * 68 + 1)
                    header, separator, ciphertext = body.partition(b"\n")
                    if not separator or len(header) > MAX_REFERENCES * 68:
                        raise ValueError("Invalid snapshot framing")
                    references = json.loads(header)
                    if not isinstance(references, list):
                        raise ValueError("Expected a list of chunk digests")
                    snapshot = vault.publish(references, ciphertext)
                    self.reply(201, json.dumps({"snapshot": snapshot}).encode(),
                               "application/json")
                    return
            if len(parts) == 4 and parts[:2] == ["", "v1"]:
                collection, digest = parts[2:]
                if collection == "chunks":
                    if method == "HEAD":
                        self.reply(204 if vault.has_chunk(digest) else 404)
                        return
                    if method == "PUT":
                        created = vault.upload_chunk(digest, self.read_payload(MAX_CHUNK))
                        self.reply(201 if created else 204)
                        return
                    if method == "GET":
                        self.reply(200, vault.get_chunk(digest))
                        return
                if collection == "snapshots" and method == "GET":
                    references, ciphertext = vault.get_snapshot(digest)
                    header = json.dumps(references, separators=(",", ":")).encode()
                    self.reply(200, header + b"\n" + ciphertext)
                    return
        except OverflowError:
            self.reply(413)
            return
        except FileNotFoundError:
            self.reply(409 if method == "POST" else 404)
            return
        except (ValueError, RecursionError):
            self.reply(400)
            return
        except (TimeoutError, ConnectionError):
            self.close_connection = True
            return
        except OSError:
            self.reply(507)
            return
        self.reply(404)

    def dispatch_directory_read(self, authorization):
        if len(authorization) != 1 or not hmac.compare_digest(
                authorization[0].encode("latin-1"), self.server.directory_authorization):
            self.reply(401)
            return
        try:
            payload = load_directory(self.server.directory_file)
        except (OSError, ValueError, RecursionError):
            self.reply(503)
            return
        self.reply(200, payload, "application/json")

    def dispatch_directory_register(self, authorization):
        if self.server.directory_write_authorization is None:
            self.reply(404)
            return
        if len(authorization) != 1 or not hmac.compare_digest(
                authorization[0].encode("latin-1"),
                self.server.directory_write_authorization):
            self.reply(401)
            return
        try:
            body = self.read_payload(MAX_REGISTRATION)
            entry = json.loads(body)
            if not isinstance(entry, dict):
                raise ValueError("Invalid device entry")
            registered = register_device(self.server.directory_file, entry,
                                         self.client_address[0])
            self.reply(200, json.dumps(registered, separators=(",", ":")).encode(),
                       "application/json")
        except OverflowError:
            self.reply(413)
            return
        except (ValueError, RecursionError):
            self.reply(400)
            return
        except OSError:
            self.reply(507)
            return


class VaultServer(HTTPServer):
    def __init__(self, address, vault, token, tls_context, *, retention_days=None,
                 upload_grace_hours=72, directory_file=None, directory_token=None,
                 directory_write_token=None, advertised_device=None):
        self.retention_seconds = None if retention_days is None else retention_days * 86400
        self.upload_grace_seconds = upload_grace_hours * 3600
        self.next_prune = 0
        self.address_family = (socket.AF_INET6 if ":" in address[0] else socket.AF_INET)
        self.vault = vault
        self.authorization = b"Bearer " + token
        self.directory_file = directory_file
        self.directory_authorization = (b"Bearer " + directory_token
                                        if directory_token is not None else None)
        self.directory_write_authorization = (b"Bearer " + directory_write_token
                                              if directory_write_token is not None else None)
        self.tls_context = tls_context
        self.advertised_device = advertised_device
        self.next_advertisement = 0
        super().__init__(address, Handler)
        if advertised_device is not None:
            try:
                if directory_file is None:
                    raise ValueError("Self registration requires a device directory")
                entry = dict(advertised_device, port=self.server_port)
                register_device(directory_file, entry, address[0])
            except BaseException:
                self.server_close()
                raise

    def service_actions(self):
        self.refresh_advertisement()
        if time.monotonic() < self.next_prune:
            return
        self.next_prune = time.monotonic() + 3600
        now = time.time()
        snapshot_cutoff = None if self.retention_seconds is None else now - self.retention_seconds
        try:
            self.vault.prune(snapshot_cutoff, now - self.upload_grace_seconds)
        except (OSError, ValueError) as error:
            logging.warning("Vault cleanup failed (%s)", type(error).__name__)

    def refresh_advertisement(self):
        if self.advertised_device is None or self.directory_file is None:
            return
        now = time.monotonic()
        if now < self.next_advertisement:
            return
        self.next_advertisement = now + 15
        bind = self.server_address[0]
        try:
            register_device(
                self.directory_file,
                dict(self.advertised_device, port=self.server_port),
                bind,
            )
        except (OSError, ValueError) as error:
            logging.warning("Directory registration refresh failed (%s)", type(error).__name__)

    def get_request(self):
        connection, address = super().get_request()
        try:
            connection.settimeout(15)
            return self.tls_context.wrap_socket(connection, server_side=True), address
        except OSError:
            connection.close()
            raise


def interface_addresses(interface):
    result = subprocess.run(
        ["ip", "-j", "address", "show", "dev", interface],
        capture_output=True, check=True, timeout=3,
    )
    addresses = []
    for device in json.loads(result.stdout):
        if device.get("ifname") != interface:
            continue
        for record in device.get("addr_info", []):
            if record.get("scope") == "global" and not record.get("tentative"):
                addresses.append(str(ipaddress.ip_address(record["local"])))
    return {interface: addresses}


def serve_on_interface(create_server, initial_address, interface):
    """Reopen the listener only on addresses assigned to the selected interface."""
    address = initial_address
    server = None
    next_check = 0
    try:
        while True:
            now = time.monotonic()
            if now >= next_check:
                next_check = now + 5
                try:
                    candidate = select_rebind_address(address, interface, interface_addresses(interface))
                except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError):
                    candidate = None
                if server is not None and candidate != address:
                    server.server_close()
                    server = None
                if server is None and candidate is not None:
                    try:
                        server = create_server(candidate)
                        server.timeout = 1
                        address = candidate
                    except (OSError, ValueError) as error:
                        logging.warning("Vault listener unavailable (%s)", type(error).__name__)
            if server is None:
                time.sleep(1)
            else:
                server.handle_request()
                server.service_actions()
    finally:
        if server is not None:
            server.server_close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bind", required=True, type=ipaddress.ip_address)
    parser.add_argument("--port", type=int, default=8443)
    parser.add_argument("--follow-interface", help="Follow address changes on this Linux interface")
    parser.add_argument("--directory", required=True, type=Path)
    parser.add_argument("--quota-bytes", required=True, type=int)
    parser.add_argument("--token-file", required=True, type=Path)
    parser.add_argument("--device-directory", type=Path)
    parser.add_argument("--device-name",
                        help="Register this backup server in its device directory at startup")
    parser.add_argument("--directory-token-file", type=Path)
    parser.add_argument("--directory-write-token-file", type=Path)
    parser.add_argument("--cert", required=True, type=Path)
    parser.add_argument("--key", required=True, type=Path)
    parser.add_argument("--retention-days", type=int,
                        help="Expire snapshots older than this many days; default keeps all")
    parser.add_argument("--upload-grace-hours", type=int, default=72,
                        help="Keep unused upload blocks for this many hours (default: 72)")
    exports = parser.add_mutually_exclusive_group()
    exports.add_argument("--export-pairing", type=Path)
    exports.add_argument("--export-pairing-qr", type=Path)
    exports.add_argument("--export-directory-pairing", type=Path)
    exports.add_argument("--export-directory-write-pairing", type=Path)
    args = parser.parse_args()
    if args.bind.is_unspecified or args.bind.is_multicast:
        parser.error("Use a specific local interface address")
    if not 1 <= args.port <= 65535:
        parser.error("Port must be between 1 and 65535")
    if ((args.retention_days is not None and not 1 <= args.retention_days <= 36500)
            or not 1 <= args.upload_grace_hours <= 876000):
        parser.error("Retention must be 1–36500 days and upload grace 1–876000 hours")
    token = args.token_file.read_bytes().strip()
    if not re.fullmatch(rb"[a-f0-9]{64}", token):
        parser.error("Token file must contain a 32-byte random token encoded as lowercase hex")
    directory_token = None
    directory_write_token = None
    if bool(args.device_directory) != bool(args.directory_token_file):
        parser.error("Specify both --device-directory and --directory-token-file")
    if args.directory_token_file:
        directory_token = args.directory_token_file.read_bytes().strip()
        if not re.fullmatch(rb"[a-f0-9]{64}", directory_token) or directory_token == token:
            parser.error("Directory token must be a separate 32-byte random hex token")
    if args.directory_write_token_file:
        if args.directory_token_file is None:
            parser.error("Enable the device directory before its write token")
        directory_write_token = args.directory_write_token_file.read_bytes().strip()
        if (not re.fullmatch(rb"[a-f0-9]{64}", directory_write_token)
                or directory_write_token in (token, directory_token)):
            parser.error("Directory write token must be a separate 32-byte random hex token")
    advertised_device = None
    if args.device_name:
        if args.device_directory is None:
            parser.error("--device-name requires a device directory")
        pem = args.cert.read_text(encoding="ascii").split("-----END CERTIFICATE-----", 1)[0]
        certificate = ssl.PEM_cert_to_DER_cert(pem + "-----END CERTIFICATE-----")
        try:
            advertised_device = normalize_entry({
                "name": args.device_name,
                "fingerprint": hashlib.sha256(certificate).hexdigest(),
                "address": str(args.bind), "port": args.port,
                "capabilities": ["backup"],
            }, set())
        except ValueError as error:
            parser.error(str(error))
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(args.cert, args.key)
    if args.export_directory_pairing and directory_token is None:
        parser.error("Enable the device directory before exporting its pairing")
    if args.export_directory_write_pairing and directory_write_token is None:
        parser.error("Enable the directory write token before exporting its pairing")
    if (args.export_pairing or args.export_pairing_qr or args.export_directory_pairing
            or args.export_directory_write_pairing):
        pem = args.cert.read_text(encoding="ascii").split("-----END CERTIFICATE-----", 1)[0]
        certificate = ssl.PEM_cert_to_DER_cert(pem + "-----END CERTIFICATE-----")
        host = f"[{args.bind}]" if args.bind.version == 6 else str(args.bind)
        fingerprint = hashlib.sha256(certificate).hexdigest()
        pairing = {
            "version": 1,
            "endpoint": f"https://{host}:{args.port}",
            "token": token.decode("ascii"),
            "certificate": base64.b64encode(certificate).decode("ascii"),
            "fingerprint": fingerprint,
        }
        if args.export_directory_pairing:
            pairing["role"] = "directory"
            pairing["token"] = directory_token.decode("ascii")
        if args.export_directory_write_pairing:
            pairing["role"] = "directory-write"
            pairing["token"] = directory_write_token.decode("ascii")
        payload = json.dumps(pairing, separators=(",", ":")).encode("ascii")
        target = (args.export_pairing or args.export_pairing_qr
                  or args.export_directory_pairing or args.export_directory_write_pairing)
        if args.export_pairing_qr:
            try:
                payload = subprocess.run(
                    ["qrencode", "-l", "M", "-s", "8", "-o", "-"], input=payload,
                    capture_output=True, check=True, timeout=15).stdout
            except FileNotFoundError:
                parser.error("Install qrencode to export a pairing QR image")
            except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
                parser.error("QR encoding failed; try the JSON export")
        fd = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        try:
            with os.fdopen(fd, "wb") as output:
                output.write(payload)
        except OSError:
            target.unlink(missing_ok=True)
            raise
        print("Certificate SHA-256:", fingerprint)
        return
    vault = Vault(args.directory, args.quota_bytes)
    def create_server(bind):
        return VaultServer((bind, args.port), vault, token, context,
                           retention_days=args.retention_days,
                           upload_grace_hours=args.upload_grace_hours,
                           directory_file=args.device_directory,
                           directory_token=directory_token,
                           directory_write_token=directory_write_token,
                           advertised_device=advertised_device)

    try:
        if args.follow_interface:
            try:
                addresses = interface_addresses(args.follow_interface)
            except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError):
                parser.error("Cannot inspect the selected interface using ip")
            if str(args.bind) not in addresses[args.follow_interface]:
                parser.error("--bind must be assigned to --follow-interface at startup")
            serve_on_interface(create_server, str(args.bind), args.follow_interface)
        else:
            with create_server(str(args.bind)) as server:
                server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
