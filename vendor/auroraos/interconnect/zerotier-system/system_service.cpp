// SPDX-License-Identifier: Apache-2.0
#include "interface_config.h"
#include "netd_link.h"
#include "node_session.h"
#include "node_state.h"
#include "upstream/node/Identity.hpp"

#include <aidl/org/auroraaosp/interconnect/system/BnZeroTierSystem.h>
#include <android-base/unique_fd.h>
#include <android/binder_ibinder.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>
#include <errno.h>
#include <fcntl.h>
#include <string.h>
#include <sys/stat.h>
#include <poll.h>
#include <sys/eventfd.h>
#include <unistd.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <mutex>
#include <thread>

namespace aurora::zerotier {
namespace {

using aidl::org::auroraaosp::interconnect::system::BnZeroTierSystem;
using ndk::ScopedAStatus;
constexpr char kService[] = "aurora_zerotier";
constexpr char kStatePath[] = "/data/misc/aurora_zerotier";
constexpr char kInterface[] = "aurorazt0";
constexpr uint16_t kPort = 9993;
constexpr size_t kIdentityLength = 270;
constexpr char kIdentityFile[] = "identity.secret";

uint64_t ValidateIdentity(const std::vector<uint8_t>& secret) {
    if (secret.size() != kIdentityLength ||
        std::find(secret.begin(), secret.end(), uint8_t{0}) != secret.end()) return 0;
    std::array<char, ZT_IDENTITY_STRING_BUFFER_LENGTH> text{};
    memcpy(text.data(), secret.data(), secret.size());
    ZeroTier::Identity identity;
    const bool parsed = identity.fromString(text.data());
    // Overwrite the transient NUL-terminated copy before returning.
    volatile char* wipe = text.data();
    for (size_t i = 0; i < text.size(); ++i) wipe[i] = 0;
    if (!parsed || !identity.hasPrivate() || !identity.locallyValidate()) return 0;
    constexpr char challenge[] = "Aurora ZeroTier identity import";
    return identity.verify(challenge, sizeof(challenge), identity.sign(challenge, sizeof(challenge)))
            ? identity.address().toInt() : 0;
}

class PublishedRoutes {
  public:
    void Replace(const InterfaceConfig& config) {
        std::lock_guard lock(mutex_);
        prefixes_ = config.addresses;
        for (const auto& route : config.routes) prefixes_.push_back(route.target);
    }

    void Clear() {
        std::lock_guard lock(mutex_);
        prefixes_.clear();
    }

    bool Contains(const std::vector<uint8_t>& address) {
        const int family = address.size() == 4 ? AF_INET
                : (address.size() == 16 ? AF_INET6 : AF_UNSPEC);
        if (family == AF_UNSPEC) return false;
        std::lock_guard lock(mutex_);
        return std::any_of(prefixes_.begin(), prefixes_.end(), [&](const IpPrefix& prefix) {
            if (prefix.family != family || prefix.length == 0) return false;
            const size_t whole_bytes = prefix.length / 8;
            const unsigned int remainder = prefix.length % 8;
            if (!std::equal(address.begin(), address.begin() + whole_bytes, prefix.bytes.begin())) {
                return false;
            }
            if (remainder == 0) return true;
            const auto mask = static_cast<uint8_t>(0xffU << (8 - remainder));
            return ((address[whole_bytes] ^ prefix.bytes[whole_bytes]) & mask) == 0;
        });
    }

  private:
    std::mutex mutex_;
    std::vector<IpPrefix> prefixes_;
};

class SessionHost final : public NodeSessionHost {
  public:
    SessionHost(int directory, uint64_t network, bool allow_global, std::atomic<int>& state,
                PublishedRoutes& routes, std::atomic<uint64_t>& node_id, uint64_t& restore_id)
        : storage_(directory, network, restore_id != 0), allow_global_(allow_global),
          state_(state), routes_(routes), node_id_(node_id), restore_id_(restore_id) {}

    ~SessionHost() override {
        routes_.Clear();
        node_id_ = 0;
    }

    int OnNodeReady(uint64_t node_id) override {
        if (storage_failed_ || node_id == 0) return EIO;
        if (restore_id_ != 0) {
            if (node_id != restore_id_) return EINVAL;
            const int error = storage_.CommitIdentity();
            if (error != 0) return error;
            restore_id_ = 0;
        }
        node_id_ = node_id;
        return 0;
    }

    int ReadState(ZT_StateObjectType type, const uint64_t* id, void* data,
                  unsigned int capacity) override {
        return storage_.Read(type, id, data, capacity);
    }

