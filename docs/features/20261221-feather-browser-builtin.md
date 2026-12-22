# Feather Browser 源码级内置与替换原版浏览器设计文档

## 1. 背景与目标

- **目标**：在 NEXTAOSP（基于 VoltageOS 6.4 / Android 17，`source-voltageos/`）中，以**源码级 Soong 编译内置**的方式，将原版预编译浏览器 **Jellyfish**（`org.eu.droid_ng.jellyfish`）替换为已完成全界面 8 国语言适配的 **Feather Browser**（`apps.feather.browser`），并将代码仓库、产品配置与 Manifest 同步更新至 `NEXTAOSP` GitHub 组织。
- **许可协议**：保留原版 Feather Browser 的 **MIT License** 及完整上游提交历史与著作权声明（`LICENSE`）。

## 2. 现有实现与调用链调查

在 `source-voltageos/` 源码树中，原版浏览器的接入点如下：

1. **产品包列表**：`vendor/voltage/config/packages.mk`
   - `PRODUCT_PACKAGES` 中包含 `Jellyfish`。
2. **预编译模块定义**：`vendor/voltage/prebuilt/common/Android.bp`
   - `android_app_import { name: "Jellyfish", apk: "Jellyfish/Jellyfish.apk", product_specific: true, ... }`。
3. **系统多用户预装配置**：`vendor/voltage/prebuilt/common/etc/sysconfig/preinstalled-packages-platform-voltage-product.xml`
   - 配置 `org.eu.droid_ng.jellyfish` 在 `FULL` 与 `PROFILE` 用户中预装，不在 `CLONE` 配置文件中安装。
4. **AOSP 17 源码级依赖核查**：
   - `source-voltageos/` 已内置全部所需 AndroidX 与 Kotlin/Compose/Room 编译依赖：
     - Jetpack Compose & Material3：`androidx.activity_activity-compose`、`androidx.compose.runtime_runtime`、`androidx.compose.foundation_foundation`、`androidx.compose.foundation_foundation-layout`、`androidx.compose.ui_ui`、`androidx.compose.ui_ui-graphics`、`androidx.compose.ui_ui-geometry`、`androidx.compose.ui_ui-unit`、`androidx.compose.material_material-icons-core`、`androidx.compose.material_material-icons-extended`、`androidx.compose.material3_material3`
     - Lifecycle & Core：`androidx.core_core-ktx`、`androidx.lifecycle_lifecycle-runtime-compose`、`androidx.lifecycle_lifecycle-runtime-ktx`、`androidx.lifecycle_lifecycle-viewmodel-compose`
     - Room + KSP：`androidx.room_room-runtime`、`androidx.room_room-ktx`、`androidx.room_room-compiler-plugin` + `enable_ksp: true`
     - WebKit & Media：`androidx.webkit_webkit`（1.12.0-alpha02，支持 `MULTI_PROFILE` / `ProfileStore` / `ProxyController`）、`androidx.media_media`（1.7.0-alpha02）
     - Coroutines：`kotlinx-coroutines-android`、`kotlinx-coroutines-core`

## 3. 源码级内置方案

### 3.1 仓库布局与 Manifest 接入
- **独立源码仓库**：`NEXTAOSP/packages_apps_FeatherBrowser`（分支 `17`）
- **本地检出路径**：`source-voltageos/packages/apps/FeatherBrowser`
- **Manifest 注册**：在 `NEXTAOSP/manifest`（`17` 分支）的 `snippets/voltage.xml` 中新增：
  ```xml
  <project path="packages/apps/FeatherBrowser" name="packages_apps_FeatherBrowser" remote="vos" revision="17" />
  ```

### 3.2 Soong 构建适配（兼顾 Gradle 与 Soong 双构建）
1. **包名与 R 类兼容**：
   - Gradle 使用 `namespace = "com.example"` + `applicationId = "apps.feather.browser"`；
   - 新增 `app/src/main/AndroidManifest.soong.xml`（携带 `package="com.example"` 供 Soong 生成 `com.example.R`），并在 `app/Android.bp` 中通过 `aaptflags: ["--rename-manifest-package", "apps.feather.browser", "--version-name", "1.0.162", "--version-code", "162"]` 保持最终产物包名与版本号完全一致。
2. **去除 Gradle 专属 `BuildConfig` 依赖**：
   - 将 `SettingsDialog.kt` 中的 `com.example.BuildConfig.VERSION_NAME` 改为运行时通过 `PackageManager.getPackageInfo(context.packageName, 0).versionName` 读取（含 `"1.0.162"` 兜底），保证 Gradle 与 Soong 均可直接编译。
3. **Soong 模块定义（`app/Android.bp`）**：
   - `android_app { name: "FeatherBrowser", product_specific: true, sdk_version: "36", min_sdk_version: "24", overrides: ["Browser2", "Jelly", "Jellyfish"], enable_ksp: true, plugins: ["androidx.room_room-compiler-plugin"], optimize: { enabled: true, optimize: true, shrink_resources: true, proguard_flags_files: ["proguard-rules.pro"] } }`
   - 声明 `SPDX-license-identifier-MIT` 指向仓库根目录 `LICENSE`。

### 3.3 产品配置替换（`NEXTAOSP/vendor_voltage`，分支 `17`）
1. `vendor/voltage/config/packages.mk`：将 `Jellyfish` 替换为 `FeatherBrowser`。
2. `vendor/voltage/prebuilt/common/etc/sysconfig/preinstalled-packages-platform-voltage-product.xml`：将 `org.eu.droid_ng.jellyfish` 替换为 `apps.feather.browser`。
3. `vendor/voltage/prebuilt/common/Android.bp`：移除不再使用的 `Jellyfish` `android_app_import` 定义。

## 4. 验证计划

1. 在 `source-voltageos/` 下通过独立后台进程执行 Soong 单模块编译：`m FeatherBrowser`（核对退出码、产物路径 `/product/app/FeatherBrowser/FeatherBrowser.apk`、包名 `apps.feather.browser`、8 语言资源表及 R8 压缩结果）。
2. 核对 `packages/apps/FeatherBrowser`、`vendor/voltage`、`.repo/manifests` 的 git 状态与署名，并推送至 `NEXTAOSP` GitHub 组织对应仓库的 `17` 分支。
