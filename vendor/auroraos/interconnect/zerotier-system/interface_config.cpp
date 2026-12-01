// SPDX-License-Identifier: Apache-2.0
#include "interface_config.h"

#include <arpa/inet.h>
#include <errno.h>
#include <string.h>

#include <algorithm>
#include <utility>

namespace aurora::zerotier {
namespace {

std::optional<IpPrefix> Decode(const sockaddr_storage& address, bool is_prefix) {
    IpPrefix result{address.ss_family, {}, 0};
    if (address.ss_family == AF_INET) {
        sockaddr_in v4{};
        memcpy(&v4, &address, sizeof(v4));
        const auto length = is_prefix ? ntohs(v4.sin_port) : 32;
        if (length > 32) return std::nullopt;
        result.length = length;
        memcpy(result.bytes.data(), &v4.sin_addr, sizeof(v4.sin_addr));
    } else if (address.ss_family == AF_INET6) {
        sockaddr_in6 v6{};
        memcpy(&v6, &address, sizeof(v6));
        const auto length = is_prefix ? ntohs(v6.sin6_port) : 128;
        if (length > 128) return std::nullopt;
        result.length = length;
        memcpy(result.bytes.data(), &v6.sin6_addr, sizeof(v6.sin6_addr));
    } else {
        return std::nullopt;
    }
    return result;
}

IpPrefix Mask(IpPrefix address) {
    for (size_t i = 0; i < address.bytes.size(); ++i) {
        const int bits = std::clamp(static_cast<int>(address.length) - static_cast<int>(i * 8), 0, 8);
        address.bytes[i] &= static_cast<uint8_t>(0xffU << (8 - bits));
    }
    return address;
}

bool IsUnicast(const IpPrefix& address) {
    const auto& bytes = address.bytes;
    if (address.family == AF_INET) {
        return bytes[0] != 0 && bytes[0] != 127 && bytes[0] < 224 &&
               !(bytes[0] == 169 && bytes[1] == 254);
    }
    const bool all_zero_high = std::all_of(bytes.begin(), bytes.end() - 1,
                                         [](uint8_t value) { return value == 0; });
    const bool mapped = std::all_of(bytes.begin(), bytes.begin() + 10,
                                    [](uint8_t value) { return value == 0; }) &&
                        bytes[10] == 0xff && bytes[11] == 0xff;
    return !(all_zero_high && bytes[15] <= 1) && !mapped && bytes[0] != 0xff &&
           !(bytes[0] == 0xfe && (bytes[1] & 0xc0) == 0x80);
}

bool IsPrivate(const IpPrefix& address) {
    const auto& bytes = address.bytes;
    if (address.family == AF_INET6) return address.length >= 7 && (bytes[0] & 0xfe) == 0xfc;
    return (address.length >= 8 && bytes[0] == 10) ||
           (address.length >= 10 && bytes[0] == 100 && (bytes[1] & 0xc0) == 64) ||
           (address.length >= 12 && bytes[0] == 172 && (bytes[1] & 0xf0) == 16) ||
           (address.length >= 16 && bytes[0] == 192 && bytes[1] == 168);
}

bool OnLink(const IpPrefix& gateway, const IpPrefix& assigned) {
    if (gateway.family != assigned.family || gateway.bytes == assigned.bytes) return false;
    auto network = gateway;
    network.length = assigned.length;
    return Mask(network) == Mask(assigned);
}

}  // namespace

int BuildInterfaceConfig(const ZT_VirtualNetworkConfig& source, bool allow_global,
                         InterfaceConfig* output) {
    if (output == nullptr || source.status != ZT_NETWORK_STATUS_OK ||
        source.assignedAddressCount > ZT_MAX_ZT_ASSIGNED_ADDRESSES ||
        source.routeCount > ZT_MAX_NETWORK_ROUTES || source.mtu < 1280 ||
        source.mtu > ZT_MAX_MTU || source.mac == 0 || source.mac > 0xffffffffffffULL ||
        (source.mac & 0x010000000000ULL) != 0) return EINVAL;

    InterfaceConfig config{source.mac, source.mtu, {}, {}};
    for (unsigned int i = 0; i < source.assignedAddressCount; ++i) {
        const auto address = Decode(source.assignedAddresses[i], true);
        if (!address || address->length == 0 || !IsUnicast(*address) ||
            !IsUnicast(Mask(*address)) || (!allow_global && !IsPrivate(*address))) continue;
        if (std::find(config.addresses.begin(), config.addresses.end(), *address) ==
            config.addresses.end()) config.addresses.push_back(*address);
    }
    for (unsigned int i = 0; i < source.routeCount; ++i) {
        const auto target = Decode(source.routes[i].target, true);
        if (!target || target->length == 0) continue;
        const IpPrefix subnet = Mask(*target);
        if (!IsUnicast(subnet) || (!allow_global && !IsPrivate(subnet))) continue;

        std::optional<IpPrefix> gateway;
        if (source.routes[i].via.ss_family != AF_UNSPEC) {
            gateway = Decode(source.routes[i].via, false);
            if (!gateway || !IsUnicast(*gateway) ||
                std::none_of(config.addresses.begin(), config.addresses.end(),
                             [&](const IpPrefix& address) { return OnLink(*gateway, address); }) ||
                gateway->family != subnet.family) continue;
        }
        const bool duplicate = std::any_of(config.routes.begin(), config.routes.end(),
                [&](const ManagedRoute& route) { return route.target == subnet; });
        if (!duplicate) config.routes.push_back({subnet, gateway});
    }
    *output = std::move(config);
    return 0;
}

}  // namespace aurora::zerotier
