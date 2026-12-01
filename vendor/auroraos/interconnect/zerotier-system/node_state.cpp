// SPDX-License-Identifier: Apache-2.0
#include "node_state.h"

#include <android-base/unique_fd.h>
#include <errno.h>
#include <inttypes.h>
#include <fcntl.h>
#include <stdio.h>
#include <sys/stat.h>
#include <unistd.h>

namespace aurora::zerotier {
namespace {

constexpr size_t kMaxStateBytes = 128 * 1024;
constexpr size_t kMaxIdentityBytes = 272;
constexpr char kPending[] = ".state.pending";
constexpr char kActiveIdentity[] = "identity.secret";
constexpr char kStagedIdentity[] = ".identity.restore";

size_t SizeLimit(ZT_StateObjectType type) {
    return type == ZT_STATE_OBJECT_IDENTITY_PUBLIC || type == ZT_STATE_OBJECT_IDENTITY_SECRET
            ? kMaxIdentityBytes : kMaxStateBytes;
}

}  // namespace

std::string NodeState::Filename(ZT_StateObjectType type, const uint64_t* id) const {
    switch (type) {
        case ZT_STATE_OBJECT_IDENTITY_PUBLIC: return "identity.public";
        case ZT_STATE_OBJECT_IDENTITY_SECRET: return staged_ ? kStagedIdentity : kActiveIdentity;
        case ZT_STATE_OBJECT_PLANET: return "planet";
        case ZT_STATE_OBJECT_NETWORK_CONFIG: {
            if (id == nullptr || id[0] != network_) return {};
            char name[32];
            snprintf(name, sizeof(name), "%016" PRIx64 ".conf", network_);
            return name;
        }
        default: return {};
    }
}

int NodeState::CommitIdentity() {
    if (!staged_) return EINVAL;
    if (renameat(directory_, kStagedIdentity, directory_, kActiveIdentity) != 0) return errno;
    staged_ = false;
    return fsync(directory_) == 0 ? 0 : errno;
}

int NodeState::DiscardStagedIdentity() const {
    if (unlinkat(directory_, kStagedIdentity, 0) != 0) return errno == ENOENT ? 0 : errno;
    return fsync(directory_) == 0 ? 0 : errno;
}

int NodeState::Read(ZT_StateObjectType type, const uint64_t* id, void* data,
                    unsigned int capacity) const {
    const std::string name = Filename(type, id);
    if (name.empty() || data == nullptr) return -1;
    android::base::unique_fd file(
            openat(directory_, name.c_str(), O_RDONLY | O_CLOEXEC | O_NOFOLLOW | O_NONBLOCK));
    struct stat info{};
    if (!file.ok() || fstat(file.get(), &info) != 0 || !S_ISREG(info.st_mode) ||
        info.st_nlink != 1 || info.st_uid != geteuid() || (info.st_mode & 0077) != 0 ||
        info.st_size <= 0 || static_cast<uint64_t>(info.st_size) > capacity ||
        static_cast<uint64_t>(info.st_size) > SizeLimit(type)) return -1;

    const size_t length = info.st_size;
    auto* output = static_cast<uint8_t*>(data);
    size_t offset = 0;
    while (offset < length) {
        const ssize_t count = read(file.get(), output + offset, length - offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) return -1;
        offset += count;
    }
    return static_cast<int>(length);
}

int NodeState::Store(ZT_StateObjectType type, const uint64_t* id, const void* data, int length) const {
    const std::string name = Filename(type, id);
    if (name.empty()) return 0;
    if (length == -1) {
        if (unlinkat(directory_, name.c_str(), 0) != 0 && errno != ENOENT) return errno;
        return fsync(directory_) == 0 ? 0 : errno;
    }
    if (length <= 0 || static_cast<size_t>(length) > SizeLimit(type) || data == nullptr) {
        return EINVAL;
    }
    if (unlinkat(directory_, kPending, 0) != 0 && errno != ENOENT) return errno;
    android::base::unique_fd file(openat(directory_, kPending,
            O_WRONLY | O_CREAT | O_EXCL | O_CLOEXEC | O_NOFOLLOW, 0600));
    if (!file.ok()) return errno;

    const auto* bytes = static_cast<const uint8_t*>(data);
    size_t offset = 0;
    int error = 0;
    while (offset < static_cast<size_t>(length)) {
        const ssize_t count = write(file.get(), bytes + offset, length - offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) {
            error = count == 0 ? EIO : errno;
            break;
        }
        offset += count;
    }
    if (error == 0 && fsync(file.get()) != 0) error = errno;
    if (error == 0 && renameat(directory_, kPending, directory_, name.c_str()) != 0) error = errno;
    if (error != 0) {
        unlinkat(directory_, kPending, 0);
        return error;
    }
    return fsync(directory_) == 0 ? 0 : errno;
}

}  // namespace aurora::zerotier
