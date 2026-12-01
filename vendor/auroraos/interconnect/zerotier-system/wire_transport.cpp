// SPDX-License-Identifier: Apache-2.0
#include "wire_transport.h"

#include <errno.h>
#include <netinet/in.h>

#include <utility>

namespace aurora::zerotier {
namespace {

int BindIpv4(int fd, uint16_t port) {
    sockaddr_in address{};
    address.sin_family = AF_INET;
    address.sin_port = htons(port);
    return bind(fd, reinterpret_cast<const sockaddr*>(&address), sizeof(address));
}

int BindIpv6(int fd, uint16_t port) {
    const int enabled = 1;
    if (setsockopt(fd, IPPROTO_IPV6, IPV6_V6ONLY, &enabled, sizeof(enabled)) != 0) return -1;
    sockaddr_in6 address{};
    address.sin6_family = AF_INET6;
    address.sin6_port = htons(port);
    return bind(fd, reinterpret_cast<const sockaddr*>(&address), sizeof(address));
}

}  // namespace

int WireTransport::Open(uint16_t port) {
    if (ipv4_.ok() || ipv6_.ok()) return EALREADY;
    if (port == 0) return EINVAL;
    constexpr int flags = SOCK_DGRAM | SOCK_NONBLOCK | SOCK_CLOEXEC;
    android::base::unique_fd ipv4(socket(AF_INET, flags, IPPROTO_UDP));
    int ipv4_error = ipv4.ok() ? 0 : errno;
    if (ipv4.ok() && BindIpv4(ipv4.get(), port) != 0) {
        ipv4_error = errno;
        ipv4.reset();
    }
    android::base::unique_fd ipv6(socket(AF_INET6, flags, IPPROTO_UDP));
    const int ipv6_error = ipv6.ok() ? 0 : errno;
    if (ipv6.ok() && BindIpv6(ipv6.get(), port) != 0) return errno;

    if (ipv4_error != 0 && ipv4_error != EAFNOSUPPORT && ipv4_error != EPROTONOSUPPORT) {
        return ipv4_error;
    }
    if (ipv6_error != 0 && ipv6_error != EAFNOSUPPORT && ipv6_error != EPROTONOSUPPORT) {
        return ipv6_error;
    }
    if (!ipv4.ok() && !ipv6.ok()) return EAFNOSUPPORT;
    ipv4_ = std::move(ipv4);
    ipv6_ = std::move(ipv6);
    return 0;
}

int WireTransport::Send(int64_t local_socket, const sockaddr_storage* remote,
                        const void* packet, unsigned int length) const {
    if (remote == nullptr || packet == nullptr || length == 0 || length > 65507) return EINVAL;
    int fd;
    socklen_t address_size;
    switch (remote->ss_family) {
        case AF_INET:
            fd = ipv4_.get();
            address_size = sizeof(sockaddr_in);
            break;
        case AF_INET6:
            fd = ipv6_.get();
            address_size = sizeof(sockaddr_in6);
            break;
        default:
            return EAFNOSUPPORT;
    }
    if (fd < 0) return EAFNOSUPPORT;
    if (local_socket != -1 && local_socket != fd) return EINVAL;
    ssize_t written;
    do {
        written = sendto(fd, packet, length, MSG_DONTWAIT,
                         reinterpret_cast<const sockaddr*>(remote), address_size);
    } while (written < 0 && errno == EINTR);
    if (written < 0) return errno;
    return static_cast<size_t>(written) == length ? 0 : EIO;
}

}  // namespace aurora::zerotier
