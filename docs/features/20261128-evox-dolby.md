# EvolutionX 杜比全景声与杜比视界完整接入

更新：2026-11-28。

## 目的

在 AuroraAOSP（uwuAOSP 17.0 基线）中完整集成 EvolutionX 的杜比（Dolby Atmos / Dolby Spatial Audio / Dolby Codec2 / Dolby Vision）能力，以及配套的 Material 3 Compose 配置应用（`XiaomiDolby` / `org.lunaris.dolby`，支持桌面图标、设置-声音入口、快捷设置磁贴、多频段交互式均衡器、AutoEQ、分应用音效配置、分设备音效记忆与预设导入导出）。

## 上游来源与分支选择

- 上游仓库：`https://github.com/Evolution-X-Devices/hardware_dolby.git`
- 采用分支：`cnb`（commit `8b67465daacac71adf2bcd21e8cc6a43dcc1eaa2`）
- 分支核对说明：
  - `reference/upstreams/evox/hardware-dolby` 当前检出的是 `cnb-aidl` 分支（对应 AIDL Audio Effect HAL V2 的 `libhwdapaidl.so` / `libdlbvolaidl.so` 等）。
  - 当前目标机型 `uwu_cerro`（`device/nubia/sm8650-common`）使用 HIDL 音频栈（`android.hardware.audio@7.1-impl` + `android.hardware.audio.effect@7.0-impl`），需要导出了 `AELI` 符号的 HIDL SoundFX 库（`libswdap.so`、`libhwdap.so`、`libdlbvol.so`、`libswgamedap.so`、`libswvqe.so`、`libswspatializer.so`）。
  - `cnb` 分支同时提供匹配的 HIDL Dolby HAL / SoundFX / Codec2 / Vision 二进制与同款现代 Compose `XiaomiDolby` 配置应用。

## 接入方式与文件清单

1. **版本化源码与重放脚本**
   - 源码真相源：`vendor/auroraos/dolby/`（包含完整 `hardware_dolby` `cnb` 内容，以及以下 AuroraAOSP 补充项）
   - 重放脚本：`scripts/prepare-uwu-dolby.sh`（将 `vendor/auroraos/dolby/` 同步到 `source/hardware/dolby/`，带 `uwu-build.lock` 保护）
2. **简体中文本地化**
   - 新增 `vendor/auroraos/dolby/dolby/res/values-zh-rCN/strings.xml`，完整覆盖 `XiaomiDolby` 配置应用全部 216 行字符串。
3. **VINTF 清单与框架兼容矩阵**
   - 新增设备 VINTF 片段并在 `Android.bp` 中通过 `vintf_fragments` 挂载到对应预编译 HAL 二进制（安装至 `/vendor/etc/vintf/manifest/`）：
     - `vendor.dolby.hardware.dms@2.0-service.xml`（`vendor.dolby.hardware.dms@2.0::IDms/default`）
     - `vendor.dolby.media.c2@1.0-service.xml`（`android.hardware.media.c2@1.0::IComponentStore/default1`）
     - `vendor.dolby.media.c2.xml`（`android.hardware.media.c2@1.0::IComponentStore/dolby`）
   - 新增 `configs/compatibility_matrix_dolby.xml` 并通过 `DEVICE_FRAMEWORK_COMPATIBILITY_MATRIX_FILE +=` 注册。
4. **设备树与编解码器接线（`cerro` / `sm8650-common`）**
   - `source/device/nubia/sm8650-common/common.mk`：追加 `$(call inherit-product-if-exists, hardware/dolby/dolby.mk)`。
   - `source/device/nubia/sm8650-common/audio/audio_effects.xml`：
     - 修正 `spatializer` UUID 为 `libswspatializer.so` 实际二进制内嵌的 `ccd4cf09-a79d-46c2-9aae-06a1698d6c8f`。
     - 在 `<postprocess><stream type="music">` 中启用 `<apply effect="dlb_music_listener"/>`。
   - `source/vendor/nubia/sm8650-common/proprietary/vendor/etc/media_codecs_pineapple.xml`：引入 `<Include href="media_codecs_dolby_audio.xml" />`。

## 配置应用入口

- 包名：`org.lunaris.dolby`（模块名 `XiaomiDolby`，安装于 `system_ext/priv-app`，`platform` 签名，`sharedUserId="android.uid.system"`，自动替代 `MusicFX` / `AudioFX`）
- 入口：
  - 桌面应用图标（`杜比全景声` / `Dolby Atmos`）
  - 系统设置 → 声音与振动（通过 `IA_SETTINGS` + `com.android.settings.category.ia.sound` 动态注入）
  - 快捷设置（QS）磁贴（`DolbyTileService`）
  - 媒体播放器音效控制面板（`DISPLAY_AUDIO_EFFECT_CONTROL_PANEL`）

## 验收状态

- 编译验证：已通过（`aurora-uwu-build-20261128-114356-405170.service`，exit 0，`uwu_cerro-cp2a-userdebug`）：
  - `XiaomiDolby`（`system_ext/priv-app/XiaomiDolby/XiaomiDolby.apk`，9.2 MB）
  - `DolbyFrameworksResCommon`、`libshim_dolby`、`libcodec2_hidl_shim.vendor`、`init.dolby.rc`
  - `vendor.dolby.hardware.dms@2.0-service`、`vendor.dolby.media.c2@1.0-service`、`dolbycodec2`
  - `libswdap`、`libhwdap`、`libdlbvol`、`libswgamedap`、`libswvqe`、`libswspatializer`
  - `sepolicy_tests`（全部通过）
- 2026-11-29 首次四分区真机更新已完成，发现下述 DMS 策略与 Dolby Vision 崩溃问题。音效切换、均衡器、空间音频、耳机及扬声器的真机验收待修复构建部署后进行。

