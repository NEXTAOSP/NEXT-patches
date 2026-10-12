# Lunaris Launcher（AuroraAOSP 品牌）

| 项 | 内容 |
|----|------|
| 状态 | 已废弃默认路径（改用 `AURORA_VOLTAGE_LAUNCHER_POPUP`） |
| 日期 | 2026-08-23 |
| 开关 | `AURORA_LUNARIS_LAUNCHER=1` |
| 上游 | [Lunaris-AOSP/packages_apps_Launcher3](https://github.com/Lunaris-AOSP/packages_apps_Launcher3) `@ 17` |

## 1. 用户能看到什么

- 系统默认桌面为 **Lunaris 定制 Launcher3**（长按菜单分层、模糊、QuickSwitch 等）
- 应用名显示 **AuroraAOSP Launcher**（中文：**AuroraAOSP 桌面**）
- 包名仍为 `com.android.launcher3`（与 QuickStep / 默认 Home 兼容）

## 2. 为何不用 Voltage 自带 Launcher3

Voltage 17 的 Launcher3 偏 AOSP + Voltage 定制，长按菜单走 **Compose expandable menu**（与 Voltage 同款扁平 UI）。Lunaris **16.2** 使用传统 View 分层菜单 + `BackgroundBlurDrawable` 模糊；Lunaris `@17` 分支已跟进上游 Compose 菜单，**不再自带 popup 模糊**。

Plasma 在 Lunaris `@17` 源码上额外打补丁（`apply_aurora_lunaris_popup.py`）：

1. 关闭 `expandableLongPressMenu` → 恢复分层 View 菜单  
2. 从 Lunaris 16.2 移植 `QuickstepBackgroundBlurHelper` popup 模糊  
3. 编译前禁用 `vendor/voltage/overlay/common/packages/apps/Launcher3`（Voltage 主题 icon / 资源会盖掉 Lunaris UI）

**仅热推 APK 不够**：菜单逻辑与 overlay 资源都编进 APK，需按下方步骤重编 `Launcher3QuickStep` 后再刷/热推。

## 3. 真相源

| 路径 | 角色 |
|------|------|
| `scripts/fetch-lunaris-launcher.sh` | 拉取/更新 `vendor/auroraos/launcher3/lunaris-tree` |
| `scripts/apply-aurora-lunaris-launcher.sh` | rsync 到 `source/packages/apps/Launcher3` |
| `vendor/auroraos/launcher3/patches/apply_aurora_lunaris_popup.py` | 关闭 Compose 长按菜单、恢复 Lunaris 16.x 分层模糊 popup |
| `vendor/auroraos/launcher3/patches/apply_aurora_launcher_branding.py` | 应用名 + Lunaris→Plasma 文案 |
| `vendor/auroraos/launcher3/branding/res/**` | `AuroraAOSP Launcher` 字符串 overlay |

## 4. 与其它 Launcher 开关

- **`AURORA_LUNARIS_LAUNCHER=1`** 时会在 apply 链末尾**整包替换** Launcher3；不要与 `LAUNCHER_AVIUM_*` 同时开（Avium 补丁针对 Voltage 树）。
- `AURORA_LAUNCHER_MISC=1` 仍会覆盖部分 Launcher 资源；若冲突，优先 Lunaris 桌面，Misc 仅保留 PSA 等无害项（apply 脚本已单独合并 PSA）。
- 长按菜单要 Lunaris 风格时，务必 **`LAUNCHER_AVIUM_*=0`** 且 **`LAUNCHER_THEMED_ICON_*=0`**，避免 Voltage/Avium 资源叠加。

## 5. 验证

```bash
bash scripts/fetch-lunaris-launcher.sh
SOURCE_DIR=source bash scripts/apply-aurora-lunaris-launcher.sh
# 编桌面
cd source && source build/envsetup.sh && lunch voltage_cerro-userdebug
m Launcher3QuickStep -j$(nproc)
```

刷机后：长按图标应出现 Lunaris 风格分层菜单 + 背景模糊；设置 → 应用 → 桌面名称应为 **AuroraAOSP Launcher**。

热推测试：

```bash
bash scripts/hotpush-launcher.sh
```

若菜单仍是 Voltage 扁平 Compose 样式，说明 APK 是旧编译产物或未跑 `apply_aurora_lunaris_popup.py`，需重编后再推。
