// SPDX-License-Identifier: MIT
// Adapted from OpenAlive native/xiaomi_surface.rs. See LICENSE.OpenAlive.
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <jni.h>

#include <memory>
#include <vector>

namespace {
struct Lease {
    using Flush = void (*)(void*);
    void* library;
    void** engine;
    Flush flush;
    std::vector<ANativeWindow*> windows;

    ~Lease() {
        for (auto* window : windows) ANativeWindow_release(window);
        dlclose(library);
    }
};

void fail(JNIEnv* env, const char* message) {
    if (env->ExceptionCheck()) return;
    jclass error = env->FindClass("java/lang/IllegalStateException");
    if (error) env->ThrowNew(error, message);
}
}  // namespace

extern "C" JNIEXPORT jlong JNICALL Java_org_aliveclean_XiaomiSurfaceLease_open(
        JNIEnv* env, jclass, jstring path) {
    const char* name = env->GetStringUTFChars(path, nullptr);
    if (!name) return 0;
    void* library = dlopen(name, RTLD_NOW | RTLD_NOLOAD);
    env->ReleaseStringUTFChars(path, name);
    if (!library) {
        fail(env, "Snow Mountain framework is not loaded");
        return 0;
    }
    auto lease = std::unique_ptr<Lease>(new Lease{
        library, reinterpret_cast<void**>(dlsym(library, "_ZN2MI7GEngineE")),
        reinterpret_cast<Lease::Flush>(dlsym(library, "_ZN8filament6Engine12flushAndWaitEv")), {}});
    if (!lease->engine || !lease->flush) {
        fail(env, "Snow Mountain surface lifecycle symbols unavailable");
        return 0;
    }
    return reinterpret_cast<jlong>(lease.release());
}

extern "C" JNIEXPORT void JNICALL Java_org_aliveclean_XiaomiSurfaceLease_retain(
        JNIEnv* env, jclass, jlong handle, jobject surface) {
    auto* lease = reinterpret_cast<Lease*>(handle);
    if (!lease || !surface) {
        fail(env, "Snow Mountain surface lease unavailable");
        return;
    }
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) {
        fail(env, "Cannot retain Snow Mountain surface");
        return;
    }
    if (!lease->windows.empty() && lease->windows.back() == window) {
        ANativeWindow_release(window);
    } else {
        lease->windows.push_back(window);
    }
}

extern "C" JNIEXPORT void JNICALL Java_org_aliveclean_XiaomiSurfaceLease_replaced(
        JNIEnv* env, jclass, jlong handle) {
    auto* lease = reinterpret_cast<Lease*>(handle);
    if (!lease || !*lease->engine) {
        fail(env, "Snow Mountain renderer failed to initialize");
        return;
    }
    lease->flush(*lease->engine);
    if (lease->windows.size() > 1) {
        for (auto it = lease->windows.begin(); it != lease->windows.end() - 1; ++it) {
            ANativeWindow_release(*it);
        }
        lease->windows.erase(lease->windows.begin(), lease->windows.end() - 1);
    }
}

extern "C" JNIEXPORT void JNICALL Java_org_aliveclean_XiaomiSurfaceLease_destroyed(
        JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<Lease*>(handle);
}
