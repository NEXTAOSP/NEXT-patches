#!/usr/bin/env python3
"""Allow adb root on user *system* adbd when persist.sys.adb.root_ok=1.

Recovery adbd (adbd.recovery, -D__ANDROID_RECOVERY__) stays stock so Plasma
keep-root / persist / exit_on_close never run in recovery ramdisk. Recovery
USB hang is still handled by the 10s timeout in patch_recovery_usb_wait.py.

user 构建没有 adbd→su dyntransition（不编 userdebug su.te，不加 allow）。
keep-root 后 setcon 失败留在 u:r:adbd:s0 uid 0。流程对齐 userdebug：开机 shell，
adb root 写 service.adb.root=1 后 exit，init 重拉 adbd，不拆 USB。

MARKER: AuroraOS: user adb root
MARKER: AuroraOS: keep adbd uid0
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: user adb root"
MARKER_UID0 = "AuroraOS: keep adbd uid0"


def replace_one(text: str, olds: list[str], new: str) -> str | None:
    if new in text:
        return text
    for old in olds:
        if old in text:
            return text.replace(old, new, 1)
    return None


def patch_restart(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    new = f"""    bool allow_root = __android_log_is_debuggable();
#if !defined(__ANDROID_RECOVERY__)
    // {MARKER}
    allow_root = allow_root || android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
#endif
    if (!allow_root) {{
        WriteFdExactly(fd.get(), "adbd cannot run as root in production builds\\n");
        return;
    }}"""
    olds = [
        f"""    // {MARKER}
    bool aurora_root_ok = android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
    if (!__android_log_is_debuggable() && !aurora_root_ok) {{
        WriteFdExactly(fd.get(), "adbd cannot run as root in production builds\\n");
        return;
    }}""",
        """    if (!__android_log_is_debuggable()) {
        WriteFdExactly(fd.get(), "adbd cannot run as root in production builds\\n");
        return;
    }""",
    ]
    out = replace_one(text, olds, new)
    if out is None:
        raise SystemExit(f"[adb-root] restart_service.cpp anchor missing: {path}")
    if out == text:
        print(f"[adb-root] already patched {path}")
        return
    path.write_text(out, encoding="utf-8")
    print(f"[adb-root] patched {path}")


def patch_restart_usb(path: Path) -> None:
    """Keep stock restart_root/unroot: userdebug lets init restart adbd.

    Do not set sys.usb.config (usb_control_prop; also tears down QCOM UDC).
    """
    text = path.read_text(encoding="utf-8")
    patched_root = f"""    LOG(INFO) << "adbd restarting as root";
    android::base::SetProperty("service.adb.root", "1");
    WriteFdExactly(fd.get(), "restarting adbd as root\\n");
#if !defined(__ANDROID_RECOVERY__)
    // {MARKER}: unbind configfs UDC so the gadget can re-enumerate
    android::base::SetProperty("sys.usb.config", "none");
#endif
}}"""
    stock_root = """    LOG(INFO) << "adbd restarting as root";
    android::base::SetProperty("service.adb.root", "1");
    WriteFdExactly(fd.get(), "restarting adbd as root\\n");
}"""
    patched_unroot = f"""    LOG(INFO) << "adbd restarting as nonroot";
    android::base::SetProperty("service.adb.root", "0");
    WriteFdExactly(fd.get(), "restarting adbd as non root\\n");
#if !defined(__ANDROID_RECOVERY__)
    // {MARKER}: unbind configfs UDC so the gadget can re-enumerate
    android::base::SetProperty("sys.usb.config", "none");
