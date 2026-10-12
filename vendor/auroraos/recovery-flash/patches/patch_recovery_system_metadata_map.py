#!/usr/bin/env python3
"""Point recovery at /metadata/ota/aurora_block.map (cerro has no /cache partition).

MARKER: AuroraOS: metadata block.map
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: metadata block.map"

OLD_INSTALL = """            if (SystemProperties.get("persist.sys.recovery_update", "").equals("true") && filename.startsWith("/data/")) {
                if (processed) {
                    if (!BLOCK_MAP_FILE.exists()) {
                        Log.e(TAG, "Package claimed to have been processed but failed to find "
                                + "the block map file.");
                        throw new IOException("Failed to find block map file");
                    }
                } else {
                    FileWriter uncryptFile = new FileWriter(UNCRYPT_PACKAGE_FILE);
                    try {
                        uncryptFile.write(filename + "\\n");
                    } finally {
                        uncryptFile.close();
                    }
                    // UNCRYPT_PACKAGE_FILE needs to be readable and writable
                    // by system server.
                    if (!UNCRYPT_PACKAGE_FILE.setReadable(true, false)
                            || !UNCRYPT_PACKAGE_FILE.setWritable(true, false)) {
                        Log.e(TAG, "Error setting permission for " + UNCRYPT_PACKAGE_FILE);
                    }

                    BLOCK_MAP_FILE.delete();
                }

                // If the package is on the /data partition, use the block map
                // file as the package name instead.
                filename = "@/cache/recovery/block.map";
            }
"""

NEW_INSTALL = """            if (SystemProperties.get("persist.sys.recovery_update", "").equals("true") && filename.startsWith("/data/")) {
                // """ + MARKER + """
                // cerro fstab has no /cache; recovery cannot open @/cache/recovery/block.map.
                File metaMap = new File("/metadata/ota/aurora_block.map");
                if (processed) {
                    if (!BLOCK_MAP_FILE.exists()) {
                        Log.e(TAG, "Package claimed to have been processed but failed to find "
                                + "the block map file.");
                        throw new IOException("Failed to find block map file");
                    }
                    File metaDir = metaMap.getParentFile();
                    if (metaDir != null && (metaDir.isDirectory() || metaDir.mkdirs())) {
                        try (FileInputStream in = new FileInputStream(BLOCK_MAP_FILE);
                             FileOutputStream out = new FileOutputStream(metaMap)) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                out.write(buf, 0, n);
                            }
                            out.getFD().sync();
                        }
                        if (!metaMap.setReadable(true, false)) {
                            Log.w(TAG, "Error making metadata block map readable");
                        }
                    } else {
                        Log.e(TAG, "Cannot create " + metaMap.getParent());
                    }
                } else {
                    FileWriter uncryptFile = new FileWriter(UNCRYPT_PACKAGE_FILE);
                    try {
                        uncryptFile.write(filename + "\\n");
                    } finally {
                        uncryptFile.close();
                    }
                    // UNCRYPT_PACKAGE_FILE needs to be readable and writable
                    // by system server.
                    if (!UNCRYPT_PACKAGE_FILE.setReadable(true, false)
                            || !UNCRYPT_PACKAGE_FILE.setWritable(true, false)) {
                        Log.e(TAG, "Error setting permission for " + UNCRYPT_PACKAGE_FILE);
                    }

                    BLOCK_MAP_FILE.delete();
                    if (metaMap.exists() && !metaMap.delete()) {
                        Log.w(TAG, "failed to delete metadata block map");
                    }
                }

                if (processed && metaMap.exists()) {
                    filename = "@/metadata/ota/aurora_block.map";
                } else {
                    filename = "@/cache/recovery/block.map";
                }
            }
"""

OLD_SCHEDULE = """        if (SystemProperties.get("persist.sys.recovery_update", "").equals("true") && filename.startsWith("/data/")) {
            filename = "@/cache/recovery/block.map";
        }
"""

NEW_SCHEDULE = """        if (SystemProperties.get("persist.sys.recovery_update", "").equals("true") && filename.startsWith("/data/")) {
            // """ + MARKER + """
            File metaMap = new File("/metadata/ota/aurora_block.map");
            filename = metaMap.exists()
                    ? "@/metadata/ota/aurora_block.map"
                    : "@/cache/recovery/block.map";
        }
"""


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: patch_recovery_system_metadata_map.py <RecoverySystem.java>")
    path = Path(sys.argv[1])
    if not path.is_file():
        print(f"[local-flash] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[local-flash] already patched {path}")
        return
    if OLD_INSTALL not in text:
        raise SystemExit(f"[local-flash] installPackage /data block.map anchor missing: {path}")
    text = text.replace(OLD_INSTALL, NEW_INSTALL, 1)
    if OLD_SCHEDULE in text:
        text = text.replace(OLD_SCHEDULE, NEW_SCHEDULE, 1)
    if "import java.io.FileInputStream;" not in text:
        text = text.replace(
            "import java.io.File;\n",
            "import java.io.File;\nimport java.io.FileInputStream;\nimport java.io.FileOutputStream;\n",
            1,
        )
    path.write_text(text, encoding="utf-8")
    print(f"[local-flash] patched {path}")


if __name__ == "__main__":
    main()
