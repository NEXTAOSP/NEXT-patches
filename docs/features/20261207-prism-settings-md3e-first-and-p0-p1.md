# Prism 设置兼容层：Prism MD3E 优先验收与 P0/P1 施工单

> **日期**：2026-12-07  
> **状态**：设计已定，进入 P0；P1 真机验收待设备可用  
> **关联**：[20261204-prism-settings-compat-layer.md](20261204-prism-settings-compat-layer.md) · [20261205-aurora-system-proxy.md](20261205-aurora-system-proxy.md) · [20261112-qs-liquid-glass.md](20261112-qs-liquid-glass.md)  
> **基线**：uwuAOSP 17.0.184（AuroraAOSP rebrand 后），构建 `aurora_cerro-cp2a-userdebug`

---

## 1. 目标与范围

把设置兼容层从「代码已进产物」推进到「可重放 + 真机验收」，并确定测试门槛顺序：

1. **P0（收尾）**：修复 17.0.184 合并带来的 `SettingsFooter` 收集回归；恢复 uwu-sdk / Spa 补丁的可重放性并接入 apply 链路；加入 Prism MD3E QA 测试开关；编译门禁与文档记录。
2. **P1（真机）**：编译并成对刷入 `system` + `system_ext`（含最新 SystemUI 液态玻璃与 AuroraProxy），先在 **Prism MD3E** 下逐页确认无功能缺失、无 bug、可媲美原版，再切 **Metro** 验证跨拓扑。
3. 顺带更新液态玻璃与代理，方便用户在本轮镜像上直接测试。

不包含：阶段 3 的 XML `PreferenceFragmentCompat` 桥（另立设计）；新的主题拓扑；非设置类页面的兼容层扩展。

---

## 2. 测试策略：为什么先 Prism MD3E，再 Metro

### 2.1 两级门槛

| 门槛 | 渲染方式 | 目的 | 通过标准 |
|---|---|---|---|
| **G1：Prism MD3E** | 设置页仍由 Prism 引擎渲染，但使用引擎的 MD3E 基线配方（`BaselineMd3eArchetype`），色板/字体/圆角来自当前 `md3-expressive` 主题包 | 把变量压到最少：只比较「原生组件渲染」与「PrismHost 渲染」的差异 | 逐页对照原版 MD3E，功能/交互无缺失，无崩溃/错位/信息丢失，视觉可媲美 |
| **G2：Metro** | 切 `win10-metro`，走向枢轴 + 磁贴 + 动效 | 验证兼容层能把标准设置页真正转译成非默认拓扑 | G1 通过后，磁贴点击/图标/页脚/二级详情/返回全部正确 |

### 2.2 这样排序的原因

- MD3E 只有一套拓扑（BottomBar / FloatingCapsule + GroupedCards + Expressive controls），任何差异都能归因到 **PrismHost 渲染器或语义收集器**；Metro 会叠加枢轴、磁贴、动效、直角控件，一旦缺按钮分不清是兼容层丢节点还是主题拓扑问题。
- 兼容层的承诺是「默认主题零损失」。G1 是对这个承诺的直接验收；G1 不过，Metro 的结果没有解释力。
- 现有 12-04 验收只覆盖了「默认 MD3E 直通」和「Metro 变形」，缺少「Prism 自己渲染 MD3E」这一档——这是本轮补上的关键缺口。

### 2.3 如何得到「Prism MD3E」

**不新建主题包**（避免 pack 数据与代码基线漂移），改为加一个 **QA 专用强制宿主开关**：

- 键：`Settings.Secure` → `prism_settings_force_host`（int，`0` 关 / `1` 开，默认 `0`，无 UI 入口）。
- 开启且当前激活包是 `md3-expressive`（或未激活包）时：
  - 兼容层强制走 `PrismHost` 渲染；
  - archetype 固定为 `BaselineMd3eArchetype`，即引擎代码里的 MD3E 基线（`FloatingCapsule` + `GroupedCards` + `Expressive`）；
  - 色板、字体、圆角仍由主题包的 tokens/appearance 提供，与原版观感对齐。
