/*
 * Copyright (C) 2025-2026 AxionOS
 * Copyright (C) 2026 VoltageOS
 * Copyright (C) 2026 AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 *
 * VoltageOS 17-grade bionic environment hiding with AuroraAOSP per-process Zygote bitmask:
 *   - When g_env_hide_mask == 0 (all non-selected apps / excluded games like Honor of Kings),
 *     every entry returns immediately without touching memfd, procfs, or errno.
 *   - Includes VoltageOS 17 fixes: Android 17 zygote_next / _zygote_native / <pre-initialized>
 *     exemption, canonical /proc/<pid>/... memfd link decoding, O_CLOEXEC & O_NOFOLLOW handling,
 *     uniform ENOENT in faccessat, RRO listing/maps-only filtering (never blocking openat),
 *     and optional mounts/statfs toggle (AURORA_HIDE_MOUNTS_STATFS, default OFF).
 */

#include "private/aurora_env_hide.h"

#include <errno.h>
#include <fcntl.h>
#include <linux/magic.h>
#include <linux/memfd.h>
#include <linux/stat.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/statfs.h>
#include <sys/syscall.h>
#include <unistd.h>
#include <private/android_filesystem_config.h>

#ifndef OVERLAYFS_SUPER_MAGIC
#define OVERLAYFS_SUPER_MAGIC 0x794c7630
#endif
#ifndef EROFS_SUPER_MAGIC_V1
#define EROFS_SUPER_MAGIC_V1 0xe0f5e1e2
#endif
#ifndef __predict_false
#define __predict_false(exp) __builtin_expect((exp), 0)
#endif

#define HIDE_MEMFD_TAG "mf"
#define HIDE_MEMFD_NAME_PREFIX HIDE_MEMFD_TAG ":"
#define HIDE_MEMFD_LINK_PREFIX "/memfd:" HIDE_MEMFD_TAG ":"
#define HIDE_MEMFD_LINK_PREFIX_LEN (sizeof(HIDE_MEMFD_LINK_PREFIX) - 1)
#define HIDE_TRACKED_FD_LIMIT 32768
#define HIDE_TRACKED_FD_WORD_BITS 64
#define HIDE_TRACKED_FD_WORD_COUNT (HIDE_TRACKED_FD_LIMIT / HIDE_TRACKED_FD_WORD_BITS)

struct PrefixEntry {
    const char* str;
    size_t len;
};
#define PE(s) { s, sizeof(s) - 1 }

// Process-private bitmask; never cached in zygote preload. Default 0 = 100% passthrough.
static uint32_t g_env_hide_mask = AURORA_HIDE_NONE;
static uint64_t g_substituted_fd_bits[HIDE_TRACKED_FD_WORD_COUNT];

void aurora_env_hide_set_mask(uint32_t mask) {
    __atomic_store_n(&g_env_hide_mask, mask, __ATOMIC_RELEASE);
}

uint32_t aurora_env_hide_get_mask(void) {
    return __atomic_load_n(&g_env_hide_mask, __ATOMIC_ACQUIRE);
}

static inline bool has_flag(uint32_t flag) {
    uint32_t m = __atomic_load_n(&g_env_hide_mask, __ATOMIC_ACQUIRE);
    return __predict_false((m & flag) != 0);
}

static const PrefixEntry kRomKeywords[] = {
    PE("lineage"), PE("Lineage"),
    PE("uwu"), PE("uwuaosp"), PE("uwuAOSP"),
    PE("aurora"), PE("Aurora"), PE("auroraaosp"), PE("AuroraAOSP"),
    PE("voltage"), PE("VoltageOS"),
    PE("evolution"), PE("omnirom"), PE("aospa"),
    PE("ksu"), PE("KSU"), PE("sukisu"), PE("SukiSU"),
    { nullptr, 0 }
};

static const PrefixEntry kRomArtifactPrefixes[] = {
    PE("org.lineageos."), PE("org.uwuaosp."), PE("org.auroraaosp."),
    PE("org.evolution."), PE("lineage-sdk"), PE("lineagesettings"),
    PE("com.android.axion."), PE("org.libremobileos."),
    { nullptr, 0 }
};

static const PrefixEntry kOverlayDirs[] = {
    PE("/system/overlay"), PE("/system_ext/overlay"),
    PE("/product/overlay"), PE("/vendor/overlay"), PE("/odm/overlay"),
    { nullptr, 0 }
};

