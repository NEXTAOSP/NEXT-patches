// SPDX-License-Identifier: Apache-2.0
#include "store.h"

#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <sys/stat.h>
#include <unistd.h>

namespace aurora::zerotier {
namespace {

constexpr char kRecord[] = "identity.sealed";
constexpr char kTemporary[] = "identity.pending";
constexpr size_t kV1Minimum = 4 + 16 + 12 + 16 + 270 + 16;
constexpr size_t kV1Maximum = kV1Minimum + 64;
constexpr size_t kV2Minimum = 4 + 16 + 12 + 16 + 1;
constexpr size_t kV2Maximum = 256 * 1024;

bool ValidHeader(const std::vector<uint8_t>& record) {
    if (record.size() == kV1Minimum || record.size() == kV1Maximum) {
        return record[0] == 'A' && record[1] == 'Z' && record[2] == 'T' &&
               record[3] == 1;
    }
    return record.size() >= kV2Minimum && record.size() <= kV2Maximum &&
           record[0] == 'A' && record[1] == 'I' && record[2] == 'N' &&
           record[3] == 2;
}

int Remove(int directory_fd, const char* path) {
    return unlinkat(directory_fd, path, 0) == 0 || errno == ENOENT ? 0 : errno;
}

}  // namespace

int ReadRetention(int directory_fd, std::vector<uint8_t>* record) {
    record->clear();
    const int fd = openat(directory_fd, kRecord, O_RDONLY | O_CLOEXEC | O_NOFOLLOW | O_NONBLOCK);
    if (fd < 0) return errno;
    struct stat info {};
    int result = 0;
    if (fstat(fd, &info) != 0) {
        result = errno;
    } else if (!S_ISREG(info.st_mode) || info.st_nlink != 1 || info.st_uid != geteuid() ||
               (info.st_mode & 0077) != 0 ||
               info.st_size < static_cast<off_t>(kV2Minimum) ||
               info.st_size > static_cast<off_t>(kV2Maximum)) {
        result = EINVAL;
    } else {
        std::vector<uint8_t> buffer(info.st_size);
        size_t offset = 0;
        while (offset < buffer.size()) {
            const ssize_t count = read(fd, buffer.data() + offset, buffer.size() - offset);
            if (count < 0 && errno == EINTR) continue;
            if (count <= 0) {
                result = count == 0 ? EIO : errno;
                break;
            }
            offset += count;
        }
        if (result == 0 && !ValidHeader(buffer)) result = EINVAL;
        if (result == 0) record->swap(buffer);
    }
    close(fd);
    return result;
}

int WriteRetention(int directory_fd, const std::vector<uint8_t>& record) {
    if (!ValidHeader(record)) return EINVAL;
    const int removed = Remove(directory_fd, kTemporary);
    if (removed != 0) return removed;
    const int fd = openat(directory_fd, kTemporary,
                          O_WRONLY | O_CREAT | O_EXCL | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (fd < 0) return errno;
    size_t offset = 0;
    int result = 0;
    while (offset < record.size()) {
        const ssize_t count = write(fd, record.data() + offset, record.size() - offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) {
            result = count == 0 ? EIO : errno;
            break;
        }
        offset += count;
    }
    if (result == 0 && fsync(fd) != 0) result = errno;
    if (close(fd) != 0 && result == 0) result = errno;
    if (result == 0 && renameat(directory_fd, kTemporary, directory_fd, kRecord) != 0) {
        result = errno;
    }
    if (result != 0) {
        Remove(directory_fd, kTemporary);
        return result;
    }
    return fsync(directory_fd) == 0 ? 0 : errno;
}

int DeleteRetention(int directory_fd) {
    const int temporary = Remove(directory_fd, kTemporary);
    const int record = Remove(directory_fd, kRecord);
    const int sync = fsync(directory_fd) == 0 ? 0 : errno;
    if (temporary != 0) return temporary;
    return record != 0 ? record : sync;
}

}  // namespace aurora::zerotier
