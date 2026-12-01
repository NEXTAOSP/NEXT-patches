// SPDX-License-Identifier: Apache-2.0
#include "direct_link.h"

#include <arpa/inet.h>
#include <errno.h>
#include <spawn.h>
#include <string.h>
#include <sys/wait.h>
#include <unistd.h>

#include <string>
#include <vector>

extern char** environ;

namespace aurora::zerotier {
namespace {

constexpr const char kIp[] = "/system/bin/ip";

std::string Format(const IpPrefix& prefix, bool with_length) {
    char buffer[INET6_ADDRSTRLEN];
    if (inet_ntop(prefix.family, prefix.bytes.data(), buffer, sizeof(buffer)) == nullptr) {
        return {};
    }
    if (!with_length) return buffer;
    return std::string(buffer) + "/" + std::to_string(prefix.length);
}

int Run(const std::vector<std::string>& args) {
    std::vector<char*> argv;
    argv.reserve(args.size() + 1);
    for (const auto& arg : args) argv.push_back(const_cast<char*>(arg.c_str()));
    argv.push_back(nullptr);
    pid_t pid = 0;
    const int spawned = posix_spawn(&pid, kIp, nullptr, nullptr, argv.data(), environ);
    if (spawned != 0) return spawned;
    int status = 0;
    if (waitpid(pid, &status, 0) < 0) return errno;
    if (WIFEXITED(status) && WEXITSTATUS(status) == 0) return 0;
    return EIO;
}

int Ip(std::initializer_list<const char*> words) {
    std::vector<std::string> args;
    args.emplace_back("ip");
    for (const char* word : words) args.emplace_back(word);
    return Run(args);
}

}  // namespace

int DirectLink::Apply(const InterfaceConfig& config) {
    if (interface_name_ == nullptr || config.addresses.empty()) return EADDRNOTAVAIL;
    int error = Withdraw();
    if (error != 0) return error;
    for (const auto& address : config.addresses) {
        const auto cidr = Format(address, true);
        if (cidr.empty()) return EINVAL;
        error = Run({"ip", "addr", "add", cidr, "dev", interface_name_});
        if (error != 0) return error;
    }
    for (const auto& route : config.routes) {
        const auto destination = Format(route.target, true);
        if (destination.empty()) return EINVAL;
        std::vector<std::string> args{"ip", "route", "replace", destination, "dev", interface_name_};
        if (route.gateway) {
            const auto gateway = Format(*route.gateway, false);
            if (gateway.empty()) return EINVAL;
            args.emplace_back("via");
            args.push_back(gateway);
        }
        error = Run(args);
        if (error != 0) return error;
    }
    return 0;
}

int DirectLink::Withdraw() {
    if (interface_name_ == nullptr) return EINVAL;
    Ip({"route", "flush", "dev", interface_name_});
    return Ip({"addr", "flush", "dev", interface_name_});
}

}  // namespace aurora::zerotier
