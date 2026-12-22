# OnePlus 12 (`waffle`) 接入 crDroid 17.0 设备树并编译 VoltageOS 6.4 OTA

- **日期**：2026-12-20
- **目标设备**：OnePlus 12（`waffle` / `CPH2573`，SM8650）
- **上游基线**：VoltageOS 6.4 / Android 17（`source-voltageos/`，`NEXTAOSP/manifest` `17`）
- **设备树来源**：crDroid `17.0` 分支（LineageOS 24.0 设备树体系）
- **背景**：原 `cerro` 测试机损坏，改用 OnePlus 12 作为后续测试设备。

## 1. 拉取的仓库

清单保存在 `local_manifests/waffle.xml`（并复制到
`source-voltageos/.repo/local_manifests/waffle.xml`）。除注明外均使用 crDroid
`17.0` 分支；`gh-lineage` 为 LineageOS `lineage-24.0`，`gh-muppets` 为
TheMuppets `lineage-24.0`，`gl-crdroid` 为 crDroid GitLab `17.0`。

| 路径 | 仓库 | 说明 |
| :--- | :--- | :--- |
| `device/oneplus/waffle` | `crdroidandroid/android_device_oneplus_waffle` | 设备树 |
| `device/oneplus/sm8650-common` | `crdroidandroid/android_device_oneplus_sm8650-common` | SM8650 公共设备树 |
| `kernel/oneplus/sm8650` | `crdroidandroid/android_kernel_oneplus_sm8650` | 内核 |
| `kernel/oneplus/sm8650-devicetrees` | `crdroidandroid/android_kernel_oneplus_sm8650-devicetrees` | 内核 DT |
| `kernel/oneplus/sm8650-modules` | `crdroidandroid/android_kernel_oneplus_sm8650-modules` | 内核模块 |
| `hardware/oplus` | `crdroidandroid/android_hardware_oplus` | OPlus 硬件支持 |
| `hardware/pixelworks/interfaces` | `LineageOS/android_hardware_pixelworks_interfaces` | Pixelworks AIDL |
| `device/lineage/sepolicy` | `LineageOS/android_device_lineage_sepolicy` | `hardware/oplus` sepolicy 依赖 |
| `vendor/oneplus/waffle` | `TheMuppets/proprietary_vendor_oneplus_waffle` | 专有 blobs / 固件 |
| `vendor/oneplus/sm8650-common` | `TheMuppets/proprietary_vendor_oneplus_sm8650-common` | 公共专有 blobs |
| `vendor/oneplus/dolby` | `crdroidandroid/proprietary_vendor_oneplus_dolby` | Dolby |
| `vendor/oneplus/ir` | `crdroidandroid/proprietary_vendor_oneplus_ir` | 红外 |
| `packages/apps/LunarisDolby` | `crdroidandroid/android_packages_apps_LunarisDolby` | Dolby 控制应用 |
| `packages/resources/apps` | `crdroidandroid/android_packages_resources_apps` | `com.crdroid.apps.resources` |

同步命令（VoltageOS 树内）：

```bash
cd /data/AuroraAOSP/source-voltageos
cp -a /data/AuroraAOSP/local_manifests/waffle.xml .repo/local_manifests/waffle.xml
source /data/AuroraAOSP/scripts/proxy-env.sh
./.repo/repo/repo sync -c --no-tags --optimized-fetch -j4 \
  device/oneplus/waffle device/oneplus/sm8650-common \
  kernel/oneplus/sm8650 kernel/oneplus/sm8650-devicetrees kernel/oneplus/sm8650-modules \
  hardware/oplus hardware/pixelworks/interfaces device/lineage/sepolicy \
  vendor/oneplus/waffle vendor/oneplus/sm8650-common vendor/oneplus/dolby vendor/oneplus/ir \
  packages/apps/LunarisDolby packages/resources/apps
```

> `vendor/oneplus/waffle` 的 26 个 LFS 文件（`radio/*.img` 与 6 个 ODM 库）必须用
> `git lfs pull` 取出实体内容。仓库配置默认带 `smudge --skip`，需先在该仓库内执行：
>
> ```bash
> cd /data/AuroraAOSP/source-voltageos/vendor/oneplus/waffle
> export PATH=/data/AuroraAOSP/.work/tools:$PATH
> git lfs install --local
> GIT_LFS_SKIP_SMUDGE=0 git lfs pull
> ```