static const PrefixEntry kConfigDirs[] = {
    PE("/system/etc/selinux"),      PE("/system_ext/etc/selinux"),
    PE("/product/etc/selinux"),     PE("/vendor/etc/selinux"),
    PE("/odm/etc/selinux"),
    PE("/system/etc/permissions"),  PE("/system_ext/etc/permissions"),
    PE("/product/etc/permissions"), PE("/vendor/etc/permissions"),
    PE("/system/etc/sysconfig"),    PE("/system_ext/etc/sysconfig"),
    PE("/product/etc/sysconfig"),
    PE("/system/etc/vintf"),        PE("/system_ext/etc/vintf"),
    PE("/product/etc/vintf"),       PE("/vendor/etc/vintf"),
    { nullptr, 0 }
};

static const char* const kMountFilterKeywords[] = {
    "/debug_ramdisk", "overlay", "magisk", "ksu", "KSU", "ksud", "apatch", "/data/adb", nullptr
};

static const char* const kBlockedExactPaths[] = {
    "/data/adbroot",
    "/system/bin/adb_root",
    "/system_ext/bin/adb_root",
    "/system/system_ext/bin/adb_root",
    "/data/uwuaosp_updates",
    nullptr
};

static const PrefixEntry kSpoofedEmptyPropPrefixes[] = {
    PE("ro.aurora."),
    PE("ro.uwu."),
    PE("ro.lineage."),
    PE("ro.modversion"),
    PE("sys.aurora.ksu."),
    PE("persist.sys.aurora.ksu."),
    PE("debug.aurora.ksu."),
    { nullptr, 0 }
};

// --- Raw syscalls (avoid recursion) ---
static inline int raw_openat(const char* path, int flags) {
    return static_cast<int>(syscall(__NR_openat, AT_FDCWD, path, flags, 0));
}
static inline ssize_t raw_read(int fd, void* buf, size_t count) {
    return syscall(__NR_read, fd, buf, count);
}
static inline ssize_t raw_write(int fd, const void* buf, size_t count) {
    return syscall(__NR_write, fd, buf, count);
}
static inline off_t raw_lseek(int fd, off_t off, int whence) {
    return static_cast<off_t>(syscall(__NR_lseek, fd, off, whence));
}
static inline int raw_close(int fd) {
    return static_cast<int>(syscall(__NR_close, fd));
}
static inline int raw_memfd_create(const char* name, unsigned int flags) {
    return static_cast<int>(syscall(__NR_memfd_create, name, flags));
}
static inline ssize_t raw_readlinkat(const char* path, char* buf, size_t size) {
    return syscall(__NR_readlinkat, AT_FDCWD, path, buf, size);
}
static inline int raw_fstatat(int dirfd, const char* path, struct stat* sb, int flags) {
#if defined(__LP64__)
    return static_cast<int>(syscall(__NR_newfstatat, dirfd, path, sb, flags));
#else
    return static_cast<int>(syscall(__NR_fstatat64, dirfd, path, sb, flags));
#endif
}
static inline int raw_statx(int dirfd, const char* path, int flags, unsigned mask, struct statx* sx) {
    return static_cast<int>(syscall(__NR_statx, dirfd, path, flags, mask, sx));
}
static inline int raw_statfs(const char* path, struct statfs* sf) {
#if defined(__LP64__)
    return static_cast<int>(syscall(__NR_statfs, path, sf));
#else
    return static_cast<int>(syscall(__NR_statfs64, path, sizeof(*sf), sf));
#endif
}

// --- Tracked memfd bitmap ---
static inline bool is_trackable_fd(int fd) { return fd >= 0 && fd < HIDE_TRACKED_FD_LIMIT; }

static bool is_tracked_fd(int fd) {
    if (!is_trackable_fd(fd)) return false;
    uint64_t bit = 1ULL << (fd % HIDE_TRACKED_FD_WORD_BITS);
    uint64_t word = __atomic_load_n(
        &g_substituted_fd_bits[fd / HIDE_TRACKED_FD_WORD_BITS], __ATOMIC_ACQUIRE);
    return (word & bit) != 0;
}

