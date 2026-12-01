// SPDX-License-Identifier: Apache-2.0
// Source-built HIDL 1.0 Codec2 service wrapper for libcodec2_store_dolby.so.
// Matches the current platform's ComponentStore object layout and CFI vtable
// so libcodec2_hidl@1.0 neither overflows on startup nor traps CFI on close.

#define LOG_TAG "vendor.dolby.media.c2@1.0-service"

#include <binder/ProcessState.h>
#include <codec2/hidl/1.0/ComponentStore.h>
#include <hidl/HidlTransportSupport.h>
#include <log/log.h>
#include <signal.h>

#include <memory>

namespace android {
std::shared_ptr<C2ComponentStore> GetCodec2DolbyComponentStore();
}  // namespace android

int main(int /* argc */, char** /* argv */) {
    ALOGD("vendor.dolby.media.c2@1.0-service starting...");
    signal(SIGPIPE, SIG_IGN);

    android::ProcessState::initWithDriver("/dev/vndbinder");
    android::ProcessState::self()->startThreadPool();
    android::hardware::configureRpcThreadpool(8, true /* callerWillJoin */);

    ALOGD("Instantiating Dolby Codec2's IComponentStore service...");
    using namespace ::android::hardware::media::c2::V1_0;
    android::sp<IComponentStore> service =
            new utils::ComponentStore(android::GetCodec2DolbyComponentStore());
    if (service == nullptr) {
        ALOGE("Cannot create Dolby Codec2's IComponentStore service.");
    } else if (service->registerAsService("default1") != android::OK) {
        ALOGE("Cannot register Dolby Codec2's IComponentStore service.");
    } else {
        ALOGI("Dolby Codec2's IComponentStore service created.");
    }

    android::hardware::joinRpcThreadpool();
    return 0;
}