## 2. VoltageOS 产品适配

crDroid 设备树只提供 `lineage_waffle` 产品，因此新增：

- `devices/oneplus/waffle/voltage_waffle.mk`（真值源）
  - 继承 `device/oneplus/waffle/device.mk`
  - 继承 `vendor/voltage/config/common_full_phone.mk`
  - `PRODUCT_NAME := voltage_waffle`，保留 OnePlus 出厂品牌/型号/指纹
- `scripts/apply-voltage-waffle.sh`
  - 把 `voltage_waffle.mk` 复制进设备树
  - 在 `device/oneplus/waffle/AndroidProducts.mk` 登记 `voltage_waffle.mk`
  - 补齐 VoltageOS 缺失的 `vendor.lineage.accessories` AIDL（见下）

Lunch 目标：`voltage_waffle-cp2a-user`（VoltageOS 17 的 release 为 `cp2a`）。

## 3. 兼容修复

### 3.1 缺失 `vendor.lineage.accessories` AIDL

`hardware/oplus/aidl/accessories` 的 defaults 引用
`vendor.lineage.accessories-support-ndk-defaults`，但 VoltageOS 的
`hardware/voltage/interfaces` 没有 `accessories` 子目录（上游 LineageOS
`lineage-24.0` 才有）。将上游 `accessories` AIDL 快照保存到
`patches/nextaosp/waffle/accessories/`，由 `apply-voltage-waffle.sh` 复制到
`hardware/voltage/interfaces/accessories`。

### 3.2 `libkeystore2` 看不到 `libopenssl`

复用已有补丁
`patches/nextaosp/keybox/0007-external-rust-openssl-visibility-for-keystore2.patch`
（给 `external/rust/crates/openssl/Android.bp` 的 visibility 增加
`//system/security/keystore2`）；未应用时 Soong 报：

```
module "libkeystore2" ... depends on //external/rust/crates/openssl:libopenssl which is not visible
```

### 3.3 `com.crdroid.apps.resources` 缺失

`LunarisDolby` 与其 overlay 依赖 crDroid 的共享资源库，需要同步
`crdroidandroid/android_packages_resources_apps`（`packages/resources/apps`）。

### 3.4 Keybox / Duck RKP 源文件不完整（导致 `DuckRkpManager` 找不到）

编译 `services.core.unboosted` 时报：

```
AxSpoofManagerService.java:26: error: symbol not found com.android.server.security.rkp.DuckRkpManager
```

当前树只同步了 6 个 TrickyStore Java 文件中的 5 个，缺少
`CertProcessorService.java` 以及 6 个 `DuckRkp*.java`。原有
`build-nextaosp.sh` 只在 `KeyBoxManager.java` 不存在时才会拉取整组文件，
所以这次没有自动补齐。

新增 `scripts/ensure-keybox-sources.sh`：按 `apply-nextaosp-keybox-suite.sh`
中固定的 Evolution-X 提交 `d3ccb6a8…` 与 SHA-256 校验补齐缺失文件，
**不覆盖已存在的本地修改**；`build-voltage-waffle.sh` 在编译前调用它。
本次补齐的文件：

- `core/java/android/security/trickystore/CertProcessorService.java`
- `services/core/java/com/android/server/security/rkp/DuckRkpCbor.java`
- `services/core/java/com/android/server/security/rkp/DuckRkpCertificates.java`
- `services/core/java/com/android/server/security/rkp/DuckRkpDiagnostics.java`
- `services/core/java/com/android/server/security/rkp/DuckRkpManager.java`
- `services/core/java/com/android/server/security/rkp/DuckRkpRevocation.java`
- `services/core/java/com/android/server/security/rkp/DuckRkpV1.java`

（`DuckRkpNative.java` 仍保留 0005 补丁加入的 AIDL 回退桩，不拉取上游版本。）

### 3.5 本地 `TrickyStoreService` 缺少 `isAttestationTarget`

