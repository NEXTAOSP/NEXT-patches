// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <android-base/unique_fd.h>
#include <stdint.h>
#include <sys/socket.h>

namespace aurora::zerotier {

// Internet sockets used by the ZeroTier core, independently of the virtual TAP.
class WireTransport {
  public:
    int Open(uint16_t port);
    int ipv4_fd() const { return ipv4_.get(); }
    int ipv6_fd() const { return ipv6_.get(); }

    int Send(int64_t local_socket, const sockaddr_storage* remote,
             const void* packet, unsigned int length) const;

  private:
    android::base::unique_fd ipv4_;
    android::base::unique_fd ipv6_;
};

}  // namespace aurora::zerotier
