#!/usr/bin/env python3
"""Patch BootAnimation.cpp for PlasmaOS / Evolution-X style boot animation selection."""
import sys
from pathlib import Path

BOOT_ANIMATION_FILES = r"""
static const char* const BOOT_ANIMATION_FILES[] = {
    "/product/media/bootanimation.zip",
    "/product/media/bootanimation_evo_reveal.zip",
    "/product/media/bootanimation_aokp.zip",
    "/product/media/bootanimation_cm.zip",
    "/product/media/bootanimation_ctos.zip",
    "/product/media/bootanimation_cyberpunk.zip",
    "/product/media/bootanimation_du.zip",
    "/product/media/bootanimation_google.zip",
    "/product/media/bootanimation_google_monet.zip",
    "/product/media/bootanimation_pac.zip",
    "/product/media/bootanimation_rr.zip",
    "/product/media/bootanimation_slim.zip",
    "/product/media/bootanimation_valorant.zip",
    "/data/misc/bootanim/bootanimation.zip",
};
"""

FIND_INTERNAL_OLD = """bool BootAnimation::findBootAnimationFileInternal(const std::vector<std::string> &files) {
    ATRACE_CALL();
    for (const std::string& f : files) {
        if (access(f.c_str(), R_OK) == 0) {
            mZipFileName = f.c_str();
            return true;
        }
    }
    return false;
}"""

FIND_INTERNAL_NEW = """bool BootAnimation::findBootAnimationFileInternal(const std::vector<std::string> &files) {
    ATRACE_CALL();
    for (const std::string& f : files) {
        if (!f.empty() && access(f.c_str(), R_OK) == 0) {
            mZipFileName = f.c_str();
            return true;
        }
    }
    if (!files.empty() && access(BOOT_ANIMATION_FILES[0], R_OK) == 0) {
        mZipFileName = BOOT_ANIMATION_FILES[0];
        return true;
    }
    return false;
}"""

FIND_FILE_OLD = """void BootAnimation::findBootAnimationFile() {
    ATRACE_CALL();
    const bool playDarkAnim = android::base::GetIntProperty("ro.boot.theme", 0) == 1;
    const std::string productBootanimationFile = PRODUCT_BOOTANIMATION_DIR +
        android::base::GetProperty("ro.product.bootanim.file", playDarkAnim ?
        PRODUCT_BOOTANIMATION_DARK_FILE : PRODUCT_BOOTANIMATION_FILE);
    static const std::vector<std::string> bootFiles = {
        APEX_BOOTANIMATION_FILE, productBootanimationFile,
        OEM_BOOTANIMATION_FILE, SYSTEM_BOOTANIMATION_FILE
    };
    static const std::vector<std::string> shutdownFiles = {
        PRODUCT_SHUTDOWNANIMATION_FILE, OEM_SHUTDOWNANIMATION_FILE, SYSTEM_SHUTDOWNANIMATION_FILE, ""
    };
    static const std::vector<std::string> userspaceRebootFiles = {
        PRODUCT_USERSPACE_REBOOT_ANIMATION_FILE, OEM_USERSPACE_REBOOT_ANIMATION_FILE,
        SYSTEM_USERSPACE_REBOOT_ANIMATION_FILE,
    };

    if (android::base::GetBoolProperty("sys.init.userspace_reboot.in_progress", false)) {
        findBootAnimationFileInternal(userspaceRebootFiles);
    } else if (mShuttingDown) {
        findBootAnimationFileInternal(shutdownFiles);
    } else {
        findBootAnimationFileInternal(bootFiles);
    }
}"""

FIND_FILE_NEW = """void BootAnimation::findBootAnimationFile() {
    ATRACE_CALL();
    char value[PROPERTY_VALUE_MAX];
    property_get("persist.sys.bootanimation_style", value, "0");
    const int bootAnimStyle = atoi(value);
    const char* selectedBootAnimation =
            (bootAnimStyle >= 0
             && bootAnimStyle < static_cast<int>(
                        sizeof(BOOT_ANIMATION_FILES) / sizeof(BOOT_ANIMATION_FILES[0])))
                    ? BOOT_ANIMATION_FILES[bootAnimStyle]
                    : BOOT_ANIMATION_FILES[0];
    static const std::vector<std::string> bootFiles = {
            std::string(selectedBootAnimation)
    };
    static const std::vector<std::string> shutdownFiles = {
        PRODUCT_SHUTDOWNANIMATION_FILE, OEM_SHUTDOWNANIMATION_FILE, SYSTEM_SHUTDOWNANIMATION_FILE, ""
    };
    static const std::vector<std::string> userspaceRebootFiles = {
        PRODUCT_USERSPACE_REBOOT_ANIMATION_FILE, OEM_USERSPACE_REBOOT_ANIMATION_FILE,
        SYSTEM_USERSPACE_REBOOT_ANIMATION_FILE,
    };

    if (android::base::GetBoolProperty("sys.init.userspace_reboot.in_progress", false)) {
        findBootAnimationFileInternal(userspaceRebootFiles);
    } else if (mShuttingDown) {
        findBootAnimationFileInternal(shutdownFiles);
    } else {
        findBootAnimationFileInternal(bootFiles);
    }
}"""

ANCHOR = "static const char BOOTANIM_DATA_DIR_PATH[] = \"/data/misc/bootanim\";"


def patch(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "BOOT_ANIMATION_FILES[]" in text and "persist.sys.bootanimation_style" in text:
        print(f"[bootanimation] {path} already patched")
        return

    if ANCHOR not in text:
        print(f"[bootanimation] 跳过: {path}: anchor not found for BOOT_ANIMATION_FILES（上游/Voltage 结构不同）")
        return

    if FIND_INTERNAL_OLD not in text:
        print(f"[bootanimation] 跳过: {path}: findBootAnimationFileInternal block not found")
        return

    if FIND_FILE_OLD not in text:
        print(f"[bootanimation] 跳过: {path}: findBootAnimationFile block not found")
        return

    text = text.replace(ANCHOR, BOOT_ANIMATION_FILES.strip() + "\n\n" + ANCHOR, 1)
    text = text.replace(FIND_INTERNAL_OLD, FIND_INTERNAL_NEW, 1)
    text = text.replace(FIND_FILE_OLD, FIND_FILE_NEW, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[bootanimation] patched {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(f"usage: {sys.argv[0]} <BootAnimation.cpp>")
    patch(Path(sys.argv[1]))