## 2026-11-29 Cerro 音频恢复与视频兼容性

- 四分区更新后，旧 `odm` 的预编译策略仍与 system、system_ext、product 的三个策略摘要匹配。设备实际载入的策略没有 `hal_dms_default`，但新 vendor 的 CIL 已有该域与音频 HAL 的访问规则。构建和部署这次 Dolby 更新时，`vendor` 与 `odm` 必须使用同一批镜像。改变 vendor 策略后也应检查预编译策略的实际归属分区。
- 导入的 Dolby Vision 视频服务 `dolbycodec2` 在当前 Cerro 栈上触发 CFI 中止和空指针崩溃。产品已撤下该服务、init 定义、配套视频库、视频 Codec2 注册和该服务对应的兼容矩阵实例。保留 DMS、Atmos 配置应用、HIDL 音效和 AC-3/E-AC-3 音频 Codec2。
- 重放 `scripts/prepare-uwu-dolby.sh` 后构建 `vendorimage odmimage`。部署前检查新 ODM 预编译策略包含 DMS 域，新 vendor 镜像不含 `dolbycodec2` 与对应 init 定义。真机在 Enforcing 下检查 DMS/default 与音频 Codec2/default1 注册，并试听扬声器和耳机的音效启用、关闭及切换。
- 真机部署：同批 `system_ext`、`vendor`、`odm` 已刷入 Cerro B 槽，保留数据，启动完成。Enforcing 下 DMS/default 与音频 Codec2/default1 均已注册。音频 Codec2 首次启动连续两次 SIGSEGV，第三次启动后本次观察期间 PID 保持不变，仍需复测冷启动及实际播放。原 Dolby Vision 服务已从设备移除。日志见 `logs/device-20261129/dolby-alive-postboot*.txt`。

### Cerro Pregain 的 Stagefright 兼容层

在音频 HAL 同时加载两版 Stagefright 时，Pregain 的旧版对象曾进入新版的 `AHandler::deliverMessage`。该函数把偏移 `0x60` 当作锁，Pregain 的构造器在该位置存的是 looper 指针。App 关闭 DAP 无法解除音乐流自动后处理持有的原生线程。

`scripts/prepare-uwu-dolby.sh` 使用 patchelf 修改 SONAME/NEEDED，使用 Python pyelftools 从 uwu 的 v33 ARM64 库生成 Dolby 专用符号并同步重写其直接调用者。保持 ELF 的动态符号索引不变，以保留 Android APS2 重定位，并验证哈希表、代码及重定位。先在临时目录验证，再同步到构建树。保留音乐流后处理、DAP 和空间音频的设备配置。真机应核对 Pregain 线程栈的库名、开关两态的 CPU 采样，以及播放和停止后的负载。

Cerro B 槽真机在 DAP 开、关两态完成扬声器 PCM 播放。Pregain 快照均为 0%，调用栈在私有 v33 ALooper 条件变量等待。E-AC-3 独立解码器能输出 PCM，但关闭编解码器后 Dolby Codec2 HAL 的 Component 析构命中 CFI，服务重启，未验收为稳定。耳机尚未测试。

### Dolby Audio Codec2 服务源码化修复（启动 SIGSEGV 与关闭 CFI 崩溃）

- **根因（两类崩溃同源）**：
  - 预编译的 Android 13 `vendor.dolby.media.c2@1.0-service` 二进制在 `main()` 中按旧版大小（`0x108` 字节）`operator new` 分配 `android::hardware::media::c2::V1_0::utils::ComponentStore`，并传给 Android 17 的 `libcodec2_hidl@1.0.so` 构造与析构。
  - 跨版本对象大小与虚基类 `RefBase` 偏移失配导致：① 冷启动注册阶段 `RefBase::incStrong()` 解引用 `mRefs + 4`（`fault addr 0x4`）触发 `SIGSEGV`；② 关闭编解码器时 `Component::~Component()` 析构 `sp<ComponentStore> mStore`（`StrongPointer.h:305`）触发 `libcodec2_hidl@1.0.so` 的 `__cfi_check_fail`（`SIGTRAP`）。
- **修复**：
  - 在 `vendor/auroraos/dolby/c2service/service.cpp` 以约 40 行源码重写 `vendor.dolby.media.c2@1.0-service`（调用 `libcodec2_store_dolby.so` 的 `android::GetCodec2DolbyComponentStore()` 并注册 `V1_0::utils::ComponentStore` 为 `default1`），在 `vendor/auroraos/dolby/Android.bp` 改为 `cc_binary` 随当前 Android 17 树编译，保留 `vintf_fragments` 与 `frameworks/av` 的完整 CFI 保护。
- **Cerro B 槽实机复测（2026-11-29，`Enforcing`，日志见 `logs/device-20261129/dolby-c2fix/`）**：
  - 冷启动：`vendor.dolby.media.c2@1.0-service`（SHA-256 `fc5f0686...`）与 `vendor.dolby.hardware.dms@2.0-service` 均一次拉起（PID `1495` / `1494`），`lshal` 均正常在线，`logcat -b crash` 为空。
  - E-AC-3 / AC-3 连续解码与关闭：通过 `c2.dolby.eac3.decoder` 连续执行 3 轮 E-AC-3 + AC-3 解码（每轮均输出 `92160` 字节 PCM）并 `stop()` + `release()`，全程 `vendor.dolby.media.c2@1.0-service` PID 维持 `1495` 不变，`logcat -b crash` 为 0 字节，冷启动 `SIGSEGV` 与关闭 CFI `SIGTRAP` 均已消除。
  - 仍待补测：耳机/蓝牙设备下的杜比全景声与空间音频实听验收。
