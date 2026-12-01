// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <stdint.h>
#include <vector>

namespace aurora::zerotier {

// directory_fd must refer to the service-owned, SELinux-labeled persist directory.
// Return zero on success or a positive errno. Calls must be serialized by the service.
int ReadRetention(int directory_fd, std::vector<uint8_t>* record);
int WriteRetention(int directory_fd, const std::vector<uint8_t>& record);
int DeleteRetention(int directory_fd);

}  // namespace aurora::zerotier
