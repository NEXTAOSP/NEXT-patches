#!/usr/bin/env python3
"""Keep Launcher3 aconfig libs publicly visible (AuroraNothingLauncher reuses them).

Narrow visibility lists replace Soong defaults and break iconloaderlib / WM Shell.
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: allow independent AuroraNothingLauncher"
CONTENT = '''// Copyright (C) 2023 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package {
    // See: http://go/android-license-faq
    default_applicable_licenses: ["Android-Apache-2.0"],
}

aconfig_declarations {
    name: "com_android_launcher3_flags",
    package: "com.android.launcher3",
    container: "system_ext",
    srcs: ["**/*.aconfig"],
    // AuroraOS: allow independent AuroraNothingLauncher (keep public — iconloaderlib/WM Shell also depend on these)
    visibility: [
        "//visibility:public",
    ],
}

java_aconfig_library {
    name: "com_android_launcher3_flags_lib",
    aconfig_declarations: "com_android_launcher3_flags",
    // AuroraOS: allow independent AuroraNothingLauncher (keep public — iconloaderlib/WM Shell also depend on these)
    visibility: [
        "//visibility:public",
    ],
}
'''


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    bp = root / "packages/apps/Launcher3/aconfig/Android.bp"
    if not bp.is_file():
        print(f"[nothing-aconfig] missing {bp}", file=sys.stderr)
        return 0
    if bp.read_text(encoding="utf-8") == CONTENT:
        print("[nothing-aconfig] already public")
        return 0
    bp.write_text(CONTENT, encoding="utf-8")
    print(f"[nothing-aconfig] wrote public visibility -> {bp}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
