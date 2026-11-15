# SPDX-License-Identifier: Apache-2.0
"""Validate, serve, and update the owner's device directory."""

import ipaddress
import json
import os
import re
import tempfile

MAX_DIRECTORY_BYTES = 64 * 1024
CAPABILITIES = ("backup", "remote-input", "files", "clipboard")


def normalize_entry(entry, seen):
    if not isinstance(entry, dict):
        raise ValueError("Invalid device entry")
    name = entry.get("name")
    fingerprint = entry.get("fingerprint")
    port = entry.get("port")
    address = entry.get("address")
    capabilities = entry.get("capabilities")
    if (not isinstance(name, str) or not 1 <= len(name) <= 80
            or not name.isprintable() or not name.strip()
            or not isinstance(fingerprint, str)
            or not re.fullmatch(r"[a-f0-9]{64}", fingerprint) or fingerprint in seen
            or type(port) is not int or not 1 <= port <= 65535
            or not isinstance(address, str) or "%" in address
            or not isinstance(capabilities, list) or not capabilities
            or any(item not in CAPABILITIES for item in capabilities)):
        raise ValueError("Invalid device entry")
    ip = ipaddress.ip_address(address)
    if ip.is_unspecified or ip.is_multicast or ip.is_loopback or ip.is_link_local:
        raise ValueError("Invalid device address")
    seen.add(fingerprint)
    return {
        "name": name, "fingerprint": fingerprint, "address": str(ip),
        "port": port, "capabilities": sorted(set(capabilities)),
    }


def _routable(address):
    try:
        ip = ipaddress.ip_address(address)
    except ValueError:
        return None
    if ip.is_unspecified or ip.is_multicast or ip.is_loopback or ip.is_link_local:
        return None
    return str(ip)


def _read_devices(path):
    if not path.exists():
        return []
    with path.open("rb") as source:
        raw = source.read(MAX_DIRECTORY_BYTES + 1)
    if len(raw) > MAX_DIRECTORY_BYTES:
        raise ValueError("Device directory is too large")
    devices = json.loads(raw)
    if not isinstance(devices, list) or len(devices) > 128:
        raise ValueError("Expected up to 128 directory entries")
    result = []
    seen = set()
    for entry in devices:
        result.append(normalize_entry(entry, seen))
    return result


def _write_devices(path, devices):
    payload = json.dumps(devices, separators=(",", ":")).encode()
    if len(payload) > MAX_DIRECTORY_BYTES:
        raise ValueError("Device directory is too large")
    fd, tmp = tempfile.mkstemp(prefix=".devices-", dir=path.parent)
    try:
        with os.fdopen(fd, "wb") as output:
            output.write(payload)
            output.flush()
            os.fsync(output.fileno())
        os.replace(tmp, path)
    except BaseException:
        os.unlink(tmp)
        raise


def load_directory(path):
    devices = _read_devices(path)
    response = json.dumps({"version": 1, "devices": devices}, separators=(",", ":")).encode()
    if len(response) > MAX_DIRECTORY_BYTES:
        raise ValueError("Device directory response is too large")
    return response


def register_device(path, entry, source_address):
    normalized = normalize_entry(entry, set())
    observed = _routable(source_address)
    if observed is not None:
        normalized["address"] = observed
    existing = _read_devices(path)
    others = [device for device in existing
              if device["fingerprint"] != normalized["fingerprint"]]
    if len(others) >= 128:
        raise ValueError("Device directory is full")
    devices = others + [normalized]
    devices.sort(key=lambda device: device["fingerprint"])
    _write_devices(path, devices)
    return normalized


def select_rebind_address(current, interface, addresses_by_interface):
    """Keep the current address when it still exists; otherwise pick another routable address on the same interface."""
    present = list(addresses_by_interface.get(interface, ()))
    if current in present and _routable(current):
        return current
    current_version = None
    try:
        current_version = ipaddress.ip_address(current).version
    except ValueError:
        pass
    same_version = []
    other = []
    for address in present:
        if not _routable(address):
            continue
        if current_version is not None and ipaddress.ip_address(address).version == current_version:
            same_version.append(address)
        else:
            other.append(address)
    return (same_version or other or [None])[0]