- 关闭时恢复现行行为：基线包直通原生 MD3E，Metro 包走 PrismHost。
- 切换后重进页面生效（`SettingsTheme` 在 Activity 组合时读取；无需重启系统）。

这样同一套 tokens 下 A/B，只差「原生渲染 vs Prism 渲染」，差异可归因。

> **已知数据不一致（记录，不在本轮修）**：`md3-expressive` 包内 `archetype.json` 的 `shell` 是 `bottom_bar`，而代码 `BaselineMd3eArchetype` 用 `FloatingCapsule`；12-05 文档声称包已改为 `floating_capsule`，与实际文件不符。G1 强制使用代码基线，因此不受该漂移影响；G2 前再决定以哪边为准并同步。

---

## 3. 现状（2026-12-07 21:40 核对）

| 项 | 状态 |
|---|---|
| uwuCompose 兼容层（阶段 1） | 代码在 [SettingsScaffold.kt](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/widget/scaffold/SettingsScaffold.kt) / [PrismSettingsCompat.kt](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/framework/theme/PrismSettingsCompat.kt)；12-04 真机验收过；12-05 修过磁贴点击与图标 |
| Spa 兼容层（阶段 2） | [PrismSpaCompat.kt](../../source/frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/PrismSpaCompat.kt) 已在，12-07 `Settings.apk` 的 `classes3.dex` 可命中；仅在 `SpaLibGallery` 上看过浅/深两态，跨拓扑未证明 |
| XML 老页面（阶段 3） | 未开始 |
| 17.0.184 合并回归 | **`SettingsFooter(text)` 丢失收集钩子**（只在 `SettingsFooterLegacy` 上），`uwuSettingsExt` 多页页脚在 Prism 路径会消失 |
| 可重放 | `uwu-sdk-prism.patch` 反向校验失败且 `source/uwu-sdk` 有未合并 index；`series.json` 仍钉 17.0.182 revision；Spa 补丁未接入任何 apply 脚本 |
| 产物 | 12-07 18:56 `otapackage` 成功；但 `PrismLiquidGlass.kt` 19:41、`source/vendor/aurora-proxy` 20:45 均晚于该构建 → 必须重编 |
| 设备 | 本会话 `/dev/bus/usb` 不可见，网络 adb 端点离线；刷机需恢复 USB 访问或重新连上无线调试 |

---

## 4. P0 施工项（不依赖设备）

### 4.1 修复 `SettingsFooter` 收集回归

