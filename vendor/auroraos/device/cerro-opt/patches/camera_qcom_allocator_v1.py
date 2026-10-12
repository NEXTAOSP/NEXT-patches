#!/usr/bin/env python3
"""Legacy name. Do NOT add allocator-V1-ndk next to V2 (Soong rejects it).

Delegates to patch_cerro_camera_bp_elf.py (check_elf_files: false).
"""
from pathlib import Path
import runpy
import sys

here = Path(__file__).resolve().parent
sys.argv = [str(here / "patch_cerro_camera_bp_elf.py"), *sys.argv[1:]]
runpy.run_path(str(here / "patch_cerro_camera_bp_elf.py"), run_name="__main__")
