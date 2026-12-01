// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <ZeroTierOne.h>
#include <array>
#include <optional>
#include <vector>

namespace aurora::zerotier {

struct IpPrefix {
    int family;
    std::array<uint8_t, 16> bytes;
    uint8_t length;

    bool operator==(const IpPrefix& other) const {
        return family == other.family && bytes == other.bytes && length == other.length;
    }
};

struct ManagedRoute {
    IpPrefix target;
    std::optional<IpPrefix> gateway;

    bool operator==(const ManagedRoute& other) const {
        return target == other.target && gateway == other.gateway;
    }
};

struct InterfaceConfig {
    uint64_t mac;
    unsigned int mtu;
    std::vector<IpPrefix> addresses;
    std::vector<ManagedRoute> routes;

    bool operator==(const InterfaceConfig& other) const {
        return mac == other.mac && mtu == other.mtu && addresses == other.addresses &&
               routes == other.routes;
    }
};

// A separate policy switch can permit global managed prefixes. A default route is never
// returned by this private-network planner, regardless of that switch.
int BuildInterfaceConfig(const ZT_VirtualNetworkConfig& source, bool allow_global,
                         InterfaceConfig* output);

}  // namespace aurora::zerotier