补齐上节文件后，`CertProcessorService.java:222` 仍编译失败：

```
error: cannot find symbol: method isAttestationTarget(int,String[])
location: variable service of type TrickyStoreService
```

当前树中 `TrickyStoreService.java` 是经过本地修改的版本（与固定上游的
SHA-256 不同），缺少上游的 `isAttestationTarget(int, String[])`。按上游语义
补回该方法（任一非 `SKIP` 的 target 即返回 true，不探测 TEE）。

随后 `DuckRkpManager.java:558` 又报缺少
`TrickyStoreService.keyboxProblem(String)`；一并补回上游的结构检查方法及
`KEY_ECDSA` / `KEY_RSA` 正则（`null` 表示通过，否则返回拒绝原因）。

> 该文件是 keybox 套件未跟踪的本地源文件，本次直接补在
> `source-voltageos/frameworks/base/core/java/android/security/trickystore/TrickyStoreService.java`；
> 若重建 keybox 套件需带回 `isAttestationTarget` 与 `keyboxProblem` 两个方法。

### 3.6 sepolicy 缺少 `surfaceflinger_idle_timer_prop`

`system_ext_sepolicy.cil` 编译失败：

```
hardware/oplus/sepolicy/qti/private/system_app.te:1:ERROR
'unknown type surfaceflinger_idle_timer_prop'
```

`hardware/oplus/ltpo`（`OplusLtpo`，`com.crdroid.ltpo.oplus`）通过
`SystemProperties.set("sys.surface_flinger.idle_timer_disabled", ...)` 控制
SurfaceFlinger idle timer，并需要 `system_app` 的 `set_prop` 权限。crDroid 在
`device/crdroid/sepolicy` 中定义该类型，而 VoltageOS 的
`device/voltage/sepolicy` 没有。

新增 `patches/nextaosp/waffle/0001-device-voltage-sepolicy-idle-timer.patch`，
应用到 `device/voltage/sepolicy`：

- `common/private/property.te`：`system_internal_prop(surfaceflinger_idle_timer_prop)`
- `common/private/property_contexts`：
  `sys.surface_flinger.idle_timer_disabled u:object_r:surfaceflinger_idle_timer_prop:s0 exact bool`
- `common/private/surfaceflinger.te`：`get_prop(surfaceflinger, surfaceflinger_idle_timer_prop)`

`apply-voltage-waffle.sh` 会幂等地判断并应用该补丁。

### 3.7 sepolicy 缺少 `vendor.lineage.accessories` HAL 类型

`hardware/oplus/sepolicy/qti/vendor/hal_lineage_accessories_default.te` 与
`file_contexts` 依赖 LineageOS 的 accessories HAL 类型
（`hal_lineage_accessories_default`、`hal_lineage_accessories_default_exec`、
`hal_lineage_accessories` 属性、`hal_lineage_accessories_service`、
`lineage_accessories_service`）。VoltageOS 的 `device/voltage/sepolicy` 还没有
这部分（只在 `device/lineage/sepolicy` 里存在，而后者只被引入了 `libperfmgr`）。

`apply-voltage-waffle.sh` 按 LineageOS 24.0 / crDroid 17.0 的同一套规则幂等补齐：

- 在 `common/public/attributes` 增加 `hal_attribute_lineage(lineage_accessories)`
- 在 `common/dynamic/service.te`、`common/dynamic/service_contexts` 增加 HAL service 类型与 context
- 在 `common/private/service.te`、`common/private/service_contexts`、`common/private/system_server.te` 增加系统 API service 与 client 权限
- 新建 `common/dynamic/hal_lineage_accessories.te`、`common/vendor/hal_lineage_accessories_default.te`

> 同时已把 LineageOS `android_hardware_lineage_interfaces` 的 `accessories`
> AIDL 快照用于 `hardware/voltage/interfaces/accessories`（见 3.1）。

### 3.8 Powerhub 新字符串的撇号未转义

`Settings`（通过 `packages/apps/Settings/Powerhub` 符号链接合并
`packages/apps/Powerhub/res`）编译失败：

```
powerhub_strings.xml:379: error: unescaped apostrophe in string
```

