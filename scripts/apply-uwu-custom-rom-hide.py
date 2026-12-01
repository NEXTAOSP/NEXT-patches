#!/usr/bin/env python3
"""Retired: Custom ROM Hide is superseded by Neoteric HideDeveloperStatus."""
import sys

MSG = (
    "patches/uwu/custom-rom-hide is superseded and must not be applied.\n"
    "Use: python3 scripts/apply-uwu-neoteric-hide-developer-status.py check|apply|revert\n"
    "See docs/features/20261122-neoteric-hide-developer-status.md\n"
)


def main() -> int:
    sys.stderr.write(MSG)
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
