// SPDX-License-Identifier: Apache-2.0
#pragma once

#include "interface_config.h"

#include <aidl/com/android/server/aurorazerotier/IZeroTierRouteBridge.h>

namespace aurora::zerotier {

// Publishes the dedicated TAP through a narrow system-server route lease.
class NetdLink {
  public:
    int Apply(const InterfaceConfig& config);
    int Withdraw();

  private:
    ndk::SpAIBinder owner_;
    std::shared_ptr<aidl::com::android::server::aurorazerotier::IZeroTierRouteBridge> bridge_;
};

}  // namespace aurora::zerotier