`spoof_duck_rkp_provision_summary` 中的 `device's` 改为 `device\'s`，
并同步修正 `patches/nextaosp/keybox/0006-powerhub-duck-rkp-local-keybox-ui.patch`，
避免重放补丁时再次引入。

### 3.9 缺少 `DisplayManager.requestMaxRefreshRate`（OplusMemc）

`hardware/oplus/packages/Memc` 编译失败：

```
MemcService.kt:183:24: error: unresolved reference 'requestMaxRefreshRate'
```

`OplusMemc` 在进入/退出 MEMC 时需要限制/恢复最大刷新率。VoltageOS 17 已有
`requestDisplayModes`，但没有 crDroid/Lineage 的
`DisplayManager.requestMaxRefreshRate(int, float)` 管线。

新增
`patches/nextaosp/waffle/0002-frameworks-base-request-max-refresh-rate.patch`
（取自 crDroid `17.0` / 同 baseline 上游实现，按 Voltage 当前文件最小化移植）：

- `DisplayManager.java`：新增 `@hide` API 与参数校验
- `DisplayManagerGlobal.java`：透传
- `IDisplayManager.aidl`：新增带 `RESTRICT_DISPLAY_MODES` 权限校验的 AIDL 方法
- `DisplayManagerService.java`：Binder 实现与权限校验
- `DisplayModeDirector.java`：委托
- `mode/SystemRequestObserver.java`：维护各 token 的 max refresh rate vote，
  与已有 system-requested display modes 共用 `VotesStorage`

`apply-voltage-waffle.sh` 会检测并应用该补丁（`OplusMemc` 已声明
`RESTRICT_DISPLAY_MODES` 权限）。

### 3.10 `KeyboxCommunityFetcher` 把 `String` 当 `byte[]`

`KeyboxCommunityFetcher.java:198` 编译失败：

```
incompatible types: String cannot be converted to byte[]
```

`Powerhub` 的 `KeyboxManager.normalizeKeybox(byte[])` 返回 `String`，调用方却按
`byte[]` 接收，且未处理 `null`。改为先接收 `String`、判空后
`getBytes(StandardCharsets.UTF_8)`，再送入 `validateKeybox`。
同时修正
`patches/nextaosp/keybox/0002-powerhub-community-keybox-and-auto-update-ui.patch`
（含新文件 hunk 的行数 406→411），并验证 0002、0006 可按顺序干净应用。

## 4. 编译方式

- `-j12`
- 关闭 `systemd-oomd`；构建在独立 `systemd --user` 单元 `waffle-ota` 中运行
- 内存与 swap 不设上限：`MemoryMax=infinity`、`MemorySwapMax=infinity`
- 额外启用 80G 磁盘 swap：`/data/swapfile-aosp-build`（加上原有 16G
  zram 与 16G swapfile，共约 111G）
- 入口脚本：`scripts/build-voltage-waffle.sh`

```bash
sudo systemctl stop systemd-oomd systemd-oomd.socket
systemd-run --user --unit=waffle-ota --collect \
  -p MemoryMax=infinity -p MemorySwapMax=infinity -p KillMode=none \
  -p OOMPolicy=continue -p Nice=10 \
  --setenv=GOGC=20 --setenv=GOMEMLIMIT=14GiB --setenv=JOBS=12 --setenv=VARIANT=user \
  bash /data/AuroraAOSP/scripts/build-voltage-waffle.sh
```

日志：`logs/voltage-waffle-user-<时间>.log`，退出码写入同名 `.exit`。

### 4.1 AuroraLynx recovery 版 OTA

在 5.1 的标准 recovery OTA 之后，又把 AuroraLynx（Skyward）编入 recovery 并重出 OTA：

- `patches/uwu/skyward/build-make.patch` 按当前 VoltageOS 17
  `build/make` 现场重定位。原 uwu 基线的 hunk 在
  `INSTALLED_KERNEL_TARGET` 附近上下文不匹配；新补丁把
  `skyward_recovery_stamp` 的内核依赖块放在根目录定义之前，其余 Skyward
  规则保持不变。
