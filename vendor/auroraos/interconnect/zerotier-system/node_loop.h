// SPDX-License-Identifier: Apache-2.0
#pragma once

#include "tap_port.h"

#include <functional>

namespace aurora::zerotier {

// Runs on the sole thread that owns the node. All descriptors must be nonblocking.
// A readable stop_fd ends the loop, and optional transport sockets may be -1.
int RunNodeLoop(ZT_Node* node, TapPort* port, int ipv4_fd, int ipv6_fd, int stop_fd,
                const std::function<int()>& reconcile_port);

}  // namespace aurora::zerotier
