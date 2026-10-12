# Avium 万象时钟 + Alive AOD（Voltage 17 / cerro）

## 状态

已接入（`AURORA_AVIUM=1` + `AURORA_AVIUM_LOCKSCREEN=1`）。真相源在 `vendor/auroraos/avium/systemui/`，经 `apply_avium_systemui.py` 重放到 `source/`。

## 开关

| 变量 | 默认 | 作用 |
|------|------|------|
| `AURORA_AVIUM` | 1 | 同步 Avium 应用与 framework/SystemUI apply 链 |
| `AURORA_AVIUM_LOCKSCREEN` | 1 | 万象时钟、`org/avium` SystemUI、AOD Doze 部件、锁屏蓝图 |

## 真相源路径

| 路径 | 内容 |
|------|------|
| `vendor/auroraos/avium/systemui/src/org/avium/` | 锁屏时钟、AOD（`AviumAodController` / `DozePart` / `ShakeSensor`）、DI |
| `vendor/auroraos/avium/systemui/blueprints/` | Voltage 安全 `DefaultKeyguardBlueprint` / `SplitShadeKeyguardBlueprint` |
| `vendor/auroraos/avium/snippets/systemui/NotificationIconsSection.kt` | 胶囊通知（`BUCKET_SILENT` 过滤） |
| `vendor/auroraos/avium/patches/apply_avium_systemui.py` | SystemUI 集成（NPVC、Doze、ReferenceSysUIComponent） |
| `vendor/auroraos/avium/patches/apply_avium_framework.py` | `Settings.Secure.AVIUM_AOD_*` |
| `vendor/auroraos/avium/settings/` | FeatureSettings AOD 开关片段 |
| `vendor/auroraos/product/avium.mk` | 预置 `persist.avium.clkscr.en=1`、AviumLockscreenEdit |
| `vendor/auroraos/product/lockscreen_store.mk` | `PRODUCT_COPY_FILES` → `system_ext/media/lockscreen/*.zip` |
| `vendor/auroraos/product/lockscreen-themes/` | HTML 主题 zip 暂存（由 apply 从 `vendor/aviumui/AviumLockscreenStore/lockscreen-product` 同步；**勿**把整棵 `vendor/aviumui` 链进 `source/vendor`） |

## 属性名（必读）

FeatureSettings / `apply_avium_apps.py` 因 `PROP_NAME_MAX` 把长键缩短为：

| 短键（机上实际写入） | 长键（上游 AviumUI 遗留） |
|------|------|
| `persist.avium.clkscr.en` | `persist.avium.customlockscreen.enable` |
| `persist.avium.clkscr.type` | `persist.avium.customlockscreen.type` |
| `persist.avium.clkscr.color` / `.hour` / `.min` … | `…color` / `…hour.color` / `…minute.color` … |

SystemUI **必须**经 `CustomLockscreenSettings` 优先读短键、legacy 回退。只读长键时 `isEnabled()=false`，锁屏/AOD 会静默退回 AOSP 原版时钟（看起来像“没装万象”）。

## 功能要点

1. **万象时钟**：`CustomLockscreenClockManager`（含 `setNotificationCapsuleView` / `handleCapsuleTouch` / `expandLockscreenShade`）、`CustomClockSection`、`AviumLockscreenEdit` + `system_ext/media/lockscreen/*.zip`。
2. **胶囊通知**：`NotificationIconsSection` 注册到蓝图；原生 NSSL / AOD 图标区在自定义时钟开启时从 blueprint 剔除；`NotificationPanelViewController` 折叠锁屏时隐藏通知卡片。**解锁或 shade 打开时必须恢复** `setMaxAlphaForKeyguard(1)` + `VISIBLE` + `alpha`（只恢复 KEYGUARD/SHADE_LOCKED 会让横屏分栏右侧一直透明，见 TROUBLESHOOTING 2026-09-28）。
3. **Alive AOD**：`AviumAodDozePart` 注入 `DozeModule`；`DozeParameters.getAlwaysOn()` 经 `AviumAodController`（时段 + 摇一摇约 10s）；Secure 键见 framework 补丁。
4. **Dynamic Bar**：自定义时钟开启时 blueprint 不添加 `AxDynamicBarKeyguardChipSection`（需 `AURORA_ALPHADROID_PERSONALIZATIONS=1` 才有该类；与万象时钟互斥显示）。