- `system/core/init/selinux.cpp` 的 `init-permissive.patch` 仍可原样应用。
- 新增 `vendor/auroraos/skyward-devices/waffle.toml`（1440×3216、density 640、
  A/B、module sources、persist 挂载）与 `waffle.rc`（恢复模式设置
  `ro.boot.product.vendor.sku=pineapple`）。构建时使用
  `AURORA_SKYWARD_DEVICE_OVERRIDE=1`。
- `scripts/build-aurora-skyward.sh` 原先 `set -e` 包住
  `source build/envsetup.sh`，本机没有 ccache 时 `which ccache` 返回非 0，
  脚本会在 `lunch` 之前被误杀；已在该 `source` 前后临时关闭 `-e`。
- 新增入口 `scripts/build-voltage-waffle-skyward.sh`：检查产品/keybox 源文件，
  设置 `AURORA_SKYWARD_DEVICE_OVERRIDE=1`，调用
  `scripts/build-aurora-skyward.sh ... bacon`，由构建系统把 Skyward 的
  recovery ramdisk 写入 `recovery.img`、target_files 与最终 OTA。

```bash
sudo systemctl stop systemd-oomd systemd-oomd.socket
systemd-run --user --unit=waffle-skyward --collect \
  -p MemoryMax=infinity -p MemorySwapMax=infinity -p KillMode=none \
  -p OOMPolicy=continue -p Nice=10 \
  --setenv=JOBS=12 --setenv=VARIANT=user --setenv=GOGC=20 --setenv=GOMEMLIMIT=14GiB \
  bash /data/AuroraAOSP/scripts/build-voltage-waffle-skyward.sh
```

日志：`logs/voltage-waffle-skyward-user-<时间>.log`，退出码写入同名 `.exit`。

## 5. 构建结果

### 5.1 初次构建（标准 AOSP recovery，已被 5.2 覆盖）

- 构建命令：`mka bacon -j12`（`voltage_waffle-cp2a-user`，`MemoryMax` /
  `MemorySwapMax` 均不设限）；成功日志
  `logs/voltage-waffle-user-20261220-043930.log`，退出码 **0**（20136 steps，
  30m29s）。
- 当时产物：
  - `source-voltageos/out/target/product/waffle/voltage_waffle-ota.zip`
  - `source-voltageos/out/target/product/waffle/voltage-6.4-waffle-20261219-2109-UNOFFICIAL.zip`
  - 大小 **2,025,520,890 bytes**
  - SHA-256 **`a4f25707a105c980905c2d1169761c921cbaf7a3e051326819586b70e2a71e80`**
  - 说明：第二次带 AuroraLynx 的构建重写了 `voltage_waffle-ota.zip`，旧版本名
    与它是硬链接，因此上述 AOSP recovery OTA 已被本次构建覆盖。
- OTA metadata（`unzip -p … META-INF/com/android/metadata`）：
  - `ota-type=AB`
  - `pre-device=OP5929L1,OP595DL1`
  - `post-build=OnePlus/CPH2573IN/OP595DL1:16/BP2A.250605.015/U.R4T3.4f93090-29426eb-296fc63:user/release-keys`
  - `post-sdk-level=37`，`post-security-patch-level=2026-12-01`
- 系统属性（`system/build.prop`）：`ro.build.type=user`、
  `ro.build.tags=release-keys`、`ro.voltage.device=waffle`、
  `ro.build.id=CP2A.260605.016`。
- 验证：
  - `unzip -t voltage_waffle-ota.zip` 通过；
  - OTA cert 与 `vendor/voltage-priv/keys/testkey.x509.pem` 的 SHA-256 指纹一致
    （`64:19:65:15:…:27:1B`）；
  - `vendor/oneplus/waffle` 的 LFS 文件已实体化，产物 `odm/lib64/libcvface_api.so`
    为 56,118,536 bytes，`out/target/product/waffle/{system,vendor,odm,system_ext}`
    中未发现 `git-lfs.github.com/spec/v1` 指针；
  - `OplusMemc.apk`、`OplusLtpo.apk`、`KeyHandler.apk`、`LunarisDolby.apk`
    均在 `system_ext` 产物中；
  - `boot.img`、`vendor_boot.img`、`init_boot.img`、`dtbo.img`、`vbmeta*.img`
    以及 `waffle-*` DTBO 均已生成；内核 `Image` 为 35,711,488 bytes。
  - `target_files` 镜像集位于
    `out/target/product/waffle/obj/PACKAGING/target_files_intermediates/voltage_waffle-target_files/IMAGES/`。

