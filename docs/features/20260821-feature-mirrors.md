# 功能源码镜像（移植仓）— 2026-08-21

> **目标**：先把上游与依赖拉全，方便快速移植进 AuroraAOSP；**本阶段不编译**。  
> **根目录**：`reference/feature-mirrors/`（Avium 主仓仍用 `vendor/aviumui/`）。  
> **代理**：`scripts/proxy-env.sh`（FlClash `127.0.0.1:7890`）。

## 1. 你点名的功能 ↔ 上游

| 功能 | 上游 | 本机路径 | 关键依赖 |
|------|------|----------|----------|
| uwu **应用跳转提示窗** AppJump | [uwuAOSP](https://github.com/uwuAOSP) `platform_frameworks_base` @ `uwu-16.2` | `reference/feature-mirrors/uwuaosp/frameworks/base`（`AppJumpPromptActivity` / `AppJumpBlockPolicy`） | `vendor/custom`、`uwuSettingsExt`；Artist 已有 `vendor/auroraos/appjump/` + `apply-aurora-appjump.sh` |
| Avium **桌面侧滑开应用** EdgeSwipe | [AviumUI](https://github.com/AviumUI) `android_packages_apps_Launcher3` | `vendor/aviumui/android_packages_apps_Launcher3/.../EdgeSwipeController.java` | Artist **改良版**已在 `vendor/auroraos/launcher3/src/org/avium/launcher/`（`EdgeSwipeController` / `EdgeSwipeSettings` / AppIndex） |
| Avium **绝招** | AviumUI `android_packages_apps_FeatureSettings` | `vendor/aviumui/android_packages_apps_FeatureSettings` | `Settings`、`SystemUIEX`、`AviumLyricBarCore`、`AviumLockscreenEdit`、`DepthWallpaperHelper`、`frameworks_base`、`blurview`…（见 `fetch-avium-settings-suite.sh`） |
| Avium **便利建议** | `AviumUseful` / `ExthmUseful` | `vendor/aviumui/android_packages_apps_{Avium,Exthm}Useful` | 同上 settings suite |
| Avium **轻量小窗** | `AviumSystemUIEX` + `AviumFreeWindow` + `BubbleExt` | `vendor/aviumui/` + `reference/feature-mirrors/avium-four/` | `docs/features/20260830-avium-four-settings.md` |
| Avium **优化配置文件** | Lineage `devicesettings` 字符串 + 设备树 parts | `android_packages_resources_devicesettings`；对照 `xiaomi-sm8550-common/parts` | cerro 不能照搬小米 sysfs |
| InfinityX **QS 面板自定义** | [ProjectInfinity-X](https://github.com/ProjectInfinity-X) + gitea LFS `frameworks_base` @ `16` | `reference/feature-mirrors/infinityx/frameworks_base/.../qs/panels` | `Settings`、`InfinitySuite`、`vendor_infinity`、`frameworks_libs_systemui`、`custom-sdk`；Artist 已有 `vendor/auroraos/systemui` + `apply-aurora-qs-infinity.sh` |
| InfinityX **灵动岛** AxDynamicBar | 同上 `.../systemui/axdynamicbar` | `reference/feature-mirrors/infinityx/frameworks_base/.../axdynamicbar` | 同源 Settings/Suite；可对照 AxionAOSP `android_frameworks_base`（`lineage-23.2`） |

## 2. 下载脚本

| 脚本 | 作用 |
|------|------|
| `scripts/clone-uwuaosp.sh` | uwu 全套（`UWUAOSP_ROOT` 可指到 `feature-mirrors/uwuaosp`） |
| `scripts/fetch-aviumui.sh` / `fetch-avium-settings-suite.sh` | Avium 绝招/便利建议/桌面等 |
| `scripts/fetch-infinityx-feature-mirrors.sh` | InfinityX QS/岛镜像；**gitea** 需 `GIT_SSL_NO_VERIFY=1` / `git -c http.sslVerify=false` |

## 3. 旧版 AuroraAOSP vs Lunaris（证据：`vendor/auroraos` + toggles，完整备份已丢）

相对纯 `source-lunaris`，旧 Artist / 当前 AuroraOS 层**多出来、需开源对照**的主要块：

| Artist 多出的能力 | 建议对照开源 | 本机 / 镜像 |
|-------------------|--------------|-------------|
| AppJump | uwuAOSP frameworks_base | `feature-mirrors/uwuaosp` |
| Avium 锁屏歌词 / UDFPS / EdgeSwipe / AppIndex | AviumUI Launcher3 + FeatureSettings + LyricBar | `vendor/aviumui` + `vendor/auroraos/{avium,launcher3}` |
| Infinity QS Compose / 亮度 | ProjectInfinity-X frameworks_base | `feature-mirrors/infinityx` + `vendor/auroraos/systemui` |
| AxDynamicBar 灵动岛设置联动 | InfinityX / AxionAOSP | `feature-mirrors/infinityx` + `feature-mirrors/axionaosp` |
| Personalizations | AxionAOSP `android_packages_apps_Personalizations` | 拉取中 → `feature-mirrors/axionaosp/Personalizations` |
| LMO 自由窗 / 侧栏 | InfinityX / Axion `LMOFreeform` | `packages_apps_LMOFreeform`（IX/Axion） |
| Oxygen 扁平铃声、ROM hide、Gboard 默认、OP12 SF/perf、相机 A16 | 多为 Artist 自有 / 设备树 | `vendor/auroraos/`、`docs/features/20260820-cerro-device-opt.md` |
| Singularity 换皮 | Lunaris 已有 Singularity；Artist 做 rebrand | `AURORA_SINGULARITY_REBRAND` |

**说明**：两边都有的（勿当「多出来」）— Lunaris `axdynamicbar`、LMOFreeform 基线、scrim/省电等；Artist 策略是 Infinity QS 叠上去再 `RESTORE_LUNARIS_SYSTEMUI`。

## 4. 验收清单（拉完后）

```bash
# AppJump
test -f reference/feature-mirrors/uwuaosp/frameworks/base/core/java/com/android/internal/app/AppJumpPromptActivity.java
# EdgeSwipe + 绝招/便利建议
test -f vendor/aviumui/android_packages_apps_Launcher3/src/org/avium/launcher/EdgeSwipeController.java
test -d vendor/aviumui/android_packages_apps_FeatureSettings
test -d vendor/aviumui/android_packages_apps_AviumUseful
# QS + 岛
test -d reference/feature-mirrors/infinityx/frameworks_base/packages/SystemUI/src/com/android/systemui/qs/panels
test -d reference/feature-mirrors/infinityx/frameworks_base/packages/SystemUI/src/com/android/systemui/axdynamicbar
```

状态日志：`/tmp/fetch-uwuaosp.log`、`/tmp/fetch-avium*.log`、`/tmp/fetch-infinityx*.log`、`/tmp/fetch-axion*.log`。

## 5. 交接状态（2026-08-21 ~02:45，AuroraAOSP agent）

| 项 | 状态 |
|----|------|
| InfinityX `frameworks_base` QS + axdynamicbar | OK（~2G） |
| Avium EdgeSwipe / FeatureSettings / Useful | OK（`vendor/aviumui`） |
| Axion Personalizations | OK |
| uwu `frameworks/base`（AppJump） | **OK**（depth-1 `uwu-16.2`；含 `AppJumpPromptActivity`） |
| InfinityX Settings / Launcher3 | OK（Settings `7a5184d` ~230M；Launcher3 `e063d3e` ~89M） |
| InfinityX Suite / vendor_* / custom-sdk / LMO 等 | **OK**（`failed=0`，合计 ~2.6G；`/tmp/fetch-infinityx-deps-retry.log`） |
| Axion LMOFreeform | Axion `lineage-23.2` 无此分支；已用 InfinityX `packages_apps_LMOFreeform`（`2defa59`）作对照 |
| 编译 | **本阶段不做** |

续拉：`bash scripts/fetch-infinityx-feature-mirrors.sh`；uwu：在仓库根执行 `git clone --depth 1 -b uwu-16.2 … reference/feature-mirrors/uwuaosp/frameworks/base`（**勿**在目标目录内 `rm -rf .`）。
