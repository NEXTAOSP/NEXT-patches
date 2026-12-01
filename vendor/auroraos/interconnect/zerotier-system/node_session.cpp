// SPDX-License-Identifier: Apache-2.0
#include "node_session.h"

#include "interface_link.h"
#include "node_loop.h"
#include "wire_transport.h"
#include "upstream/node/MulticastGroup.hpp"

#include <errno.h>
#include <ifaddrs.h>
#include <poll.h>
#include <string.h>

#include <chrono>
#include <memory>
#include <set>

namespace aurora::zerotier {
namespace {

struct Session {
    Session(NodeSessionHost& host, uint64_t network, const char* interface_name)
        : host(host), network(network), interface_name(interface_name) {}

    NodeSessionHost& host;
    uint64_t network;
    const char* interface_name;
    WireTransport transport;
    std::unique_ptr<TapPort> port;
    bool configured = false;
    int configuration_error = 0;
    bool multicast_dirty = true;
    std::set<ZeroTier::MulticastGroup> subscriptions;
    std::chrono::steady_clock::time_point next_scan{};

    int Reconcile(ZT_Node* node) {
        if (configuration_error != 0) return configuration_error;
        const auto now = std::chrono::steady_clock::now();
        if (!multicast_dirty && now < next_scan) return 0;
        multicast_dirty = false;
        next_scan = now + std::chrono::seconds(5);
        std::set<ZeroTier::MulticastGroup> desired;
        if (configured) {
            ifaddrs* entries = nullptr;
            if (getifaddrs(&entries) != 0) return errno;
            std::unique_ptr<ifaddrs, decltype(&freeifaddrs)> owned(entries, freeifaddrs);
            for (const ifaddrs* entry = owned.get(); entry != nullptr; entry = entry->ifa_next) {
                if (entry->ifa_addr == nullptr || entry->ifa_name == nullptr || strcmp(entry->ifa_name, interface_name) != 0) {
                    continue;
                }
                const auto family = entry->ifa_addr->sa_family;
                if (family == AF_INET || family == AF_INET6) {
                    desired.insert(ZeroTier::MulticastGroup::deriveMulticastGroupForAddressResolution(
                            ZeroTier::InetAddress(entry->ifa_addr)));
                }
            }
        }
        for (const auto& group : desired) {
            if (subscriptions.count(group) == 0 &&
                ZT_Node_multicastSubscribe(node, nullptr, network, group.mac().toInt(), group.adi())
                        != ZT_RESULT_OK) return EIO;
        }
        for (const auto& group : subscriptions) {
            if (desired.count(group) == 0 &&
                ZT_Node_multicastUnsubscribe(node, network, group.mac().toInt(), group.adi())
                        != ZT_RESULT_OK) return EIO;
        }
        subscriptions.swap(desired);
        return 0;
    }

    void Withdraw() {
        multicast_dirty = true;
        if (configured) {
            const int error = host.ConfigureInterface(interface_name, nullptr);
            if (configuration_error == 0) configuration_error = error;
            configured = false;
        }
        if (port != nullptr) port->Close();
    }
};

int Configure(ZT_Node*, void* user, void*, uint64_t network, void** network_user,
              ZT_VirtualNetworkConfigOperation operation, const ZT_VirtualNetworkConfig* config) {
    auto& session = *static_cast<Session*>(user);
    if (network != session.network || network_user == nullptr) return EINVAL;
    *network_user = nullptr;
    if (operation == ZT_VIRTUAL_NETWORK_CONFIG_OPERATION_DOWN ||
        operation == ZT_VIRTUAL_NETWORK_CONFIG_OPERATION_DESTROY ||
        config == nullptr || config->status != ZT_NETWORK_STATUS_OK) {
        session.Withdraw();
        return 0;
    }
    if (session.port == nullptr) {
        session.configuration_error = EINVAL;
        return EINVAL;
    }
    if (session.port->fd() < 0) {
        const int error = session.port->Open(session.interface_name);
        if (error != 0) {
            session.configuration_error = error;
            return error;
        }
    }
    int error = ConfigureTapLink(session.interface_name, config->mac, config->mtu);
    if (error == 0) error = session.host.ConfigureInterface(session.interface_name, config);
    if (error != 0) {
        // The host may have applied part of the update before failing.
        session.configuration_error = error;
        session.host.ConfigureInterface(session.interface_name, nullptr);
        session.configured = false;
        session.port->Close();
        return error;
    }
    session.configured = true;
    session.multicast_dirty = true;
    *network_user = session.port.get();
    return 0;
}

}  // namespace

int RunNodeSession(NodeSessionHost& host, uint64_t network, uint16_t udp_port,
                   const char* interface_name, int stop_fd) {
    if (network == 0 || interface_name == nullptr || stop_fd < 0) return EINVAL;
    Session session(host, network, interface_name);
    const int transport_error = session.transport.Open(udp_port);
    if (transport_error != 0) return transport_error;

    ZT_Node_Callbacks callbacks{};
    callbacks.stateGetFunction = [](ZT_Node*, void* user, void*, ZT_StateObjectType type,
                                    const uint64_t* id, void* data, unsigned int capacity) {
        return static_cast<Session*>(user)->host.ReadState(type, id, data, capacity);
    };
    callbacks.statePutFunction = [](ZT_Node*, void* user, void*, ZT_StateObjectType type,
                                    const uint64_t* id, const void* data, int length) {
        static_cast<Session*>(user)->host.StoreState(type, id, data, length);
    };
    callbacks.wirePacketSendFunction = [](ZT_Node*, void* user, void*, int64_t local_socket,
                                          const sockaddr_storage* remote, const void* data,
                                          unsigned int length, unsigned int) {
        return static_cast<Session*>(user)->transport.Send(local_socket, remote, data, length);
    };
    callbacks.virtualNetworkFrameFunction = TapPort::DeliverFromNetwork;
    callbacks.virtualNetworkConfigFunction = Configure;
    callbacks.eventCallback = [](ZT_Node*, void* user, void*, ZT_Event event, const void*) {
        static_cast<Session*>(user)->host.OnEvent(event);
    };

    const auto now = std::chrono::duration_cast<std::chrono::milliseconds>(
                             std::chrono::system_clock::now().time_since_epoch())
                             .count();
    ZT_Node* raw_node = nullptr;
    if (ZT_Node_new(&raw_node, &session, nullptr, &callbacks, now) != ZT_RESULT_OK) return EIO;
    std::unique_ptr<ZT_Node, decltype(&ZT_Node_delete)> node(raw_node, ZT_Node_delete);
    pollfd stop{stop_fd, POLLIN, 0};
    int stop_ready;
    do {
        stop_ready = poll(&stop, 1, 0);
    } while (stop_ready < 0 && errno == EINTR);
    if (stop_ready < 0) return errno;
    if (stop_ready > 0) return 0;
    const int identity_error = host.OnNodeReady(ZT_Node_address(node.get()));
    if (identity_error != 0) return identity_error;
    session.port = std::make_unique<TapPort>(node.get(), network);
    if (ZT_Node_join(node.get(), network, nullptr, nullptr) != ZT_RESULT_OK) {
        session.Withdraw();
        return EIO;
    }
    const int result = session.configuration_error != 0 ? session.configuration_error
            : RunNodeLoop(node.get(), session.port.get(), session.transport.ipv4_fd(),
                          session.transport.ipv6_fd(), stop_fd,
                          [&] { return session.Reconcile(node.get()); });
    ZT_Node_leave(node.get(), network, nullptr, nullptr);
    session.Withdraw();
    return result == 0 ? session.configuration_error : result;
}

}  // namespace aurora::zerotier
