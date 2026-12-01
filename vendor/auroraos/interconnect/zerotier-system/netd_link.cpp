// SPDX-License-Identifier: Apache-2.0
#include "netd_link.h"

#include <android/binder_ibinder.h>
#include <android/binder_manager.h>
#include <arpa/inet.h>
#include <errno.h>

#include <algorithm>
#include <string>
#include <vector>

namespace aurora::zerotier {
namespace {

using aidl::com::android::server::aurorazerotier::IZeroTierRouteBridge;
constexpr char kBridge[] = "aurora_zerotier_routes";

int Error(const ndk::ScopedAStatus& status) {
    if (status.isOk()) return 0;
    if (status.getExceptionCode() != EX_SERVICE_SPECIFIC) return EIO;
    const int error = status.getServiceSpecificError();
    return error > 0 ? error : EIO;
}

std::string Address(const IpPrefix& prefix) {
    char buffer[INET6_ADDRSTRLEN];
    if (inet_ntop(prefix.family, prefix.bytes.data(), buffer, sizeof(buffer)) == nullptr) return {};
    return buffer;
}

std::string Cidr(IpPrefix prefix, bool mask) {
    if (mask) {
        for (size_t i = 0; i < prefix.bytes.size(); ++i) {
            const int bits = std::clamp(static_cast<int>(prefix.length)
                                               - static_cast<int>(i * 8), 0, 8);
            prefix.bytes[i] &= static_cast<uint8_t>(0xffU << (8 - bits));
        }
    }
    const auto address = Address(prefix);
    return address.empty() ? std::string{} : address + "/" + std::to_string(prefix.length);
}

ndk::SpAIBinder NewOwner() {
    static AIBinder_Class* const owner_class = AIBinder_Class_define(
            "org.auroraaosp.zerotier.RouteLease",
            [](void*) -> void* { return nullptr; },
            [](void*) {},
            [](AIBinder*, transaction_code_t, const AParcel*, AParcel*) -> binder_status_t {
                return STATUS_UNKNOWN_TRANSACTION;
            });
    return ndk::SpAIBinder(AIBinder_new(owner_class, nullptr));
}

}  // namespace

int NetdLink::Apply(const InterfaceConfig& config) {
    if (config.addresses.empty()) return EADDRNOTAVAIL;
    if (!owner_.get()) owner_ = NewOwner();
    if (!owner_.get()) return ENOMEM;
    auto bridge = IZeroTierRouteBridge::fromBinder(ndk::SpAIBinder(AServiceManager_checkService(kBridge)));
    if (bridge == nullptr) return ENOTCONN;

    std::vector<std::string> addresses;
    std::vector<std::string> destinations;
    std::vector<std::string> gateways;
    auto add_route = [&](const IpPrefix& prefix, const std::string& gateway) {
        const auto destination = Cidr(prefix, true);
        if (destination.empty() || prefix.length == 0) return false;
        if (std::find(destinations.begin(), destinations.end(), destination) != destinations.end()) {
            return true;
        }
        destinations.push_back(destination);
        gateways.push_back(gateway);
        return true;
    };
    for (const auto& prefix : config.addresses) {
        auto address = Cidr(prefix, false);
        if (address.empty() || !add_route(prefix, {})) return EINVAL;
        addresses.push_back(std::move(address));
    }
    for (const auto& route : config.routes) {
        const auto gateway = route.gateway ? Address(*route.gateway) : std::string{};
        if ((route.gateway && gateway.empty()) || !add_route(route.target, gateway)) return EINVAL;
    }
    bridge_ = std::move(bridge);
    return Error(bridge_->apply(owner_, addresses, destinations, gateways));
}

int NetdLink::Withdraw() {
    if (bridge_ == nullptr) return 0;
    const int error = Error(bridge_->clear(owner_));
    if (error == 0) bridge_.reset();
    return error;
}

}  // namespace aurora::zerotier
