// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <ZeroTierOne.h>

#include "tap.h"

namespace aurora::zerotier {

// Owned by the node event loop. Its lifetime must cover registration as network user data.
class TapPort {
  public:
    TapPort(ZT_Node* node, uint64_t network_id) : node_(node), network_id_(network_id) {}

    int Open(const char* interface_name) { return tap_.Open(interface_name); }
    void Close() { tap_.Close(); }
    int fd() const { return tap_.fd(); }

    // Process one frame from the host. Nonzero errno indicates a local TAP failure.
    // Core result is separate so the reactor can distinguish fatal core errors.
    int ProcessHostFrame(int64_t now, volatile int64_t* next_deadline, ZT_ResultCode* result);
    static void DeliverFromNetwork(ZT_Node* node, void* user, void* thread, uint64_t network_id,
                                   void** network_user, uint64_t source, uint64_t destination,
                                   unsigned int ether_type, unsigned int vlan,
                                   const void* payload, unsigned int length);

  private:
    ZT_Node* const node_;
    const uint64_t network_id_;
    Tap tap_;
    Tap::FrameBuffer read_buffer_;
};

}  // namespace aurora::zerotier
