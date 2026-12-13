# env-hide-v2 本地修复（2026-12-13）

GitHub `feat/env-hide-v2-and-spoof-hub` 的 `apply-aurora-env-hardening.py` 只接线，
没有带 `com.android.server.envhide` 的四个 Java 类；同时 bionic 实现用了
`std::atomic` 但 bionic libc 是 freestanding C++，编译失败。

本目录是本地补救，重放时：

1. 把 `java/com/android/server/envhide/*.java` 复制到
   `frameworks/base/services/core/java/com/android/server/envhide/`；
2. 用 `aurora_env_hide.cpp` 覆盖 `bionic/libc/bionic/aurora_env_hide.cpp`
   （把 `std::atomic` 换成 `__atomic_*`，去掉 `<atomic>`）；
3. `frameworks/base/core/jni/com_android_internal_os_Zygote.cpp` 增加
   `#include <dlfcn.h>`；
4. `vendor/uwu/sepolicy/private/aurora_version_prop.te` 用
   `system_restricted_prop`（`system_internal_prop` 会触发平台 neverallow）；
5. 删除 `device/nubia/{sm8650-common,cerro}/sepolicy/private/aurora_ksu_grant.te`
   的 `permissive aurora_ksu_grant;`；
6. 删除 `device/lineage/sepolicy/common/private/{service.te,file.te,service_contexts}`
   里基础 `adbroot` 定义/上下文（只保留 `adbroot_debug/` 的 eng 部分）；
7. 删除 `system/sepolicy/vendor/hal_vm_capabilities_default.te` 的
   `neverallow ... crosvm_vendor:fd ~use;`（该行在当前策略下无法成立）。
