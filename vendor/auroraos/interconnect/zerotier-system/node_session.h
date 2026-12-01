// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <ZeroTierOne.h>

namespace aurora::zerotier {

class NodeSessionHost {
  public:
    virtual ~NodeSessionHost() = default;
    virtual int ReadState(ZT_StateObjectType type, const uint64_t* id, void* data,
                          unsigned int capacity) = 0;
    virtual void StoreState(ZT_StateObjectType type, const uint64_t* id, const void* data,
                            int length) = 0;
    // Returns an errno. A null config withdraws the Android interface configuration.
    virtual int ConfigureInterface(const char* name, const ZT_VirtualNetworkConfig* config) = 0;
    virtual int OnNodeReady(uint64_t node_id) = 0;
    virtual void OnEvent(ZT_Event event) = 0;
};

// Constructs and owns one node on the calling thread until the stop fd is signaled.
int RunNodeSession(NodeSessionHost& host, uint64_t network, uint16_t udp_port,
                   const char* interface_name, int stop_fd);

}  // namespace aurora::zerotier
