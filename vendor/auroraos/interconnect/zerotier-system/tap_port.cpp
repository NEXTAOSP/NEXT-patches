// SPDX-License-Identifier: Apache-2.0
#include "tap_port.h"

namespace aurora::zerotier {

static_assert(Tap::kMaximumPayload == ZT_MAX_MTU);

int TapPort::ProcessHostFrame(int64_t now, volatile int64_t* next_deadline, ZT_ResultCode* result) {
    *result = ZT_RESULT_OK;
    EthernetFrame frame{};
    const int error = tap_.Read(&read_buffer_, &frame);
    if (error != 0) return error;
    *result = ZT_Node_processVirtualNetworkFrame(
            node_, nullptr, now, network_id_, frame.source, frame.destination, frame.ether_type,
            0, frame.payload, static_cast<unsigned int>(frame.payload_size), next_deadline);
    return 0;
}

void TapPort::DeliverFromNetwork(ZT_Node* node, void*, void*, uint64_t network_id,
                                 void** network_user, uint64_t source, uint64_t destination,
                                 unsigned int ether_type, unsigned int vlan,
                                 const void* payload, unsigned int length) {
    if (network_user == nullptr || *network_user == nullptr || ether_type > UINT16_MAX ||
        vlan != 0 || length > Tap::kMaximumPayload) return;
    auto* port = static_cast<TapPort*>(*network_user);
    if (port->node_ != node || port->network_id_ != network_id) return;
    const EthernetFrame frame{
            destination, source, static_cast<uint16_t>(ether_type),
            static_cast<const uint8_t*>(payload), length,
    };
    // This callback cannot block the node event loop. A full queue drops the frame.
    port->tap_.Write(frame);
}

}  // namespace aurora::zerotier
