#!/usr/bin/env python3
"""Filter adbroot / adb_root from libc custom_rom_hide sepolicy views.

Patches source/bionic in place and the vendor copy. Never overwrite source with
the vendor file wholesale (that previously dropped memfd APIs).

MARKER: AuroraOS: hide adbroot policy
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: hide adbroot policy"

OLD = """int custom_rom_hide_filter_sepolicy(const char* path) {
    if (!path) return -1;
    if (!is_app_process()) return -1;
    if (!path || reinterpret_cast<uintptr_t>(path) < 0x1000000) return -1;

    int saved_errno = errno;
    bool match = false;
    for (const char* const* p = kSepolicyFilterPaths; *p; ++p) {
        if (strcmp(path, *p) == 0) { match = true; break; }
    }
    if (!match) { errno = saved_errno; return -1; }

    int mem_fd = filter_file_with(path, [](const char* line, void*) {
        return strstr(line, "lineage") != nullptr;
    }, write_line_raw, nullptr);
    errno = saved_errno;
    return mem_fd;
}
"""

NEW = f"""// {MARKER}
static void wipe_policy_token(char* buf, size_t size, const char* token) {{
    const size_t n = strlen(token);
    if (n == 0 || size < n) return;
    for (size_t i = 0; i + n <= size; ) {{
        if (memcmp(buf + i, token, n) == 0) {{
            memset(buf + i, 'x', n);
            i += n;
        }} else {{
            ++i;
        }}
    }}
}}

static int sanitize_selinux_policy_blob(const char* path) {{
    size_t file_size = 0;
    char* content = read_file_raw(path, &file_size);
    if (!content) return -1;
    wipe_policy_token(content, file_size, "adbroot");
    wipe_policy_token(content, file_size, "adb_root");
    int mem_fd = create_encoded_memfd(path);
    if (mem_fd < 0) {{
        free(content);
        return -1;
    }}
    raw_write(mem_fd, content, file_size);
    free(content);
    raw_lseek(mem_fd, 0, SEEK_SET);
    return mem_fd;
}}

int custom_rom_hide_filter_sepolicy(const char* path) {{
    if (!path) return -1;
    if (!is_app_process()) return -1;
    if (!path || reinterpret_cast<uintptr_t>(path) < 0x1000000) return -1;

    int saved_errno = errno;
    if (strcmp(path, "/sys/fs/selinux/policy") == 0) {{
        int mem_fd = sanitize_selinux_policy_blob(path);
        errno = saved_errno;
        return mem_fd;
    }}
    bool match = false;
    for (const char* const* p = kSepolicyFilterPaths; *p; ++p) {{
        if (strcmp(path, *p) == 0) {{ match = true; break; }}
    }}
    if (!match) {{ errno = saved_errno; return -1; }}

    int mem_fd = filter_file_with(path, [](const char* line, void*) {{
        return strstr(line, "lineage") != nullptr
                || strstr(line, "adbroot") != nullptr
                || strstr(line, "adb_root") != nullptr;
    }}, write_line_raw, nullptr);
    errno = saved_errno;
    return mem_fd;
}}
"""


def patch_cpp(path: Path) -> None:
    if not path.is_file():
        print(f"[privexec] skip missing {path}")
        return
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        print(f"[privexec] already patched {path}")
        return
    if OLD not in text:
        print(f"[privexec] custom_rom_hide filter_sepolicy anchor missing (skip): {path}")
        return
    path.write_text(text.replace(OLD, NEW, 1), encoding="utf-8")
    print(f"[privexec] patched {path}")


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit(
            "usage: patch_custom_rom_hide_adbroot.py <SOURCE_DIR> [extra.cpp ...]"
        )
    source = Path(sys.argv[1])
    paths = [source / "bionic/libc/bionic/custom_rom_hide.cpp"]
    paths.extend(Path(p) for p in sys.argv[2:])
    for p in paths:
        patch_cpp(p)


if __name__ == "__main__":
    main()
