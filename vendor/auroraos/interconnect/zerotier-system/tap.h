// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <array>
#include <cstddef>
#include <cstdint>

#include <android-base/unique_fd.h>

namespace aurora::zerotier {

struct EthernetFrame {
    uint64_t destination;
    uint64_t source;
    uint16_t ether_type;
    const uint8_t* payload;
    size_t payload_size;
};

// A nonpersistent Ethernet TAP. The caller owns interface configuration and routing.
class Tap {
  public:
    static constexpr size_t kHeaderSize = 14;
    static constexpr size_t kMaximumPayload = 10000;
    using FrameBuffer = std::array<uint8_t, kHeaderSize + kMaximumPayload>;

    int Open(const char* interface_name);
    void Close() { fd_.reset(); }
    int fd() const { return fd_.get(); }
    int Read(FrameBuffer* buffer, EthernetFrame* frame);
    int Write(const EthernetFrame& frame);

  private:
    android::base::unique_fd fd_;
};

}  // namespace aurora::zerotier