static void register_fd(int fd) {
    if (!is_trackable_fd(fd)) return;
    uint64_t bit = 1ULL << (fd % HIDE_TRACKED_FD_WORD_BITS);
    __atomic_fetch_or(
        &g_substituted_fd_bits[fd / HIDE_TRACKED_FD_WORD_BITS], bit, __ATOMIC_RELEASE);
}

void aurora_env_hide_unregister_fd(int fd) {
    if (!is_trackable_fd(fd)) return;
    uint64_t bit = 1ULL << (fd % HIDE_TRACKED_FD_WORD_BITS);
    uint64_t* word = &g_substituted_fd_bits[fd / HIDE_TRACKED_FD_WORD_BITS];
    if ((__atomic_load_n(word, __ATOMIC_ACQUIRE) & bit) == 0) return;
    __atomic_fetch_and(word, ~bit, __ATOMIC_RELEASE);
}

void aurora_env_hide_transfer_fd(int old_fd, int new_fd) {
    if (new_fd < 0 || old_fd == new_fd) return;
    if (is_tracked_fd(old_fd)) register_fd(new_fd);
    else aurora_env_hide_unregister_fd(new_fd);
}

// --- Zygote / system safety guard (VoltageOS 169d8273 Android 17 fix) ---
static bool is_safe_app_context() {
    if ((getuid() % AID_USER_OFFSET) < AID_APP_START) return false;
    int fd = raw_openat("/proc/self/cmdline", O_RDONLY);
    if (fd < 0) return false;
    char name[128];
    ssize_t n = raw_read(fd, name, sizeof(name) - 1);
    raw_close(fd);
    if (n <= 0) return false;
    name[n] = '\0';
    if (strcmp(name, "<pre-initialized>") == 0) return false;
    if (strcmp(name, "zygote") == 0 || strcmp(name, "zygote64") == 0 ||
        strcmp(name, "zygote_next") == 0 || strcmp(name, "usap32") == 0 ||
        strcmp(name, "usap64") == 0) {
        return false;
    }
    size_t len = strlen(name);
    if (len >= 14 && strcmp(name + len - 14, "_zygote_native") == 0) return false;
    if (len >= 7 && strcmp(name + len - 7, "_zygote") == 0) return false;
    return true;
}

static bool resolve_fd_path(int fd, char* buf, size_t size) {
    char proc_fd[64];
    snprintf(proc_fd, sizeof(proc_fd), "/proc/self/fd/%d", fd);
    ssize_t n = raw_readlinkat(proc_fd, buf, size - 1);
    if (n <= 0 || static_cast<size_t>(n) >= size) return false;
    buf[n] = '\0';
    return true;
}

static const char* path_basename(const char* path) {
    const char* s = strrchr(path, '/');
    return s ? s + 1 : path;
}

static bool name_has_rom_keyword(const char* s) {
    for (const PrefixEntry* kw = kRomKeywords; kw->str; ++kw) {
        if (strstr(s, kw->str) != nullptr) return true;
    }
    return false;
}

static bool basename_is_rom_artifact(const char* name) {
    for (const PrefixEntry* p = kRomArtifactPrefixes; p->str; ++p) {
        if (strncmp(name, p->str, p->len) == 0) return true;
    }
    return false;
}

static bool dir_matches_list(const char* dir_path, const PrefixEntry* list) {
    for (const PrefixEntry* d = list; d->str; ++d) {
        if (strcmp(dir_path, d->str) == 0) return true;
    }
    return false;
}

// --- Blocking (faccessat / stat / open) ---
bool aurora_env_hide_should_block(const char* path) {
    if (!has_flag(AURORA_HIDE_FACCESSAT_ENOENT) || !path) return false;
    if (!is_safe_app_context()) return false;
    for (const char* const* bp = kBlockedExactPaths; *bp; ++bp) {
        size_t blen = strlen(*bp);
        if (strncmp(path, *bp, blen) == 0 && (path[blen] == '\0' || path[blen] == '/')) {
            return true;
        }
    }
    return false;
}

bool aurora_env_hide_should_block_at(int dirfd, const char* path) {
    if (!has_flag(AURORA_HIDE_FACCESSAT_ENOENT) || !path) return false;
    if (path[0] == '/') return aurora_env_hide_should_block(path);
    if (dirfd == AT_FDCWD) return aurora_env_hide_should_block(path);
    char dir_path[256];
    if (!resolve_fd_path(dirfd, dir_path, sizeof(dir_path))) return false;
    char full[512];
    int n = snprintf(full, sizeof(full), "%s/%s", dir_path, path);
    if (n <= 0 || static_cast<size_t>(n) >= sizeof(full)) return false;
    return aurora_env_hide_should_block(full);
}