    void StoreState(ZT_StateObjectType type, const uint64_t* id, const void* data,
                    int length) override {
        if (restore_id_ != 0 &&
            (type == ZT_STATE_OBJECT_IDENTITY_SECRET || type == ZT_STATE_OBJECT_IDENTITY_PUBLIC)) {
            return;
        }
        const int error = storage_.Store(type, id, data, length);
        if (error != 0) storage_failed_ = true;
    }

    int ConfigureInterface(const char*, const ZT_VirtualNetworkConfig* source) override {
        if (source == nullptr) {
            routes_.Clear();
            applied_.reset();
            state_ = BnZeroTierSystem::CONNECTING;
            return link_.Withdraw();
        }
        if (storage_failed_) return EIO;
        InterfaceConfig config{};
        int error = BuildInterfaceConfig(*source, allow_global_, &config);
        if (error == 0 && applied_ && *applied_ == config) return 0;
        routes_.Clear();
        applied_.reset();
        if (error == 0) error = link_.Apply(config);
        if (error == 0) {
            routes_.Replace(config);
            applied_ = std::move(config);
        }
        state_ = applied_ ? BnZeroTierSystem::ONLINE : BnZeroTierSystem::RETRYING;
        return error;
    }

    void OnEvent(ZT_Event event) override {
        if (event == ZT_EVENT_OFFLINE) state_ = BnZeroTierSystem::CONNECTING;
        else if (event == ZT_EVENT_ONLINE && applied_) state_ = BnZeroTierSystem::ONLINE;
    }

  private:
    NodeState storage_;
    NetdLink link_;
    const bool allow_global_;
    std::atomic<int>& state_;
    PublishedRoutes& routes_;
    std::atomic<uint64_t>& node_id_;
    uint64_t& restore_id_;
    bool storage_failed_ = false;
    std::optional<InterfaceConfig> applied_;
};

class SystemService final : public BnZeroTierSystem {
  public:
    explicit SystemService(android::base::unique_fd state_directory)
        : directory_(std::move(state_directory)) {}

    ScopedAStatus start(int64_t network, bool allow_global, int64_t restored_node_id) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        if (network == 0 || restored_node_id < 0 || restored_node_id > 0xffffffffffLL) {
            return ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
        }
        std::lock_guard lock(mutex_);
        if (restored_node_id == 0 && worker_.joinable() && state_ != FAILED && state_ != IDLE &&
            network_ == network && allow_global_ == allow_global) {
            return ScopedAStatus::ok();
        }
        if (restored_node_id != 0 && worker_.joinable()) {
            return ScopedAStatus::fromServiceSpecificError(EBUSY);
        }
        StopLocked();
        if (restored_node_id == 0) {
            const int error = NodeState(directory_.get(), 0).DiscardStagedIdentity();
            if (error != 0) return ScopedAStatus::fromServiceSpecificError(error);
        }
        stop_.reset(eventfd(0, EFD_CLOEXEC | EFD_NONBLOCK));
        if (!stop_.ok()) return ScopedAStatus::fromServiceSpecificError(errno);
        network_ = network;
        allow_global_ = allow_global;
        state_ = CONNECTING;
        last_error_ = 0;
        worker_ = std::thread([this, network, allow_global, restored_node_id] {
            uint64_t restore_id = restored_node_id;
            constexpr int kMaximumAttempts = 3;
            for (int attempt = 0; attempt < kMaximumAttempts; ++attempt) {
                pollfd stop{stop_.get(), POLLIN, 0};
                const int stopped = poll(&stop, 1, 0);
                if (stopped != 0) break;
                state_ = CONNECTING;
                SessionHost host(directory_.get(), static_cast<uint64_t>(network), allow_global,
                                 state_, routes_, node_id_, restore_id);
                const int error = RunNodeSession(host, static_cast<uint64_t>(network), kPort,
                                                 kInterface, stop_.get());
                if (error == 0) break;
                last_error_ = error;
                if (attempt + 1 == kMaximumAttempts) {
                    if (restore_id != 0) NodeState(directory_.get(), 0).DiscardStagedIdentity();
                    state_ = FAILED;
                    return;
                }
                state_ = RETRYING;
                int result;
                do {
                    result = poll(&stop, 1, 15000);
                } while (result < 0 && errno == EINTR);
                if (result != 0) break;
            }
            if (restore_id != 0) NodeState(directory_.get(), 0).DiscardStagedIdentity();
            state_ = IDLE;
        });
        return ScopedAStatus::ok();
    }

    ScopedAStatus stop() override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        std::lock_guard lock(mutex_);
        StopLocked();
        const int error = NodeState(directory_.get(), 0).DiscardStagedIdentity();
        return error == 0 ? ScopedAStatus::ok() : ScopedAStatus::fromServiceSpecificError(error);
    }