### 5.2 AuroraLynx 版本（当前交付）

- 构建日志：`logs/voltage-waffle-skyward-user-20261220-095335.log`，退出码 **0**；
  `m bacon -j12` 部分 25m12s（ninja 16m26s / 188 steps）。Skyward 的
  cargo-ndk 构建命中了已有缓存。
- 当前产物：
  - `source-voltageos/out/target/product/waffle/voltage_waffle-ota.zip`
  - `source-voltageos/out/target/product/waffle/voltage-6.4-waffle-20261220-0218-UNOFFICIAL.zip`
  - 大小 **2,044,723,380 bytes**
  - SHA-256 **`dc8862fac526d38714585fc852eacbf9a37c58929b3c2691652e7de024441990`**
  - 稳定副本（避免后续构建覆盖）：
    `releases/waffle-auroralynx/voltage-6.4-waffle-20261220-0218-UNOFFICIAL-auroralynx.zip`
    及同目录 `SHA256SUMS`。
- recovery 验证：
  - `out/target/product/waffle/recovery/skyward-root/system/bin/recovery`
    为 12,558,320 bytes，SHA-256
    `23d0da9978fd37c6eb564a682f3318523f9f758a482df363ba72f90397d8797f`，
    含 `AuroraLynx` 字符串；
  - 同一 staging 中存在 `skyward/system-init`（1,039,192 bytes）、
    `skyward/device.toml`（waffle、1440×3216、density 640、A/B、persist）
    和 `system/etc/init/skyward-device.rc`（`ro.boot.product.vendor.sku=pineapple`）；
  - `out/target/product/waffle/recovery.img` 用 `unpack_bootimg` 解包后的
    LZ4 ramdisk 内，`system/bin/recovery` 与 staging 二进制 SHA-256 相同；
  - `target_files/…/IMAGES/recovery.img` 与 OTA 中提取的 recovery 一致；
    `check_ota_package_signature vendor/voltage-priv/keys/testkey.x509.pem
    voltage_waffle-ota.zip` 验证 whole-package 与 A/B payload 签名均通过；
    `ota_extractor -partitions recovery` 提取的 `recovery.img` SHA-256 为
    `292dce6382422491f4cd27790c3176035cfa606a5644aef27031ae5d5599da9d`，其
    ramdisk 内 `system/bin/recovery` 仍为
    `23d0da9978fd37c6eb564a682f3318523f9f758a482df363ba72f90397d8797f`，
    并含 `skyward/device.toml`、`skyward-device.rc`；
  - OTA `unzip -t` 通过，签名证书仍与 `vendor/voltage-priv/keys/testkey.x509.pem`
    一致，`ota-type=AB`、`pre-device=OP5929L1,OP595DL1` 未变。
- `build/make` 与 `system/core` 的 Skyward 补丁保留在源码树；未设置
  `AURORA_SKYWARD_OVERLAY` 时恢复为原 AOSP recovery 行为。

## 6. 未完成 / 待验证

- 尚未刷机：构建时没有 OnePlus 12 连接（`adb devices` / `fastboot devices` 均为空），
  未核对设备序列号/当前槽位。
- 未在真机验证开机、音频（Dolby）、相机、指纹、通话、NFC、告警滑块、
  MEMC/LTPO 等。
- AuroraLynx recovery 已编入 OTA，但尚未在 OnePlus 12 上刷入验证：恢复模式启动、
  `/data` 解密与挂载、触控、WLAN、MTP、VINTF SKU 服务发现、分区操作等均待实测。
- 该 OTA 使用本地 `testkey` 签名、UNOFFICIAL 构建；按项目约定刷写应走 fastbootd
  （`fastboot flash`，确认 `is-userspace: yes`），不要用 recovery sideload。
