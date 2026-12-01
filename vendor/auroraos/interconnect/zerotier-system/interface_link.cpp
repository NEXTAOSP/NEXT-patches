// SPDX-License-Identifier: Apache-2.0
#include "interface_link.h"

#include <ZeroTierOne.h>
#include <android-base/unique_fd.h>
#include <errno.h>
#include <linux/if.h>
#include <linux/if_arp.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>

#include <array>

namespace aurora::zerotier {

int ConfigureTapLink(const char* interface_name, uint64_t mac, unsigned int mtu) {
    if (interface_name == nullptr || mac == 0 || mac > 0xffffffffffffULL ||
        (mac & 0x010000000000ULL) != 0 || mtu < 1280 || mtu > ZT_MAX_MTU) return EINVAL;
    const size_t length = strlen(interface_name);
    if (length == 0 || length >= IFNAMSIZ) return EINVAL;

    android::base::unique_fd control(socket(AF_INET, SOCK_DGRAM | SOCK_CLOEXEC, 0));
    if (!control.ok()) return errno;
    ifreq request{};
    memcpy(request.ifr_name, interface_name, length);
    if (ioctl(control.get(), SIOCGIFFLAGS, &request) != 0) return errno;
    const short flags = request.ifr_flags;

    std::array<unsigned char, 6> address{};
    for (size_t i = address.size(); i > 0; --i) {
        address[i - 1] = static_cast<unsigned char>(mac);
        mac >>= 8;
    }
    if (ioctl(control.get(), SIOCGIFHWADDR, &request) != 0) return errno;
    if (request.ifr_hwaddr.sa_family != ARPHRD_ETHER) return ENODEV;
    const bool change_address =
            memcmp(request.ifr_hwaddr.sa_data, address.data(), address.size()) != 0;
    if (change_address) {
        if ((flags & IFF_UP) != 0) {
            request.ifr_flags = flags & ~IFF_UP;
            if (ioctl(control.get(), SIOCSIFFLAGS, &request) != 0) return errno;
        }
        request.ifr_hwaddr = {};
        request.ifr_hwaddr.sa_family = ARPHRD_ETHER;
        memcpy(request.ifr_hwaddr.sa_data, address.data(), address.size());
        if (ioctl(control.get(), SIOCSIFHWADDR, &request) != 0) return errno;
    }
    if (ioctl(control.get(), SIOCGIFMTU, &request) != 0) return errno;
    if (request.ifr_mtu != static_cast<int>(mtu)) {
        request.ifr_mtu = static_cast<int>(mtu);
        if (ioctl(control.get(), SIOCSIFMTU, &request) != 0) return errno;
    }
    if ((flags & IFF_UP) == 0 || change_address) {
        request.ifr_flags = flags | IFF_UP;
        if (ioctl(control.get(), SIOCSIFFLAGS, &request) != 0) return errno;
    }
    return 0;
}

}  // namespace aurora::zerotier
