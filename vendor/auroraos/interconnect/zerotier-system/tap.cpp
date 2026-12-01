// SPDX-License-Identifier: Apache-2.0
#include "tap.h"

#include <errno.h>
#include <fcntl.h>
#include <linux/if.h>
#include <linux/if_tun.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/uio.h>
#include <unistd.h>
#include <utility>

namespace aurora::zerotier {
namespace {

constexpr size_t kAddressSize = 6;

uint64_t DecodeMac(const uint8_t* address) {
    uint64_t mac = 0;
    for (size_t index = 0; index < kAddressSize; index++) {
        mac = (mac << 8) | address[index];
    }
    return mac;
}

void EncodeMac(uint64_t mac, uint8_t* address) {
    for (size_t index = kAddressSize; index > 0; index--) {
        address[index - 1] = static_cast<uint8_t>(mac);
        mac >>= 8;
    }
}

}  // namespace

int Tap::Open(const char* interface_name) {
    if (fd_.ok()) return EALREADY;
    const size_t length = strlen(interface_name);
    if (length == 0 || length >= IFNAMSIZ || strchr(interface_name, '%') != nullptr) return EINVAL;

    android::base::unique_fd candidate(
            open("/dev/tun", O_RDWR | O_NONBLOCK | O_CLOEXEC | O_NOFOLLOW));
    if (!candidate.ok()) return errno;
    ifreq request{};
    memcpy(request.ifr_name, interface_name, length);
    request.ifr_flags = static_cast<short>(IFF_TAP | IFF_NO_PI | IFF_TUN_EXCL);
    if (ioctl(candidate.get(), TUNSETIFF, &request) < 0) return errno;
    fd_ = std::move(candidate);
    return 0;
}

int Tap::Read(FrameBuffer* buffer, EthernetFrame* frame) {
    ssize_t size;
    do {
        size = read(fd_.get(), buffer->data(), buffer->size());
    } while (size < 0 && errno == EINTR);
    if (size < 0) return errno;
    if (size < static_cast<ssize_t>(kHeaderSize)) return EBADMSG;
    const uint8_t* packet = buffer->data();
    *frame = EthernetFrame{
            DecodeMac(packet),
            DecodeMac(packet + kAddressSize),
            static_cast<uint16_t>((packet[12] << 8) | packet[13]),
            packet + kHeaderSize,
            static_cast<size_t>(size) - kHeaderSize,
    };
    return 0;
}

int Tap::Write(const EthernetFrame& frame) {
    if (frame.payload_size > kMaximumPayload ||
        (frame.payload == nullptr && frame.payload_size != 0)) return EINVAL;
    std::array<uint8_t, kHeaderSize> header{};
    EncodeMac(frame.destination, header.data());
    EncodeMac(frame.source, header.data() + kAddressSize);
    header[12] = static_cast<uint8_t>(frame.ether_type >> 8);
    header[13] = static_cast<uint8_t>(frame.ether_type);
    const iovec segments[] = {
            {header.data(), header.size()},
            {const_cast<uint8_t*>(frame.payload), frame.payload_size},
    };
    ssize_t size;
    do {
        size = writev(fd_.get(), segments, 2);
    } while (size < 0 && errno == EINTR);
    if (size < 0) return errno;
    return static_cast<size_t>(size) == header.size() + frame.payload_size ? 0 : EIO;
}

}  // namespace aurora::zerotier
