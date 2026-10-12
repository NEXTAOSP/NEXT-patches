# Axion / Rising 功能桌面（主线）

| 项 | 内容 |
|----|------|
| 状态 | 树已备好 / **编译阻塞**（默认开关关） |
| 日期 | 2026-09-30 |
| 开关 | `AURORA_AXION_LAUNCHER=0`（勿开到编不过） |
| 上游基线 | VoltageOS 17 `source/` + 整包替换 |
| 来源 | [RisingOS-Revived/android_packages_apps_Launcher3](https://github.com/RisingOS-Revived/android_packages_apps_Launcher3) `@ sixteen`（对照功能集；AxionAOSP 本体可选 Lawnchair） |

## 1. 用户能看到什么

- 系统默认桌面为 **Rising 功能 Launcher3**（底栏音乐/主题图标、抽屉键盘、天气源、内置小部件、Quickspace 等）
- 应用名 **AuroraAOSP Launcher**
- 包名仍为 `com.android.launcher3`
- 保留 Artist 侧滑应用索引（`LAUNCHER_AVIUM_INDEX=1`）

## 2. 为什么整包换

逐项移植 Rising 功能成本高、易漏；整包换桌面后用 EdgeSwipe 补丁叠我们独有侧滑。Voltage 桌面整树备份，可随时切回。

## 3. 真相源与脚本

| 路径 | 角色 |
|------|------|
| `vendor/auroraos/launcher3/axion-tree/` | Rising Launcher3 真相源（gitignore；`fetch-axion-launcher.sh`） |
| `vendor/auroraos/launcher3/voltage-tree/` | 旧 Voltage/Plasma 桌面备份（首次 apply 自动生成） |
| `scripts/fetch-axion-launcher.sh` | 从 reference 或 GitHub 拉取 axion-tree |
| `scripts/apply-aurora-axion-launcher.sh` | rsync 到 `source/packages/apps/Launcher3` + 关 Voltage overlay |
| `scripts/restore-voltage-launcher.sh` | 从 voltage-tree 恢复；需同时 `AURORA_AXION_LAUNCHER=0` |
| `vendor/auroraos/launcher3/patches/disable_voltage_launcher_overlay.py` | 禁用 `vendor/voltage/.../Launcher3` overlay |
| `vendor/auroraos/launcher3/patches/patch_axion_launcher_minsdk.py` | Rising minSdk/targetSdk → 37（对齐 Voltage SettingsLib） |
| `vendor/auroraos/launcher3/patches/apply_avium_launcher_index.py` | EdgeSwipe（Voltage + Rising 双锚点） |

## 4. 互斥开关

| 开关 | Axion 开启时 |
|------|----------------|
| `AURORA_AXION_LAUNCHER` | **1（主线）** |
| `AURORA_VOLTAGE_LAUNCHER_POPUP` | 必须 0（apply 也会跳过） |
| `AURORA_LUNARIS_LAUNCHER` | 必须 0 |
| `LAUNCHER_AVIUM_INDEX` | **保持 1**（侧滑索引） |
| `LAUNCHER_AVIUM_FEATURES` | 保持 0 |
| `AURORA_LAUNCHER_BURNIN` | apply 会跳过（Rising 无 Voltage `StashedHandleViewController` 烧屏实现；待另迁） |

## 5. 验证

```bash
bash scripts/fetch-axion-launcher.sh
SOURCE_DIR=source bash scripts/apply-aurora-axion-launcher.sh
SOURCE_DIR=source python3 vendor/auroraos/launcher3/patches/apply_avium_launcher_index.py source
# 桌面含 EdgeSwipeController；应用名 AuroraAOSP Launcher
test -f source/packages/apps/Launcher3/.plasma-axion-launcher-applied
test -d vendor/auroraos/launcher3/voltage-tree
rg -n 'AuroraOS: AviumLauncherIndex' source/packages/apps/Launcher3/src/com/android/launcher3/Launcher.java
```

编译 / 刷机：

```bash
cd source && source build/envsetup.sh && lunch voltage_cerro-bp2a-userdebug
mka Launcher3QuickStep -j10
# fastbootd 刷 system_ext（或整包）；多设备先核对 serial
```

## 7. 当前阻塞（2026-09-30）

整包 Rising `@ sixteen` 在 Voltage 17 上编不过：框架 ABI（AppLock / OmniJaws 包名 / BubblePin / IDesktopMode / TISBinder / Dagger / **TaskbarUiState·TaskbarProfile**）与 Launcher 交叉依赖；Voltage 覆盖 TIS 会换成另一组错误。

**默认已关** `AURORA_AXION_LAUNCHER=0`。真相源仍在：

- `vendor/auroraos/launcher3/axion-tree/`（Rising）
- 真机当前：Voltage Launcher3 + EdgeSwipe（稳定）；Axion 改 **cherry-pick** 功能（Quickspace/小部件等）而非整包

见 `docs/TROUBLESHOOTING.md` 2026-10-01 条目。
- `vendor/auroraos/launcher3/voltage-tree/`（可编 Voltage 备份）

后续改 **按功能 cherry-pick**（底栏音乐、内置小部件等），不要再整包开默认。

Voltage + EdgeSwipe 已能 `mka Launcher3QuickStep`；刷机镜像：`.work/axion-launcher/system_ext-flash.img`（需设备在线后 fastbootd）。
