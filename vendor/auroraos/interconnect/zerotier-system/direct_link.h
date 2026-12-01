// SPDX-License-Identifier: Apache-2.0
#pragma once

#include "interface_config.h"

namespace aurora::zerotier {

// Addresses and routes for recovery, where netd and the route bridge are absent.
class DirectLink {
  public:
    explicit DirectLink(const char* interface_name) : interface_name_(interface_name) {}

    int Apply(const InterfaceConfig& config);
    int Withdraw();

  private:
    const char* interface_name_;
};

}  // namespace aurora::zerotier