    ScopedAStatus getState(int32_t* state) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        *state = state_.load();
        return ScopedAStatus::ok();
    }

    ScopedAStatus getLastError(int32_t* error) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        *error = last_error_.load();
        return ScopedAStatus::ok();
    }

    ScopedAStatus getNodeId(int64_t* node_id) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        *node_id = static_cast<int64_t>(node_id_.load());
        return ScopedAStatus::ok();
    }

    ScopedAStatus hasRoute(const std::vector<uint8_t>& address, bool* available) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        *available = state_.load() == ONLINE && routes_.Contains(address);
        return ScopedAStatus::ok();
    }

    ScopedAStatus readIdentity(std::vector<uint8_t>* identity) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        std::lock_guard lock(mutex_);
        const NodeState storage(directory_.get(), 0);
        std::array<uint8_t, kIdentityLength> data{};
        const int length = storage.Read(ZT_STATE_OBJECT_IDENTITY_SECRET, nullptr,
                                        data.data(), data.size());
        if (length != static_cast<int>(kIdentityLength)) {
            struct stat info{};
            if (fstatat(directory_.get(), kIdentityFile, &info, AT_SYMLINK_NOFOLLOW) != 0
                    && errno == ENOENT) return ScopedAStatus::ok();
            return ScopedAStatus::fromServiceSpecificError(EIO);
        }
        identity->assign(data.begin(), data.end());
        volatile uint8_t* wipe = data.data();
        for (size_t i = 0; i < data.size(); ++i) wipe[i] = 0;
        return ScopedAStatus::ok();
    }

    ScopedAStatus installIdentity(const std::vector<uint8_t>& identity, bool replace,
                                  int64_t* node_id) override {
        if (!AllowedCaller()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        std::lock_guard lock(mutex_);
        if (worker_.joinable()) return ScopedAStatus::fromServiceSpecificError(EBUSY);
        const uint64_t validated_id = ValidateIdentity(identity);
        if (validated_id == 0) return ScopedAStatus::fromServiceSpecificError(EINVAL);

        struct stat info{};
        if (fstatat(directory_.get(), kIdentityFile, &info, AT_SYMLINK_NOFOLLOW) == 0) {
            if (!replace) return ScopedAStatus::fromServiceSpecificError(EEXIST);
            if (!S_ISREG(info.st_mode) || info.st_nlink != 1 || info.st_uid != geteuid()) {
                return ScopedAStatus::fromServiceSpecificError(EINVAL);
            }
        } else if (errno != ENOENT) {
            return ScopedAStatus::fromServiceSpecificError(errno);
        }

        const NodeState storage(directory_.get(), 0, replace);
        const int result = storage.Store(ZT_STATE_OBJECT_IDENTITY_SECRET, nullptr,
                                         identity.data(), identity.size());
        if (result != 0) return ScopedAStatus::fromServiceSpecificError(result);
        *node_id = static_cast<int64_t>(validated_id);
        return ScopedAStatus::ok();
    }

  private:
    // The service SELinux type and app domain must enforce package-level authorization.
    static bool AllowedCaller() {
        const uid_t caller = AIBinder_getCallingUid();
        return caller >= 10000 && caller <= 19999;
    }

    void StopLocked() {
        if (worker_.joinable()) {
            const uint64_t wake = 1;
            ssize_t result;
            do {
                result = write(stop_.get(), &wake, sizeof(wake));
            } while (result < 0 && errno == EINTR);
            worker_.join();
        }
        stop_.reset();
        network_ = 0;
        state_ = IDLE;
    }

    const android::base::unique_fd directory_;
    android::base::unique_fd stop_;
    std::mutex mutex_;
    std::thread worker_;
    std::atomic<int> state_{IDLE};
    std::atomic<int> last_error_{0};
    PublishedRoutes routes_;
    std::atomic<uint64_t> node_id_{0};
    int64_t network_ = 0;
    bool allow_global_ = false;
};

}  // namespace
}  // namespace aurora::zerotier

int main() {
    using namespace aurora::zerotier;
    android::base::unique_fd directory(
            open(kStatePath, O_RDONLY | O_DIRECTORY | O_CLOEXEC | O_NOFOLLOW));
    if (!directory.ok()) return 1;
    ABinderProcess_setThreadPoolMaxThreadCount(0);
    const auto service = ndk::SharedRefBase::make<SystemService>(std::move(directory));
    if (AServiceManager_addService(service->asBinder().get(), kService) != STATUS_OK) return 1;
    ABinderProcess_joinThreadPool();
    return 1;
}