// Hide ROM-named RROs & config files from directory listings only (never block openat).
bool aurora_env_hide_should_filter_dirent(int dirfd, const char* name) {
    if (!has_flag(AURORA_HIDE_RRO_MAPS) || !name) return false;
    if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) return false;
    if (!basename_is_rom_artifact(name) && !name_has_rom_keyword(name)) return false;
    if (!is_safe_app_context()) return false;

    int saved_errno = errno;
    char dir_path[384];
    bool hide = false;
    if (resolve_fd_path(dirfd, dir_path, sizeof(dir_path))) {
        if (dir_matches_list(dir_path, kOverlayDirs) || dir_matches_list(dir_path, kConfigDirs)) {
            hide = true;
        }
    }
    errno = saved_errno;
    return hide;
}

// --- Memfd creation & readlink restoration ---
static int create_encoded_memfd(const char* path, int open_flags) {
    char canonical[240];
    const char* record = path;
    if (strncmp(path, "/proc/", 6) == 0) {
        int pfd = raw_openat(path, O_PATH | O_CLOEXEC);
        if (pfd >= 0) {
            if (resolve_fd_path(pfd, canonical, sizeof(canonical))) {
                record = canonical;
            }
            raw_close(pfd);
        }
    }
    char memfd_name[250];
    snprintf(memfd_name, sizeof(memfd_name), HIDE_MEMFD_NAME_PREFIX "%s", record);
    unsigned int mflags = (open_flags & O_CLOEXEC) ? MFD_CLOEXEC : 0;
    int fd = raw_memfd_create(memfd_name, mflags);
    if (fd >= 0) register_fd(fd);
    return fd;
}

static bool decode_encoded_memfd_link(const char* link, char* out, size_t out_size) {
    if (!link || !out || out_size == 0) return false;
    if (strncmp(link, HIDE_MEMFD_LINK_PREFIX, HIDE_MEMFD_LINK_PREFIX_LEN) != 0) return false;
    const char* real_path = link + HIDE_MEMFD_LINK_PREFIX_LEN;
    size_t real_len = strlen(real_path);
    const char* del = strstr(real_path, " (deleted)");
    if (del) real_len = static_cast<size_t>(del - real_path);
    if (real_len == 0 || real_len >= out_size) return false;
    memcpy(out, real_path, real_len);
    out[real_len] = '\0';
    return true;
}

ssize_t aurora_env_hide_readlink_post(char* buf, size_t size, ssize_t ret) {
    if (ret <= 0 || aurora_env_hide_get_mask() == AURORA_HIDE_NONE) return ret;
    if (ret > static_cast<ssize_t>(HIDE_MEMFD_LINK_PREFIX_LEN) &&
        strncmp(buf, HIDE_MEMFD_LINK_PREFIX, HIDE_MEMFD_LINK_PREFIX_LEN) == 0) {
        char temp[512];
        size_t clen = static_cast<size_t>(ret) < sizeof(temp) - 1 ? static_cast<size_t>(ret) : sizeof(temp) - 1;
        memcpy(temp, buf, clen);
        temp[clen] = '\0';
        char real_path[512];
        if (decode_encoded_memfd_link(temp, real_path, sizeof(real_path))) {
            size_t rlen = strlen(real_path);
            size_t copy = rlen < size ? rlen : size;
            memcpy(buf, real_path, copy);
            return static_cast<ssize_t>(copy);
        }
    }
    return ret;
}

