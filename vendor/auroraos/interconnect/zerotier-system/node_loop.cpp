// SPDX-License-Identifier: Apache-2.0
#include "node_loop.h"

#include <errno.h>
#include <poll.h>
#include <sys/socket.h>

#include <algorithm>
#include <array>
#include <chrono>

namespace aurora::zerotier {
namespace {

int64_t NowMillis() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
                   std::chrono::system_clock::now().time_since_epoch())
            .count();
}

int ReadWirePacket(ZT_Node* node, int socket, volatile int64_t* deadline) {
    std::array<uint8_t, 65536> packet;
    sockaddr_storage remote{};
    socklen_t remote_size = sizeof(remote);
    const ssize_t size = recvfrom(socket, packet.data(), packet.size(), MSG_DONTWAIT,
                                  reinterpret_cast<sockaddr*>(&remote), &remote_size);
    if (size < 0) return errno;
    if (size == 0 || (remote.ss_family != AF_INET && remote.ss_family != AF_INET6)) return 0;
    const auto result = ZT_Node_processWirePacket(node, nullptr, NowMillis(), socket, &remote,
                                                  packet.data(), size, deadline);
    return ZT_ResultCode_isFatal(result) ? EIO : 0;
}

bool Retryable(int error) {
    return error == 0 || error == EAGAIN || error == EINTR || error == EBADMSG;
}

}  // namespace

int RunNodeLoop(ZT_Node* node, TapPort* port, int ipv4_fd, int ipv6_fd, int stop_fd,
                const std::function<int()>& reconcile_port) {
    if (node == nullptr || stop_fd < 0 || (ipv4_fd < 0 && ipv6_fd < 0)) return EINVAL;
    volatile int64_t deadline = 0;
    for (;;) {
        const int64_t now = NowMillis();
        const int64_t next = deadline;
        const int timeout = static_cast<int>(std::clamp(next - now, int64_t{0}, int64_t{1000}));
        // The network configuration callback can open the TAP after the node starts.
        pollfd fds[] = {
                {stop_fd, POLLIN, 0},
                {ipv4_fd, POLLIN, 0},
                {ipv6_fd, POLLIN, 0},
                {port == nullptr ? -1 : port->fd(), POLLIN, 0},
        };
        const int ready = poll(fds, sizeof(fds) / sizeof(fds[0]), timeout);
        if (ready < 0) {
            if (errno == EINTR) continue;
            return errno;
        }
        if (fds[0].revents != 0) return 0;
        for (size_t index = 1; index <= 2; ++index) {
            if (fds[index].revents & (POLLHUP | POLLNVAL)) return EIO;
            if (fds[index].revents & (POLLIN | POLLERR)) {
                const int error = ReadWirePacket(node, fds[index].fd, &deadline);
                // UDP route errors during a Wi-Fi or cellular handoff are transient.
                if (!Retryable(error) && error != ENETUNREACH && error != EHOSTUNREACH &&
                    error != ECONNREFUSED && error != ENETDOWN) return error;
            }
        }
        if (port != nullptr && fds[3].fd == port->fd()) {
            if (fds[3].revents & (POLLERR | POLLHUP | POLLNVAL)) return EIO;
            if (fds[3].revents & POLLIN) {
                ZT_ResultCode result;
                const int error = port->ProcessHostFrame(NowMillis(), &deadline, &result);
                if (!Retryable(error)) return error;
                if (ZT_ResultCode_isFatal(result)) return EIO;
            }
        }
        const int64_t after_io = NowMillis();
        if (after_io >= deadline) {
            const auto result = ZT_Node_processBackgroundTasks(node, nullptr, after_io, &deadline);
            if (ZT_ResultCode_isFatal(result)) return EIO;
        }
        // Configuration callbacks run inside the core. Apply subscriptions only after it returns.
        const int port_error = reconcile_port();
        if (port_error != 0) return port_error;
    }
}

}  // namespace aurora::zerotier
