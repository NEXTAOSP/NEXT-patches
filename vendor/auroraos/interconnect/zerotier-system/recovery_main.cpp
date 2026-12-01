// SPDX-License-Identifier: Apache-2.0
#include "direct_link.h"
#include "interface_config.h"
#include "node_session.h"
#include "node_state.h"

#include <android-base/unique_fd.h>
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/eventfd.h>
#include <sys/stat.h>
#include <unistd.h>

#include <atomic>
#include <optional>
#include <string>
#include <vector>

namespace aurora::zerotier {
namespace {

constexpr char kInterface[] = "aurorazt0";
constexpr uint16_t kPort = 9993;
constexpr char kDefaultDir[] = "/skyward/run/zerotier";
constexpr char kDefaultStatus[] = "/skyward/run/zerotier.status";
constexpr char kSystemIdentity[] = "/data/misc/aurora_zerotier/identity.secret";
constexpr char kIdentityFile[] = "identity.secret";

std::atomic<int> g_stop_fd{-1};

void OnSignal(int) {
    const int fd = g_stop_fd.load();
    if (fd < 0) return;
    const uint64_t one = 1;
    ssize_t ignored;
    do {
        ignored = write(fd, &one, sizeof(one));
    } while (ignored < 0 && errno == EINTR);
}

int CopyIdentity(int directory) {
    struct stat present{};
    if (fstatat(directory, kIdentityFile, &present, AT_SYMLINK_NOFOLLOW) == 0) return 0;
    android::base::unique_fd source(open(kSystemIdentity, O_RDONLY | O_CLOEXEC | O_NOFOLLOW));
    if (!source.ok()) return errno == ENOENT ? 0 : errno;
    struct stat info{};
    if (fstat(source.get(), &info) != 0 || !S_ISREG(info.st_mode) || info.st_size <= 0 ||
        info.st_size > 272) {
        return EINVAL;
    }
    std::vector<uint8_t> secret(static_cast<size_t>(info.st_size));
    size_t offset = 0;
    while (offset < secret.size()) {
        const ssize_t count = read(source.get(), secret.data() + offset, secret.size() - offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) return EIO;
        offset += static_cast<size_t>(count);
    }
    return NodeState(directory, 0).Store(ZT_STATE_OBJECT_IDENTITY_SECRET, nullptr, secret.data(),
                                         static_cast<int>(secret.size()));
}

int WriteStatus(const char* path, const char* state, uint64_t node, uint64_t network,
                const InterfaceConfig* config, const char* error) {
    if (path == nullptr || path[0] == '\0') return 0;
    std::string text = "{\"state\":\"";
    text += state;
    char ids[80];
    snprintf(ids, sizeof(ids), "\",\"node\":\"%010" PRIx64 "\",\"network\":\"%016" PRIx64 "\"",
             node, network);
    text += ids;
    text += ",\"addresses\":[";
    if (config != nullptr) {
        for (size_t i = 0; i < config->addresses.size(); ++i) {
            if (i != 0) text += ",";
            char buffer[INET6_ADDRSTRLEN];
            if (inet_ntop(config->addresses[i].family, config->addresses[i].bytes.data(), buffer,
                          sizeof(buffer)) == nullptr) {
                continue;
            }
            text += "\"";
            text += buffer;
            text += "/";
            text += std::to_string(config->addresses[i].length);
            text += "\"";
        }
    }
    text += "],\"error\":\"";
    if (error != nullptr) {
        for (const char* p = error; *p != '\0'; ++p) {
            if (*p == '"' || *p == '\\') text += '\\';
            text += *p;
        }
    }
    text += "\"}\n";

    std::string tmp = std::string(path) + ".tmp";
    android::base::unique_fd file(
            open(tmp.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC | O_NOFOLLOW, 0600));
    if (!file.ok()) return errno;
    const ssize_t wrote = write(file.get(), text.data(), text.size());
    if (wrote != static_cast<ssize_t>(text.size())) return EIO;
    if (fsync(file.get()) != 0) return errno;
    file.reset();
    return rename(tmp.c_str(), path) == 0 ? 0 : errno;
}

class RecoveryHost final : public NodeSessionHost {
  public:
    RecoveryHost(int directory, uint64_t network, const char* status)
        : storage_(directory, network), link_(kInterface), network_(network), status_(status) {}