## Apply 顺序

`apply-cerro-lunaris-build.sh`：`AURORA_AVIUM`（含 lockscreen）→ `AURORA_ALPHADROID`（Dynamic Bar）。勿在 apply 中用上游 Avium 整文件覆盖 Voltage 蓝图。

```bash
export AURORA_AVIUM_LOCKSCREEN=1
bash scripts/apply-aurora-avium.sh
# 或
bash scripts/apply-all.sh
```

## 验证（无需 bacon）

```bash
# 1. 补丁重放
AURORA_AVIUM_LOCKSCREEN=1 bash scripts/apply-aurora-avium.sh

# 2. 关键产物
test -f source/frameworks/base/packages/SystemUI/src/org/avium/systemui/aod/AviumAodController.kt
grep -q handleCapsuleTouch source/frameworks/base/packages/SystemUI/src/com/android/systemui/shade/NotificationPanelViewController.java
grep -q AviumSystemUIModule source/frameworks/base/packages/SystemUI/application/src/com/android/systemui/dagger/ReferenceSysUIComponent.java
grep -q AVIUM_AOD_SHAKE_ENABLED source/frameworks/base/core/java/android/provider/Settings.java

# 3. 编译 SystemUI-core（可选）
cd source && source build/envsetup.sh && lunch voltage_cerro-userdebug
m SystemUI-core -j$(nproc)
```

## 机上验证

- 设置 → FeatureSettings → 锁屏：万象时钟、AOD 时段、摇一摇息屏。
- 锁屏：自定义时钟 + 左下胶囊（非 silent 通知图标）；下拉通知栏展开 NSSL。
- AOD：开启系统息屏显示 + 摇一摇开关；灭屏后摇动，AOD 约 10s。
- Dynamic Bar 与万象时钟不应同时叠在锁屏中央。

**验证注意**：AOSP 默认锁屏大时钟 ≠ 万象样式。`clkscr.type=11`（果果 type1）数字 PNG 很像系统大时钟，**必须**用 `uiautomator dump` 确认时钟区是 `ImageView` 阵列 + log `AVIUM_BLUEPRINT: custom lockscreen enabled`，不能只看截图像不像。

**2026-09-28**：根因是 SystemUI 未读 `clkscr.*`（已修）。刷机后 cerro 上 `persist.avium.clkscr.en=true`/`type=11` 时 blueprint 走自定义路径，锁屏为 Guoguo + 左下胶囊。

## Voltage 17 注意

- **状态栏歌词**：不走已删除的 `CollapsedStatusBarFragment` / `status_bar_lyric` 内嵌，预置应用 **`AviumLyricBarCore`**（`status_bar_show_lyric`）。
- **锁屏去暗**：`persist.avium.lockscreendim` → `ScrimController`（Voltage17 无 `KEYGUARD_SCRIM_TRANSPARENT`）。
- **应用启动关传感器**：`RootWindowContainer` → `ATMS.checkAppIsOpening`（`sendSleepTransition()` 无参签名）。
- **ThemeEngine 改图标后软重启 SystemUI**：须与 QS null-guard 同刷，否则 Avium 锁屏 clipping 会在 QS 未 attach 时 NPE（见 `docs/TROUBLESHOOTING.md` 2026-10-03）。

## 相关

- [`20260830-avium-four-settings.md`](20260830-avium-four-settings.md)
- [`20260906-alphadroid-personalizations.md`](20260906-alphadroid-personalizations.md)
