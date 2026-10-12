/*
 * PlasmaOS: no-op stub for Voltage/Axion custom_rom_hide.
 * Environment hide disabled — apps see real mounts/props/paths.
 * MARKER: PlasmaOS: custom_rom_hide stub
 */
#include "custom_rom_hide.h"

#include <stddef.h>

bool custom_rom_hide_is_app_process() { return false; }

bool custom_rom_hide_should_block(const char*) { return false; }
bool custom_rom_hide_should_block_at(int, const char*) { return false; }
bool custom_rom_hide_should_filter_dirent(int, const char*) { return false; }

void custom_rom_hide_spoof_stat(const char*, struct stat*) {}
void custom_rom_hide_spoof_statx(const char*, struct statx*) {}
void custom_rom_hide_spoof_fd_stat(int, struct stat*) {}
void custom_rom_hide_spoof_fd_statx(int, unsigned, struct statx*) {}
void custom_rom_hide_spoof_fd_statfs(int, struct statfs*) {}
void custom_rom_hide_unregister_fd(int) {}
void custom_rom_hide_transfer_fd(int, int) {}

int custom_rom_hide_filter_vintf(const char*) { return -1; }
int custom_rom_hide_filter_proc(const char*) { return -1; }
int custom_rom_hide_filter_sepolicy(const char*) { return -1; }

bool custom_rom_hide_should_spoof_prop(const char*, char*) { return false; }
bool custom_rom_hide_should_hide_prop(const char*) { return false; }
const char* custom_rom_hide_get_prop_override(const char*) { return nullptr; }

ssize_t custom_rom_hide_readlink_post(char*, size_t, ssize_t ret) { return ret; }