#endif
}}"""
    stock_unroot = """    LOG(INFO) << "adbd restarting as nonroot";
    android::base::SetProperty("service.adb.root", "0");
    WriteFdExactly(fd.get(), "restarting adbd as non root\\n");
}"""
    changed = False
    if patched_root in text:
        text = text.replace(patched_root, stock_root, 1)
        changed = True
        print(f"[adb-root] reverted adbd usb none (root) {path.name}")
    elif stock_root in text:
        print(f"[adb-root] adbd usb none absent (root) {path.name}")
    else:
        raise SystemExit(f"[adb-root] restart_root_service usb-cycle anchor missing: {path}")
    if patched_unroot in text:
        text = text.replace(patched_unroot, stock_unroot, 1)
        changed = True
        print(f"[adb-root] reverted adbd usb none (unroot) {path.name}")
    elif stock_unroot in text:
        print(f"[adb-root] adbd usb none absent (unroot) {path.name}")
    else:
        raise SystemExit(f"[adb-root] restart_unroot_service usb-cycle anchor missing: {path}")
    if not changed:
        return
    path.write_text(text, encoding="utf-8")


def patch_main_drop(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    new = f"""    // {MARKER}
#if !defined(__ANDROID_RECOVERY__)
    // First start stays shell so ffs.ready can bind. persist only gates adb root.
    if (adb_root) {{
        drop = false;
    }}
    (void)ro_debuggable;
#else
    if (ro_debuggable && adb_root) {{
        drop = false;
    }}
#endif"""
    olds = [
        f"""    // {MARKER}
#if !defined(__ANDROID_RECOVERY__)
    // Switch on (persist, default on): keep uid 0 from first start. Avoid adb root USB restitch.
    if (adb_root || android::base::GetBoolProperty("persist.sys.adb.root_ok", true)) {{
        drop = false;
    }}
    (void)ro_debuggable;
#else
    if (ro_debuggable && adb_root) {{
        drop = false;
    }}
#endif""",
        f"""    // {MARKER}
#if !defined(__ANDROID_RECOVERY__)
    // Honor service.adb.root=1 (restart_service already gated persist.sys.adb.root_ok).
    if (adb_root) {{
        drop = false;
    }}
    (void)ro_debuggable;
#else
    if (ro_debuggable && adb_root) {{
        drop = false;
    }}
#endif""",
        f"""    // {MARKER}
    // Honor service.adb.root=1 (restart_service already gated persist.sys.adb.root_ok).
    if (adb_root) {{
        drop = false;
    }}
    (void)ro_debuggable;""",
        f"""    // {MARKER}
    bool aurora_root_ok = android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
    if ((ro_debuggable || aurora_root_ok) && adb_root) {{
        drop = false;
    }}""",
        """    if (ro_debuggable && adb_root) {
        drop = false;
    }""",
    ]
    out = replace_one(text, olds, new)
    if out is None:
        raise SystemExit(f"[adb-root] main.cpp drop-privileges anchor missing: {path}")
    if out == text:
        print(f"[adb-root] drop-flag already updated {path}")
        return
    path.write_text(out, encoding="utf-8")
    print(f"[adb-root] patched drop-flag {path}")


