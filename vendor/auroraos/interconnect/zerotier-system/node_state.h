// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <ZeroTierOne.h>
#include <string>

namespace aurora::zerotier {

// One node owns this directory and serializes callbacks on its event-loop thread.
class NodeState {
  public:
    NodeState(int directory, uint64_t network, bool staged = false)
        : directory_(directory), network_(network), staged_(staged) {}

    int CommitIdentity();
    int DiscardStagedIdentity() const;

    int Read(ZT_StateObjectType type, const uint64_t* id, void* data, unsigned int capacity) const;
    int Store(ZT_StateObjectType type, const uint64_t* id, const void* data, int length) const;

  private:
    std::string Filename(ZT_StateObjectType type, const uint64_t* id) const;
    const int directory_;
    const uint64_t network_;
    bool staged_;
};

}  // namespace aurora::zerotier
