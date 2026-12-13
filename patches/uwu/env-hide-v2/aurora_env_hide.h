/*
 * Copyright (C) 2025-2026 AxionOS
 * Copyright (C) 2026 VoltageOS
 * Copyright (C) 2026 AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 *
 * Per-process Zygote-authorized bitmask for bionic custom ROM environment hiding.
 * Default mask is 0 (100% passthrough — zero hooks for games such as Honor of Kings).
 */
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <sys/types.h>
#include <sys/cdefs.h>
#include <sys/stat.h>

struct statfs;
struct statx;

// Feature bitmask passed from system_server -> Zygote -> bionic before app code loads.
#define AURORA_HIDE_NONE             (0u)
#define AURORA_HIDE_CMDLINE          (1u << 0)  // Align /proc/cmdline boot/lock state
#define AURORA_HIDE_SELINUX_VINTF    (1u << 1)  // Filter *_contexts, *sepolicy.cil, VINTF XML
#define AURORA_HIDE_RRO_MAPS         (1u << 2)  // Hide ROM-named RROs in readdir & /proc/self/maps
#define AURORA_HIDE_FACCESSAT_ENOENT (1u << 3)  // Uniform ENOENT on blocked paths (no EACCES leak)
#define AURORA_HIDE_PROPS            (1u << 4)  // Hide/empty ROM-specific native system properties
#define AURORA_HIDE_MOUNTS_STATFS    (1u << 5)  // Filter mounts/mountinfo/filesystems & OverlayFS magic (OFF by default)

#define AURORA_HIDE_DEFAULT_SAFE_MASK \
    (AURORA_HIDE_CMDLINE | AURORA_HIDE_SELINUX_VINTF | AURORA_HIDE_RRO_MAPS | \
     AURORA_HIDE_FACCESSAT_ENOENT | AURORA_HIDE_PROPS)

__BEGIN_DECLS

void aurora_env_hide_set_mask(uint32_t mask);
uint32_t aurora_env_hide_get_mask(void);

bool aurora_env_hide_should_block(const char* path);
bool aurora_env_hide_should_block_at(int dirfd, const char* path);
bool aurora_env_hide_should_filter_dirent(int dirfd, const char* name);

int aurora_env_hide_filter_open(const char* path, int flags);
ssize_t aurora_env_hide_readlink_post(char* buf, size_t size, ssize_t ret);

void aurora_env_hide_spoof_stat(const char* path, struct stat* sb);
void aurora_env_hide_spoof_statx(const char* path, struct statx* sx);
void aurora_env_hide_spoof_statfs(const char* path, struct statfs* sf);
void aurora_env_hide_spoof_fd_stat(int fd, struct stat* sb);
void aurora_env_hide_spoof_fd_statx(int fd, unsigned mask, struct statx* sx);
void aurora_env_hide_spoof_fd_statfs(int fd, struct statfs* sf);
void aurora_env_hide_unregister_fd(int fd);
void aurora_env_hide_transfer_fd(int old_fd, int new_fd);

bool aurora_env_hide_should_spoof_prop(const char* name, char* value);

__END_DECLS