    int OnNodeReady(uint64_t node_id) override {
        node_id_ = node_id;
        WriteStatus(status_, "connecting", node_id_, network_, nullptr, "");
        return 0;
    }

    int ReadState(ZT_StateObjectType type, const uint64_t* id, void* data,
                  unsigned int capacity) override {
        return storage_.Read(type, id, data, capacity);
    }

    void StoreState(ZT_StateObjectType type, const uint64_t* id, const void* data,
                    int length) override {
        storage_.Store(type, id, data, length);
    }

    int ConfigureInterface(const char*, const ZT_VirtualNetworkConfig* source) override {
        if (source == nullptr) {
            applied_.reset();
            link_.Withdraw();
            WriteStatus(status_, "connecting", node_id_, network_, nullptr, "");
            return 0;
        }
        InterfaceConfig config{};
        int error = BuildInterfaceConfig(*source, false, &config);
        if (error == 0 && applied_ && *applied_ == config) return 0;
        if (error == 0) error = link_.Apply(config);
        if (error == 0) {
            applied_ = std::move(config);
            WriteStatus(status_, "online", node_id_, network_, &*applied_, "");
            return 0;
        }
        WriteStatus(status_, "retrying", node_id_, network_, nullptr, strerror(error));
        return error;
    }

    void OnEvent(ZT_Event event) override {
        if (event == ZT_EVENT_OFFLINE) {
            WriteStatus(status_, "connecting", node_id_, network_, applied_ ? &*applied_ : nullptr,
                        "");
        } else if (event == ZT_EVENT_ONLINE && applied_) {
            WriteStatus(status_, "online", node_id_, network_, &*applied_, "");
        }
    }

  private:
    NodeState storage_;
    DirectLink link_;
    const uint64_t network_;
    const char* status_;
    uint64_t node_id_ = 0;
    std::optional<InterfaceConfig> applied_;
};

uint64_t ParseNetwork(const char* text) {
    if (text == nullptr || strlen(text) != 16) return 0;
    char* end = nullptr;
    const unsigned long long value = strtoull(text, &end, 16);
    if (end == nullptr || *end != '\0' || value == 0) return 0;
    return static_cast<uint64_t>(value);
}

}  // namespace
}  // namespace aurora::zerotier

int main(int argc, char** argv) {
    using namespace aurora::zerotier;
    const char* directory_path = kDefaultDir;
    const char* status_path = kDefaultStatus;
    const char* network_text = nullptr;
    for (int i = 1; i < argc; ++i) {
        if (strcmp(argv[i], "--dir") == 0 && i + 1 < argc) directory_path = argv[++i];
        else if (strcmp(argv[i], "--status") == 0 && i + 1 < argc) status_path = argv[++i];
        else if (strcmp(argv[i], "join") == 0 && i + 1 < argc) network_text = argv[++i];
        else if (network_text == nullptr) network_text = argv[i];
    }
    const uint64_t network = ParseNetwork(network_text);
    if (network == 0) {
        fprintf(stderr, "usage: aurora_zt join <16-hex-network-id> [--dir DIR] [--status FILE]\n");
        return 2;
    }
    if (mkdir(directory_path, 0700) != 0 && errno != EEXIST) return 1;
    android::base::unique_fd directory(
            open(directory_path, O_RDONLY | O_DIRECTORY | O_CLOEXEC | O_NOFOLLOW));
    if (!directory.ok()) return 1;
    CopyIdentity(directory.get());
    android::base::unique_fd stop(eventfd(0, EFD_CLOEXEC | EFD_NONBLOCK));
    if (!stop.ok()) return 1;
    g_stop_fd.store(stop.get());
    struct sigaction action {};
    action.sa_handler = OnSignal;
    sigemptyset(&action.sa_mask);
    sigaction(SIGTERM, &action, nullptr);
    sigaction(SIGINT, &action, nullptr);
    WriteStatus(status_path, "connecting", 0, network, nullptr, "");
    RecoveryHost host(directory.get(), network, status_path);
    const int error = RunNodeSession(host, network, kPort, kInterface, stop.get());
    WriteStatus(status_path, error == 0 ? "idle" : "failed", 0, network, nullptr,
                error == 0 ? "" : strerror(error));
    return error == 0 ? 0 : 1;
}