- 在 [SettingsFooter.kt:33](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/widget/ui/SettingsFooter.kt#L33) 的 `SettingsFooter(text, modifier, icon)` 内补：
  - `LocalPrismSettingsCollector.current` 非空时 `addInfo(title = text)` 并 `return`。
- 保留 `SettingsFooterLegacy(text)` 现有钩子（17.0.184 已把它并入同一文件）。
- 复查 `SettingsTopIntro`、`SettingsIllustrationHeader`、`SettingsStatusCard` 等说明类组件在 17.0.184 合并后钩子是否完整。
- 验收：`uwuSettingsExt` 使用 `SettingsFooter("...")` 的页面（如 `ExternalDesktopSettingsActivity`、`KeyAttestationSettingsActivity`、`CustomFontActivity`）在 Prism 路径能收集到 `PrismNode.Metric`。

### 4.2 加入 Prism MD3E QA 开关

两个组件库同步实现，共用一个 Secure 键：

| 文件 | 改动 |
|---|---|
| uwuCompose [SettingsTheme.kt](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/framework/theme/SettingsTheme.kt) | 读 `prism_settings_force_host`；force 且当前包为基线包时把 archetype 固定为 `BaselineMd3eArchetype`；提供 `LocalPrismSettingsForceHost` |
| uwuCompose [PrismSettingsCompat.kt](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/framework/theme/PrismSettingsCompat.kt) | `shouldDelegateToPrismHost(archetype, packId, forceHost)`：force 时直接 `true` |
| uwuCompose [SettingsScaffold.kt](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/widget/scaffold/SettingsScaffold.kt) | 取 force 值传入判定；force 时打一条 `PrismSettingsCompat` 日志便于 logcat 确认 |
| Spa [SettingsTheme.kt](../../source/frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/SettingsTheme.kt) | 同上，提供 `LocalPrismSpaForceHost` |
| Spa [PrismSpaCompat.kt](../../source/frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/PrismSpaCompat.kt) | `shouldDelegateSpaToPrismHost(archetype, packId, forceHost)` |
| Spa [RegularScaffold.kt](../../source/frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/scaffold/RegularScaffold.kt) / [HomeScaffold.kt](../../source/frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/scaffold/HomeScaffold.kt) | 传入 force；`HomeScaffold` 目前只传 archetype，需补 packId 或统一走自定义判定 |

- 使用方式（文档记录给测试）：
  ```bash
  adb shell settings put secure prism_settings_force_host 1   # Prism MD3E
  adb shell settings put secure prism_settings_force_host 0   # 原版 MD3E 直通
  ```
- 默认 `0`，不暴露 UI；仅用于验收与 A/B。

### 4.3 恢复可重放

1. 解决 `source/uwu-sdk` 的 `SettingsFooter.kt` 未合并索引（工作区已手解，确认后 `git add`）。
2. 以当前 `uwu-sdk` HEAD（`a3d3286`，17.0.184）重导 `patches/uwu/prism-system-apps/uwu-sdk-prism.patch`：
   - 只包含兼容层相关文件（`uwuCompose/Android.bp`、`AndroidManifest.xml`、`framework/theme/*`、`widget/*`），不要把 rebrand 的 `uwuComponentGallery` 字符串改动混入；
   - `git apply --check --reverse` 必须通过。
3. 更新 `prism-system-apps/series.json` 的 baseline/revision 到 17.0.184 各仓库 HEAD（`uwu-sdk`、`Settings`、`Kotj` 逐个核对）。
4. Spa 补丁：
   - 更新 `prism-spa-compat/series.json` 的 `frameworks/base` revision（当前 `4f0eb95`）；
   - 新增 `scripts/apply-uwu-prism-spa-compat.py`（照 `apply-uwu-prism-system-apps.py` 的 wrapper）；
   - 加进 [apply-uwu-prism-all.sh](../../scripts/apply-uwu-prism-all.sh) 的 apply 与 check 两段。
5. 全链路 `check --require-applied` 通过；`git apply --check --reverse` 双补丁通过。

### 4.4 编译门禁

- 后台执行（17.0.184 起 `uni` 已弃用，改用 `mio`）：`source build/envsetup.sh && lunch aurora_cerro-cp2a-userdebug && ./build/soong/bin/mio --plain -j10 uwuComposeSettingsLib SpaLib uwuSettingsExt Settings`，核对 `EXIT=0`。
- 产物校验：两个 APK 的 dex 命中 `PrismSettingsCompat` / `PrismSpaCompat`；`SpaLib.jar` 命中 `PrismSpaCompatKt`。

### 4.5 文档与排障

- 更新 [20261204-prism-settings-compat-layer.md](20261204-prism-settings-compat-layer.md)：补 17.0.184 re-baseline、footer 修复、QA 开关、阶段 2 真机状态。
- 往 [TROUBLESHOOTING.md](../TROUBLESHOOTING.md) 顶部加条目：17.0.184 合并 `SettingsFooterLegacy` 导致 Prism 收集钩子丢失，现象与修复。
- 本文件回填 P0 结果。

---

## 5. P1 构建、刷机与真机验收

### 5.1 构建

1. 确认 `PrismLiquidGlass.kt`（19:41 版）与 `source/vendor/aurora-proxy`（20:45 版）已同步。
2. 构建（17.0.184 起 `uni` 已弃用，用 `mio`/`meow`）：
   ```bash
   source build/envsetup.sh
   lunch aurora_cerro-cp2a-userdebug
   ./build/soong/bin/mio --plain -j10 SystemUI AuroraProxy
   ./build/soong/bin/mio --plain -j10 systemimage systemextimage
   ```
   （或直接 `otapackage`；本轮按用户要求编译对应分区。）
3. 产物核对：
   - `system_ext/priv-app/SystemUI/SystemUI.apk` 时间戳晚于 `PrismLiquidGlass.kt`；
   - `system_ext/priv-app/AuroraProxy/AuroraProxy.apk`、`aurora_proxy_daemon`、`aurora_proxy_core`、`aurora_proxy.rc` 均在；
   - `Settings.apk` / `uwuSettingsExt.apk` 含本轮兼容层代码。

### 5.2 刷机

- **成对刷入** `system` + `system_ext`（遵守 [TROUBLESHOOTING 2026-11-30](../TROUBLESHOOTING.md) 的资源 ID 错位教训）：
  ```bash
  adb reboot fastboot
  fastboot flash system system.img
  fastboot flash system_ext system_ext.img
  fastboot reboot
  ```
- 保留旧镜像备份；刷后先看 `boot_completed`、SystemUI/Settings 无崩溃循环，再进入验收。
- 设备恢复方式（本会话）：需要 USB 设备节点可见，或重新开启无线调试并确认 `adb connect <ip>:5555` 在线。

### 5.3 验收清单

**G1 — Prism MD3E（先做）**

- [ ] `prism_settings_force_host=1` 后，`Settings` 与 `uwuSettingsExt` 均由 PrismHost 渲染（logcat 标记 + 外观）。
- [ ] uwuSettingsExt：首页、`ExternalDesktopSettingsActivity`、`LockscreenWeatherSettingsActivity`、`CustomFontActivity`、`KeyAttestationSettingsActivity`。
- [ ] AOSP Settings：关于手机、应用、通知、网络、显示、声音至少六页。
- [ ] 组件逐项：Action 行（点击/副标题/右侧值/图标）、Switch（开/关/禁用）、MainSwitch 横幅、Checkbox、Radio、Slider（拖动与提交）、TopIntro、Footer、Section 分组。
- [ ] 交互：进入二级页、返回、对话框、搜索入口、滚动、按压反馈。
- [ ] 无信息丢失：页脚文案、副标题、右侧值、图标、分区标题。
- [ ] 无崩溃/ANR；`logcat` 无 `PrismSettings`/`PrismSpa` 异常。
- [ ] 与原版 MD3E 并排截图对照（同页、同语言、同深浅色、同字体缩放）。
- [ ] 关闭 `prism_settings_force_host` 后恢复原版 MD3E，无残留。

**G2 — Metro（G1 全过后）**

- [ ] 切 `win10-metro`，uwuSettingsExt 首页变枢轴 + 磁贴；Settings 页同步变形。
- [ ] 磁贴点按能切换开关；图标出现；页脚/说明仍在。
- [ ] 二级详情/返回/滚动/无障碍动作可用。
- [ ] 恢复 `md3-expressive` 后回到 G1 形态，无残留。

**附带项**

- [ ] 液态玻璃：锁屏时钟玻璃板、QS 玻璃板视觉与开关、`glass.json` 热重载；无崩溃。
- [ ] 代理：`aurora_proxy_daemon` running；App 内 `/v1/start` → running → `/v1/stop` 清理；Enforcing 下零新 AVC；ZeroTier 状态正常。

### 5.4 证据与记录

- 每页至少 1 张截图（G1 原版/Prism 对照各一张；G2 Metro 一张）；命名 `evidence-20261207-g1-*.png`。
- 失败项逐条记录页面、组件、复现步骤、logcat 关键行；不合入结果前不宣称通过。
- 回填本文件与兼容层文档。

---

## 6. 验收口径（Definition of Done）

1. **可重放**：17.0.184 干净基线下 `apply-uwu-prism-system-apps` 与 `apply-uwu-prism-spa-compat` 的 `check --require-applied` 通过、双补丁反向校验通过。**全栈 `apply-uwu-prism-all.sh` 目前仍被其余系列的过期 pin/补丁阻断（17.0.184 同步后普遍未更新），属独立债务，不在本轮范围。**
2. **可编译**：`uwuComposeSettingsLib`、`SpaLib`、`uwuSettingsExt`、`Settings`、`SystemUI`、`AuroraProxy`、`systemimage systemextimage` 全部 `EXIT=0`。
3. **可验收**：G1 清单全过 → G2 清单全过；失败项有记录与归因。
4. **有记录**：本文件、兼容层文档、TROUBLESHOOTING 同步更新。
5. **无回归**：关闭 QA 开关后行为与 12-04 验收一致；液态玻璃/代理既有功能不退化。

---

## 7. 风险与回退

| 风险 | 处理 |
|---|---|
| 强制宿主后 Prism 渲染与原生差异大（间距/圆角/滚动/搜索） | G1 记录差异清单，能修的修；不能修的明确列为「设计差异」并让用户确认 |
| 语义收集漏节点（如 footer）导致信息丢失 | 以 G1 清单逐组件核对；补单元测试防回归 |
| 17.0.184 补丁重导再次漂移 | 以 `git apply --check --reverse` + `check --require-applied` 作为硬门禁 |
| 刷机资源 ID 错位 | 严格成对刷 `system` + `system_ext`；先备份 |
| 代理 Enforcing 策略未生效 | 本轮必须刷入新 `system`（plat policy）+ `system_ext`（二进制/rc）；刷后复核 AVC |
| 设备不可用 | 先完成 P0 与构建，镜像就绪后等设备；不跳过真机验收宣称完成 |

---

## 8. 任务清单

- [ ] P0-1 补 `SettingsFooter(text)` 钩子并复查说明类组件
- [ ] P0-2 落地 `prism_settings_force_host` QA 开关（uwuCompose + Spa）
- [ ] P0-3 清 uwu-sdk 索引冲突、重导 patch、更新 series、接入 Spa apply 脚本
- [ ] P0-4 编译门禁 + 产物 dex 校验
- [ ] P0-5 文档/排障回填
- [ ] P1-1 构建 SystemUI / AuroraProxy / 分区镜像
- [ ] P1-2 成对刷机并确认启动无崩溃
- [ ] P1-3 G1 Prism MD3E 逐页验收
- [ ] P1-4 G2 Metro 验收
- [ ] P1-5 液态玻璃 + 代理冒烟
- [ ] P1-6 证据与文档回填

---

## 9. P0 执行记录（2026-12-07 晚）

### 9.1 代码与补丁

- `SettingsFooter(text)` 已补 `LocalPrismSettingsCollector` 钩子（[SettingsFooter.kt](../../source/uwu-sdk/uwuCompose/src/org/uwuaosp/compose/widget/ui/SettingsFooter.kt)）。
- QA 开关已落地：`prism_settings_force_host` 在 uwuCompose 与 Spa 两侧读取；force 且激活包为 `md3-expressive` 时固定 `BaselineMd3eArchetype` 并强制 `PrismHost`；`SettingsScaffold` 在 force 时输出 `PrismSettingsCompat forceHost` 日志。
- 顺带修掉 17.0.184 合并残留：Spa `Android.bp` 重复的 `aurora_prism_runtime`、`CheckboxPreference.kt` 重复 import。
- 补丁已重导（相对 17.0.184 HEAD）：
  - `patches/uwu/prism-system-apps/uwu-sdk-prism.patch`：13 个文件，`git apply --check --reverse` 通过；
  - `patches/uwu/prism-spa-compat/frameworks-base-spa-prism.patch`：16 个文件，反向校验通过。
- `series.json` 已更新到 17.0.184 HEAD（uwu-sdk `a3d3286`、Settings `d4be382`、Kotj `ee424d5`、frameworks/base `4f0eb95`）；新增 `scripts/apply-uwu-prism-spa-compat.py` 并接入 `apply-uwu-prism-all.sh`。
- 重放校验：`apply-uwu-prism-system-apps.py check --require-applied` 与 `apply-uwu-prism-spa-compat.py check --require-applied` 均通过。**其余 prism 系列 pin/补丁仍停在 17.0.182，全栈 apply 仍会失败，属独立债务。**

### 9.2 编译与产物

- 17.0.184 起 `uni` 已弃用，改用 `mio`：
  ```bash
  source build/envsetup.sh && lunch aurora_cerro-cp2a-userdebug
  ./build/soong/bin/mio --plain -j10 uwuComposeSettingsLib SpaLib uwuSettingsExt Settings
  ```
- 结果：`build completed successfully (19m17s)`，`EXIT=0`（`logs/20261207-prism-p0-build2.log`）。
- 产物：
  - `Settings.apk`（22:32）`classes3.dex` 命中 `PrismSpaCompat` 与 `prism_settings_force_host`；
  - `uwuSettingsExt.apk`（22:28）`classes.dex` 命中 `PrismSettingsCompat` 与 `prism_settings_force_host`。

### 9.3 P1 构建现状

- `systemimage` 全量重建约 12.3 万个 action，预估 2 小时以上；核对设备 `/system/framework/framework-res.apk` 与 `out` 的 md5 一致（`8a1a5bc7…`），本轮改动全部落在 `system_ext`（Settings、uwuSettingsExt、SystemUI、AuroraProxy），因此取消 system 重建，改为只构建 `systemextimage`（约 2.7 万 action），并用 18:39 的旧 `system.img` 作为成对刷写的 system 侧与回滚镜像。
- 回滚镜像：`source/out/target/product/cerro/obj/PACKAGING/target_files_intermediates/aurora_cerro-target_files/IMAGES/{system,system_ext}.img`（18:39）。

### 9.4 发现

- `md3-expressive` 包内 `archetype.json` 实际为 `bottom_bar`，与 12-05 文档声称的 `floating_capsule` 不符；G1 使用代码基线 `BaselineMd3eArchetype`，暂不受影响，待 G2 前定夺。
- 设备当前激活主题为 `md3-expressive`（`/data/user/0/org.prismengine.studio/files/prism/active.prism`），force 开关默认为未设置（`null`）。

### 9.5 P1 镜像（2026-12-07 23:23）

- 只构建 `system_ext`（`mio --plain -j12 systemextimage`，41m00s，`EXIT=0`）：
  - `source/out/target/product/cerro/system_ext.img`（2.7G，md5 `e3fbd209456ae4f57afe3850889ebb0d`）；
  - 镜像内 `Settings.apk` 93,174,533（22:32）、`uwuSettingsExt.apk` 105,861,025（22:28）、`SystemUI.apk` 55,683,896（23:23）、`AuroraProxy.apk` 7,398,161（23:17），与 `out` 一致；
  - 镜像内 `aurora_proxy_daemon`（23:16）、`aurora_proxy_core`（23:16）、`aurora_proxy.rc`（23:16）为最新构建。
- system 侧使用 18:39 的既有镜像（`obj/PACKAGING/.../IMAGES/system.img`，md5 `39c1a2478931bde0b303b4d39eb5211d`），因为 `framework-res.apk` 与设备当前 md5 完全一致（`8a1a5bc72e41c775d2fc32eae8a2fd04`），本轮无 framework 资源变更。
- 刷写前设备 `320243913409` 曾在线（电量 100%、28℃、slot `_a`）；构建完成后 USB 掉线，刷写与 G1/G2 待设备恢复后继续。

### 9.6 刷写前观察

- 12-07 22:35 的两张刷写前截图（`docs/features/evidence-20261207-before-stock-settings.png`、`evidence-20261207-before-stock-settingsext.png`）中，屏幕左侧中部各有一个白色圆形浮层，两个不同 Activity 位置一致，疑似独立 overlay/悬浮控件而非页面内容；刷机后与液态玻璃一起排查来源，避免误判为兼容层回归。

### 9.7 镜像内证据与刷写助手（2026-12-07 23:40）

- `system_ext.img` 内代理二进制与暂存源一致：
  - `aurora_proxy_daemon` md5 `404ca64e48c3cbb01a99226975472da7`；
  - `aurora_proxy_core` md5 `ef60fa31a0061d9b281954a2c9b6f6d6`；
  - 与 `source/vendor/aurora-proxy/prebuilts/arm64/` 完全一致。
- `Settings.apk` / `uwuSettingsExt.apk` 的 dex 分别命中 `LocalPrismSpaForceHost` / `LocalPrismSettingsForceHost`，确认 QA 开关已进产物。
- 刷写助手：`.work/flash-prism-p1.sh`（默认只做 preflight：设备身份、电量、温度、`framework-res.apk` md5 一致性；`--go` 才进 fastbootd 并成对刷 `system` + `system_ext`）。设备掉线时直接拒绝执行。

---

## 10. P1 真机验收记录（2026-12-07 23:32–23:46）

设备 `320243913409`（cerro / NX721J，slot `_a`，电量 100%，32℃）。刷写前 `framework-res.apk` 与本地 md5 一致（`8a1a5bc7…`）；fastbootd 成对刷入 `system`（18:39 镜像）与 `system_ext`（`e3fbd209…`），重启后 `sys.boot_completed=1`、SystemUI 存活；四个 APK 的 md5 与本地产物完全一致，`logcat -b crash` 无记录。

### 10.1 G1：Prism MD3E

| 页面 | 渲染路径 | 结果 |
|---|---|---|
| uwuSettingsExt 首页 | PrismHost + BaselineMd3eArchetype（日志 `forceHost page=uwuAOSP 扩展功能`） | 通过：胶囊底栏三区、标题、全部条目、开关正常 |
| 外接屏桌面（tab 1/2） | PrismHost，两 Section 变底栏页签 | 通过：主开关、5 个开关、**页脚文案可见**（`evidence-20261207-g1-extdesktop-connect.png`） |
| 伪装设置（KeyAttestation） | PrismHost，4 个 Section | 通过：导入/清除、状态 Metric、页签正常 |
| 自定义字体 | 未走 PrismHost（使用 `SettingsAppBarScaffold`，兼容层未挂载） | **未覆盖**，仍为原版 MD3E |
| 锁屏天气 / 界面设置 | 页面本身是自定义设计，未使用 `SettingsScaffold` | 不适用（设计上不参与兼容层） |
| AOSP Settings 应用/关于手机/通知 | SearchScaffold / 自定义 About / XML 页面 | 不适用或属阶段 3；真实 Spa 路由在本 ROM 大多指向旧 Activity |
| SpaLibGallery（force=1） | PrismHost，3 个 Section | 部分通过：能渲染，但未命名 Category 导致三个页签都叫 “SpaLib Gallery” |
| force=0 恢复 | 原版 MD3E | 通过：恢复顶栏 + Plus 插画，无残留 |

页脚修复已实机确认：`ExternalDesktopSettingsActivity` 的 `SettingsFooter(text)` 在 Prism 路径被收集为 Metric 并在 tab 2 末尾显示（MD3E 与 Metro 均验证）。

### 10.2 G2：Metro

| 项 | 结果 |
|---|---|
| 首页变形 | 通过：Panorama 枢轴 + 直角磁贴 + 底部指挥栏（`evidence-20261207-g2-metro-settingsext.png`） |
| 页面变形 | 通过：外接屏桌面变枢轴页签，5 个开关与页脚均在（`…-g2-metro-extdesktop-connect.png`） |
| 磁贴/图标 | 通过：图标显示正常（12-04 的图标缺失已修） |
| 二级详情 | 通过：点 Moment 行进入 Moment 设置页（枢轴 `Moment / 手势`） |
| 开关控件点按 | 普通 Toggle 通过：外接屏桌面主开关点按后 `uwu_external_desktop_enabled` 0→1；**dual-target 行待复测**：首页 Moment 行点按进详情正常，点其开关区域两次未观察到 `moment_enabled`/界面变化（该键本身默认显示“开”但值为 0，需在干净页面复测） |
| 恢复 md3-expressive | 通过：主题回退、force=0，首页恢复原版 MD3E |

### 10.3 附带项

- **液态玻璃**：QS 面板玻璃/模糊正常显示（`evidence-20261207-p1-qs-glass-metro.png`），无 SystemUI 崩溃。
- **AuroraProxy**：`aurora_proxy_daemon`、`aurora_zerotier_system` 均 running；App UI 正常（Prism 主题），ZeroTier 显示在线 `10.186.55.15/24`；未启动代理核心（当前配置 0 节点），`aurora_proxy_core` 未拉起属预期。

### 10.4 结论与待修

- Prism MD3E 在已覆盖的 `SettingsScaffold` 页面上功能与内容完整，页脚回归已修复；但**尚未达到“无功能缺失、媲美原版”**：
  1. `SettingsAppBarScaffold` / `SettingsCollapsingAppBarScaffold` 未接入兼容层，`CustomFontActivity` 仍为原版；
  2. Spa 真实 Settings 路由在本 ROM 大多指向 XML/自定义页，阶段 2 只能在 SpaLibGallery 验证；
  3. 未命名 Category 造成 Section 标题重复（Spa）。
- Metro 拓扑与导航通过，普通 Toggle 点按已验证；剩余 1 个待复测项：
  4. 非磁贴 dual-target 行（如首页 Moment）的开关控件需复测：普通 Toggle 已验证可切换，dual-target 的控件点按两次未观察到变化，而行点按进详情正常。
- 待用户决策：是否在下一轮修 1/3/4 后重新验收，或以“已覆盖页面通过 + 已知缺口”结案。

### 10.5 证据文件

- 刷写前：`evidence-20261207-before-stock-settings.png`、`…-before-stock-settingsext.png`
- G1：`…-g1-settingsext-home.png`、`…-g1-extdesktop.png`、`…-g1-extdesktop-connect.png`、`…-g1-extdesktop-stock.png`、`…-g1-keyattest.png`、`…-g1-customfont.png`、`…-g1-spagallery-force.png`、`…-g1-settings-home.png`、`…-g1-settings-apps.png`、`…-g1-settings-about.png`、`…-g1-settings-spa-perm.png`、`…-g1-settings-notifications-legacy.png`、`…-g1-settings-notifications-xml.png`、`…-g1-restore-md3e-settingsext.png`
- G2：`…-g2-metro-settingsext.png`、`…-g2-metro-extdesktop.png`、`…-g2-metro-extdesktop-connect.png`、`…-g2-metro-moment-tap.png`、`…-g2-metro-switch-tap.png`
- 附带：`…-p1-qs-glass-metro.png`、`…-p1-proxy.png`

### 10.6 现场状态

- 主题已恢复 `md3-expressive`，`prism_settings_force_host=0`；SpaLibGallery 已卸载；设备保持可用。
