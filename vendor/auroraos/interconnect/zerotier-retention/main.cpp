// SPDX-License-Identifier: Apache-2.0
#include "store.h"

#include <aidl/org/auroraaosp/hardware/ztretention/BnZeroTierRetention.h>
#include <android/binder_ibinder.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>
#include <android/binder_auto_utils.h>
#include <errno.h>
#include <fcntl.h>

#include <mutex>
#include <string>

namespace {

using aidl::org::auroraaosp::hardware::ztretention::BnZeroTierRetention;
using ndk::ScopedAStatus;

constexpr char kDirectory[] = "/mnt/vendor/persist/aurora/zerotier";

class RetentionService final : public BnZeroTierRetention {
  public:
    explicit RetentionService(int directory) : directory_(directory) {}

    ScopedAStatus readRecord(std::vector<uint8_t>* record) override {
        if (!IsPrimaryUserApp()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        std::lock_guard lock(mutex_);
        const int result = aurora::zerotier::ReadRetention(directory_.get(), record);
        return Result(result == ENOENT ? 0 : result);
    }

    ScopedAStatus writeRecord(const std::vector<uint8_t>& record) override {
        if (!IsPrimaryUserApp()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        std::lock_guard lock(mutex_);
        return Result(aurora::zerotier::WriteRetention(directory_.get(), record));
    }

    ScopedAStatus deleteRecord() override {
        if (!IsPrimaryUserApp()) return ScopedAStatus::fromExceptionCode(EX_SECURITY);
        std::lock_guard lock(mutex_);
        return Result(aurora::zerotier::DeleteRetention(directory_.get()));
    }

  private:
    // SELinux restricts Binder access to the Interconnect app domain. Binder credentials
    // additionally reject the same app in another Android user or a work profile.
    static bool IsPrimaryUserApp() {
        const uid_t uid = AIBinder_getCallingUid();
        return uid >= 10000 && uid <= 19999;
    }

    static ScopedAStatus Result(int error) {
        return error == 0 ? ScopedAStatus::ok() : ScopedAStatus::fromServiceSpecificError(error);
    }

    ndk::ScopedFileDescriptor directory_;
    std::mutex mutex_;
};

}  // namespace

int main() {
    const int directory = open(kDirectory, O_RDONLY | O_DIRECTORY | O_CLOEXEC | O_NOFOLLOW);
    if (directory < 0) return 1;
    ABinderProcess_setThreadPoolMaxThreadCount(0);
    const auto service = ndk::SharedRefBase::make<RetentionService>(directory);
    const std::string instance = std::string(RetentionService::descriptor) + "/default";
    if (AServiceManager_addService(service->asBinder().get(), instance.c_str()) != STATUS_OK) return 1;
    ABinderProcess_joinThreadPool();
    return 1;
}