static char* read_file_raw(const char* path, size_t* out_size) {
    int fd = raw_openat(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return nullptr;
    size_t cap = 65536;
    size_t len = 0;
    char* buf = static_cast<char*>(malloc(cap));
    if (!buf) { raw_close(fd); return nullptr; }
    for (;;) {
        if (len + 4096 >= cap) {
            if (cap >= 4 * 1024 * 1024) break;
            cap *= 2;
            char* nb = static_cast<char*>(realloc(buf, cap));
            if (!nb) { free(buf); raw_close(fd); return nullptr; }
            buf = nb;
        }
        ssize_t n = raw_read(fd, buf + len, cap - len - 1);
        if (n <= 0) break;
        len += static_cast<size_t>(n);
    }
    raw_close(fd);
    buf[len] = '\0';
    *out_size = len;
    return buf;
}

static void replace_cmdline_literal(char* content, size_t len, const char* needle, const char* repl) {
    size_t nlen = strlen(needle);
    if (nlen == 0 || nlen != strlen(repl)) return;
    char* end = content + strnlen(content, len);
    for (char* p = content; p < end;) {
        char* hit = strstr(p, needle);
        if (!hit || hit >= end) break;
        memcpy(hit, repl, nlen);
        p = hit + nlen;
    }
}

static int filter_lines_to_memfd(const char* path, int flags, bool (*drop)(const char*)) {
    size_t fsize = 0;
    char* content = read_file_raw(path, &fsize);
    if (!content) return -1;
    int mfd = create_encoded_memfd(path, flags);
    if (mfd < 0) { free(content); return -1; }
    char* pos = content;
    while (*pos) {
        char* eol = strchr(pos, '\n');
        size_t llen = eol ? static_cast<size_t>(eol - pos + 1) : strlen(pos);
        char saved = pos[llen];
        pos[llen] = '\0';
        if (!drop(pos)) raw_write(mfd, pos, llen);
        pos[llen] = saved;
        pos += llen;
    }
    free(content);
    raw_lseek(mfd, 0, SEEK_SET);
    return mfd;
}

static bool drop_rom_keyword_line(const char* line) { return name_has_rom_keyword(line); }

static bool drop_mount_line(const char* line) {
    for (const char* const* kw = kMountFilterKeywords; *kw; ++kw) {
        if (strstr(line, *kw) != nullptr) return true;
    }
    return false;
}

static bool drop_filesystems_line(const char* line) { return strstr(line, "overlay") != nullptr; }

static bool is_selinux_or_vintf_path(const char* path) {
    if (strstr(path, "/selinux/")) {
        const char* base = path_basename(path);
        return strstr(base, "_contexts") != nullptr || strstr(base, "sepolicy.cil") != nullptr;
    }
    if (strstr(path, "/etc/vintf/") && strstr(path, ".xml")) return true;
    return false;
}

int aurora_env_hide_filter_open(const char* path, int flags) {
    if (aurora_env_hide_get_mask() == AURORA_HIDE_NONE || !path) return -1;
    if ((flags & O_ACCMODE) != O_RDONLY) return -1;
    if (!is_safe_app_context()) return -1;

    int saved_errno = errno;
    int result = -1;

    // 1. /proc/cmdline
    if (has_flag(AURORA_HIDE_CMDLINE) && strcmp(path, "/proc/cmdline") == 0) {
        size_t fsize = 0;
        char* content = read_file_raw(path, &fsize);
        if (content) {
            replace_cmdline_literal(content, fsize, "androidboot.verifiedbootstate=orange", "androidboot.verifiedbootstate=green ");
            replace_cmdline_literal(content, fsize, "androidboot.verifiedbootstate=yellow", "androidboot.verifiedbootstate=green ");
            replace_cmdline_literal(content, fsize, "androidboot.flash.locked=0", "androidboot.flash.locked=1");
            replace_cmdline_literal(content, fsize, "androidboot.vbmeta.device_state=unlocked", "androidboot.vbmeta.device_state=locked  ");
            int mfd = create_encoded_memfd(path, flags);
            if (mfd >= 0) {
                raw_write(mfd, content, strnlen(content, fsize));
                raw_lseek(mfd, 0, SEEK_SET);
                result = mfd;
            }
            free(content);
        }
    }
    // 2. SELinux contexts / CIL & VINTF
    else if (has_flag(AURORA_HIDE_SELINUX_VINTF) && is_selinux_or_vintf_path(path)) {
        result = filter_lines_to_memfd(path, flags, drop_rom_keyword_line);
    }
    // 3. /proc/*/maps & smaps
    else if (has_flag(AURORA_HIDE_RRO_MAPS) && strncmp(path, "/proc/", 6) == 0) {
        const char* base = path_basename(path);
        if (strcmp(base, "maps") == 0 || strcmp(base, "smaps") == 0) {
            result = filter_lines_to_memfd(path, flags, drop_rom_keyword_line);
        }
    }
    // 4. Optional mounts / mountinfo / filesystems (OFF by default)
    if (result < 0 && has_flag(AURORA_HIDE_MOUNTS_STATFS) && strncmp(path, "/proc/", 6) == 0) {
        const char* base = path_basename(path);
        if (strcmp(base, "mounts") == 0 || strcmp(base, "mountinfo") == 0) {
            // Respect O_NOFOLLOW on symlink /proc/mounts
            if ((flags & O_NOFOLLOW) && strcmp(path, "/proc/mounts") == 0) {
                errno = saved_errno;
                return -1;
            }
            result = filter_lines_to_memfd(path, flags, drop_mount_line);
        } else if (strcmp(path, "/proc/filesystems") == 0) {
            result = filter_lines_to_memfd(path, flags, drop_filesystems_line);
        }
    }

    errno = saved_errno;
    return result;
}

// --- stat / statx / statfs spoofing ---
void aurora_env_hide_spoof_stat(const char* path, struct stat* sb) {
    (void)path;
    (void)sb;
    // Intentionally does NOT fake /data/local/tmp inode (VoltageOS 86788697) or hardcoded dm minor.
}

void aurora_env_hide_spoof_statx(const char* path, struct statx* sx) {
    (void)path;
    (void)sx;
}

void aurora_env_hide_spoof_statfs(const char* path, struct statfs* sf) {
    if (!has_flag(AURORA_HIDE_MOUNTS_STATFS) || !path || !sf) return;
    if (sf->f_type == static_cast<decltype(sf->f_type)>(OVERLAYFS_SUPER_MAGIC)) {
        sf->f_type = static_cast<decltype(sf->f_type)>(EROFS_SUPER_MAGIC_V1);
    }
}

void aurora_env_hide_spoof_fd_stat(int fd, struct stat* sb) {
    if (fd < 0 || !sb || !is_tracked_fd(fd)) return;
    int saved_errno = errno;
    char fd_path[512], real_path[512];
    if (resolve_fd_path(fd, fd_path, sizeof(fd_path)) &&
        decode_encoded_memfd_link(fd_path, real_path, sizeof(real_path))) {
        struct stat real_sb;
        if (raw_fstatat(AT_FDCWD, real_path, &real_sb, 0) == 0) *sb = real_sb;
    }
    errno = saved_errno;
}

void aurora_env_hide_spoof_fd_statx(int fd, unsigned mask, struct statx* sx) {
    if (fd < 0 || !sx || !is_tracked_fd(fd)) return;
    int saved_errno = errno;
    char fd_path[512], real_path[512];
    if (resolve_fd_path(fd, fd_path, sizeof(fd_path)) &&
        decode_encoded_memfd_link(fd_path, real_path, sizeof(real_path))) {
        struct statx real_sx;
        if (raw_statx(AT_FDCWD, real_path, 0, mask, &real_sx) == 0) *sx = real_sx;
    }
    errno = saved_errno;
}

void aurora_env_hide_spoof_fd_statfs(int fd, struct statfs* sf) {
    if (fd < 0 || !sf) return;
    int saved_errno = errno;
    if (is_tracked_fd(fd)) {
        char fd_path[512], real_path[512];
        if (resolve_fd_path(fd, fd_path, sizeof(fd_path)) &&
            decode_encoded_memfd_link(fd_path, real_path, sizeof(real_path))) {
            struct statfs real_sf;
            if (raw_statfs(real_path, &real_sf) == 0) *sf = real_sf;
        }
    }
    if (has_flag(AURORA_HIDE_MOUNTS_STATFS) &&
        sf->f_type == static_cast<decltype(sf->f_type)>(OVERLAYFS_SUPER_MAGIC)) {
        sf->f_type = static_cast<decltype(sf->f_type)>(EROFS_SUPER_MAGIC_V1);
    }
    errno = saved_errno;
}

// --- Native system property spoofing ---
bool aurora_env_hide_should_spoof_prop(const char* name, char* value) {
    if (!has_flag(AURORA_HIDE_PROPS) || !name || !value) return false;
    for (const PrefixEntry* p = kSpoofedEmptyPropPrefixes; p->str; ++p) {
        if (strncmp(name, p->str, p->len) == 0) {
            value[0] = '\0';
            return true;
        }
    }
    return false;
}