def patch_main_ffs_group(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    new = f"""    // {MARKER}: QCOM ffs is uid=2000 gid=1000 0660. uid 0 cannot dac_override.
    gid_t groups[] = {{AID_SYSTEM,       AID_ADB,          AID_LOG,          AID_INPUT,    AID_INET,
                      AID_NET_BT,       AID_NET_BT_ADMIN, AID_SDCARD_R, AID_SDCARD_RW,
                      AID_NET_BW_STATS, AID_READPROC,     AID_UHID,     AID_EXT_DATA_RW,
                      AID_EXT_OBB_RW,   AID_READTRACEFS}};"""
    olds = [
        new,
        """    gid_t groups[] = {AID_ADB,          AID_LOG,          AID_INPUT,    AID_INET,
                      AID_NET_BT,       AID_NET_BT_ADMIN, AID_SDCARD_R, AID_SDCARD_RW,
                      AID_NET_BW_STATS, AID_READPROC,     AID_UHID,     AID_EXT_DATA_RW,
                      AID_EXT_OBB_RW,   AID_READTRACEFS};""",
    ]
    out = replace_one(text, olds, new)
    if out is None:
        raise SystemExit(f"[adb-root] main.cpp ffs-group anchor missing: {path}")
    if out == text:
        print(f"[adb-root] ffs-group already patched {path}")
        return
    path.write_text(out, encoding="utf-8")
    print(f"[adb-root] patched ffs-group {path}")


def patch_main_setcon(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    new = f"""        if (root_seclabel != nullptr) {{
            if (selinux_android_setcon(root_seclabel) < 0) {{
#if !defined(__ANDROID_RECOVERY__)
                // {MARKER_UID0}
                LOG(WARNING) << "AuroraOS: su seclabel failed; keeping uid 0 in adbd context";
#else
                android::base::SetProperty("service.adb.root", "0");
                LOG(FATAL) << "Could not set SELinux context";
#endif
            }}
        }}"""
    olds = [
        f"""        if (root_seclabel != nullptr) {{
            if (selinux_android_setcon(root_seclabel) < 0) {{
                // {MARKER_UID0}
                // user builds deny adbd→su. Keep uid 0 in u:r:adbd:s0.
                LOG(WARNING) << "AuroraOS: su seclabel failed; keeping uid 0 in adbd context";
            }}
        }}""",
        """        if (root_seclabel != nullptr) {
            if (selinux_android_setcon(root_seclabel) < 0) {
                // If we failed to become root, don't try again to avoid a
                // restart loop.
                android::base::SetProperty("service.adb.root", "0");
                LOG(FATAL) << "Could not set SELinux context";
            }
        }""",
    ]
    out = replace_one(text, olds, new)
    if out is None:
        raise SystemExit(f"[adb-root] main.cpp setcon anchor missing: {path}")
    if out == text:
        print(f"[adb-root] setcon already patched {path}")
        return
    path.write_text(out, encoding="utf-8")
    print(f"[adb-root] patched setcon {path}")


def patch_sockets(path: Path) -> None:
    if not path.is_file():
        raise SystemExit(f"[adb-root] sockets.cpp missing: {path}")
    text = path.read_text(encoding="utf-8")
    new = f"""    // {MARKER}: system adbd only — recovery keeps stock exit_on_close
#if !defined(__ANDROID_RECOVERY__)
    bool allow_exit_root = __android_log_is_debuggable()
            || android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
#else
    bool allow_exit_root = __android_log_is_debuggable();
#endif
    if ((name.starts_with("root:") && getuid() != 0 && allow_exit_root) ||
        (name.starts_with("unroot:") && getuid() == 0) || name.starts_with("usb:") ||
        name.starts_with("tcpip:")) {{"""
    olds = [
        f"""    // {MARKER}: user persist.sys.adb.root_ok must also exit so init restarts adbd
    bool aurora_root_ok = android::base::GetBoolProperty("persist.sys.adb.root_ok", false);
    if ((name.starts_with("root:") && getuid() != 0 &&
         (__android_log_is_debuggable() || aurora_root_ok)) ||
        (name.starts_with("unroot:") && getuid() == 0) || name.starts_with("usb:") ||
        name.starts_with("tcpip:")) {{""",
        """    if ((name.starts_with("root:") && getuid() != 0 && __android_log_is_debuggable()) ||
        (name.starts_with("unroot:") && getuid() == 0) || name.starts_with("usb:") ||
        name.starts_with("tcpip:")) {""",
    ]
    out = replace_one(text, olds, new)
    if out is None:
        raise SystemExit(f"[adb-root] sockets.cpp exit_on_close anchor missing: {path}")
    if out == text:
        print(f"[adb-root] already patched {path}")
        return
    path.write_text(out, encoding="utf-8")
    print(f"[adb-root] patched {path}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_adbd_user_root.py <adb_daemon_dir>")
    d = Path(sys.argv[1])
    patch_restart(d / "restart_service.cpp")
    patch_restart_usb(d / "restart_service.cpp")
    patch_main_drop(d / "main.cpp")
    patch_main_ffs_group(d / "main.cpp")
    patch_main_setcon(d / "main.cpp")
    patch_sockets(d.parent / "sockets.cpp")


if __name__ == "__main__":
    main()
