// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <stdint.h>

namespace aurora::zerotier {

// Sets Ethernet link properties before Android publishes addresses and routes.
int ConfigureTapLink(const char* interface_name, uint64_t mac, unsigned int mtu);

}  // namespace aurora::zerotier
