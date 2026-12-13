# PrismEngine 设置 UI 透明兼容层方案（AOSP / uwuCompose Drop-in Adapter）

> **日期**：2026-12-04  
> **状态**：阶段 1 已真机验收；阶段 2 编译通过、待真机验收；阶段 3 未开始。2026-12-07 完成 17.0.184 re-baseline 与 footer 回归修复，见 §7  
> **架构基准**：`docs/prism-engine/docs/prism-engine-architecture.md` · `AGENTS.md`

---

## 1. 背景与要解决的问题

PrismEngine 的核心价值在于**极高自定义性**：同一套业务页面，在不修改业务代码的前提下，可以通过动态 `.prism` 主题包完成从 **MD3 Expressive（默认基线）** 到 **Win10 Metro（横向枢轴 + 动态磁贴）**、**HyperOS / 液态玻璃** 等**跨拓扑变形**，而不只是静态换色。

此前接入系统应用的方式是逐页重写：把 `Settings`、`uwuSettingsExt`、`Launcher3` 里的业务页面拆掉，手写成 `PrismShell` / `PrismSection` / `PrismCollection` / `PrismNode`。这带来三个严重问题：

1. **适配成本呈线性爆炸**：每多一个设置页就要重写一遍 UI，工作量大且容易遗漏交互细节。
2. **上游维护与升级冲突重**：AOSP / uwuAOSP 更新设置页时，被重写的页面会产生大量合并冲突。
3. **开发心智割裂**：写普通页面用一套 API（`SettingsScaffold` / `PreferenceRow` / AOSP `Spa`），写 Prism 页面又要换另一套 API（`PrismShell` / `PrismHost`）。

---

## 2. 核心思路：组件库级透明兼容层（Drop-in Adapter）

**不改业务页面的写法，直接改造底层设置 UI 组件库。**

开发者（以及 AOSP / uwuAOSP 上游）继续使用标准的 AOSP / uwu 设置 Compose API 编写页面；组件库内部挂载一层 **Prism 语义收集兼容层**，按当前激活主题自动分流：

```text
业务页面（完全沿用 AOSP / uwu 原生设置写法，零重写）
   SettingsScaffold / RegularScaffold
     └── SettingsSection / Category
           ├── PreferenceRow / Preference
           ├── SwitchPreferenceRow / PrimarySwitchPreferenceRow / SwitchPreference
           ├── MainSwitchPreference / CheckboxPreferenceRow / RadioPreferenceRow
           └── SettingsTopIntro / SettingsFooter
                     │
                     ▼  【Prism 透明兼容层（CompositionLocal Collector）】
        ┌────────────┴─────────────────────────────┐
        ▼                                          ▼
  [默认 MD3E 拓扑 / 回退]                   [自定义拓扑 .prism 主题]
  直通原生 MD3E 组件树                      同步收集为 PrismShell / PrismSection
  · 像素级贴近原生 AOSP MD3E                / PrismCollection / PrismNode
  · 色板/字体/圆角仍由 SettingsTheme 注入    · 委托 PrismHost(shell, archetype) 渲染
  · 零额外收集开销、零捕获、稳 120fps        · 完整支持跨拓扑重排、Motion VM、材质插件
```

### 守住 PrismEngine 的四条初衷

1. **不退化为静态换色**：启用非默认拓扑主题（如 `win10-metro` 的 `PanoramaPivot` + `TileGrid` + `AngularFlat`）时，兼容层把原生设置页自动转译为完整的 `PrismShell` 语义树，交由 `PrismHost` + `:prism-runtime` 执行真正的拓扑重排与交互物理。
2. **默认主题无限接近 MD3E**：默认状态（`BaselineMd3eArchetype` 或标准 `BottomBar + GroupedCards + Expressive` 配方）走零额外开销的 MD3E 直通渲染，仅叠合当前主题包的色板、字体与圆角，观感与手感向原生 AOSP MD3E 及 SukiSU Nova 的精致度看齐。
3. **安全降级与不丢功能**：
   - 若某页面使用 `SettingsScaffold` 但内部完全是自定义画布（未收集到任何标准设置节点），自动回退到原生 `SettingsPageScaffold`，绝不出现白屏。
   - 若 `.prism` 包损坏、缺失或 `archetype` 解析异常，`SettingsTheme` 已兜底回退到 `BaselineMd3eArchetype`。
4. **单点接入，全系统受益**：业务页面零改动即可获得跨拓扑能力；未来新增页面只要按标准写法写，自动支持 Prism。

---

## 3. 分阶段演进路线

| 阶段 | 目标范围 | 覆盖页面 | 核心产出 |
|---|---|---|---|
| **阶段 1（本轮最小闭环）** | `uwu-sdk/uwuCompose`（`uwuComposeSettingsLib`） | `uwuSettingsExt` 全部十余个设置页、Launcher 设置、Updater/CatShare/Kotj 等使用 `uwuCompose` 的页面 | `PrismSettingsCompat.kt` 语义收集器 + `SettingsScaffold` / `SettingsSection` / `PreferenceRow` / `Switch*` / `Checkbox*` / `Radio*` / `TopIntro` / `Footer` 透明接入 |
| **阶段 2** | AOSP `frameworks/base/packages/SettingsLib/Spa` | AOSP 17 `Settings` 内所有 Compose 页面（关于手机、应用管理、通知等） | 同款语义收集器适配 `RegularScaffold`、`Category`、`Preference`、`SwitchPreference`、`MainSwitchPreference`、`SliderPreference` |
| **阶段 3（按需扩展）** | 传统 XML `PreferenceFragmentCompat` | 存量 XML 设置页 | 在 `SettingsPreferenceFragment` 基类提供可选 `PreferenceScreen → PrismShell` 遍历桥，覆盖旧页 |

---

## 4. 阶段 1 详细设计（`uwuComposeSettingsLib` 映射规范）

### 4.1 触发分流条件

在 `SettingsScaffold` 内读取 `LocalPrismArchetype.current`：

- **是否走 PrismHost 拓扑接管**：`shouldDelegateToPrismHost(archetype)`
  - 当 `archetype !== BaselineMd3eArchetype`，且其 `recipe` 声明了非默认拓扑特征（`shell != ShellTopology.BottomBar` 或 `collection != CollectionTopology.GroupedCards` 或 `controls != ControlStyle.Expressive`）时，开启语义收集并交由 `PrismHost` 渲染。
  - 否则直通原生 `SettingsPageScaffold`（默认 MD3E 基线路径，色板/字体/圆角仍由 `SettingsTheme` 驱动）。

### 4.2 组件 → Prism 语义原语映射表

| `uwuCompose` 原生组件 | 映射目标 | 交互与细节处理 |
|---|---|---|
| `SettingsScaffold(title, showBackButton, onNavigateUp)` | `PrismShell(title, sections, commands)` | `showBackButton = true` 时自动补充返回命令（或保留系统返回手势）；按收集到的 `SettingsSection` 生成 `PrismSection`（若只有无标题分组，归入默认主 Section） |
| `SettingsSection(title)` | `PrismSection` + `PrismCollection(PrimaryControls)` | 多个 `SettingsSection` 各自映射为独立 `PrismSection`（在 `PanoramaPivot` 主题下天然变成可横向滑动的多个枢轴页！） |
| `SettingsPreferenceGroup` | `PrismCollection(PrimaryControls)` | 位于 `SettingsSection` 内时并入该 Section；独立出现时生成无标题集合 |
| `PreferenceRow(title, summary, enabled, onClick)` | `PrismNode.Action` | `showSummary && !summary.isNullOrBlank()` 映射为 `subtitle`；`onClick` 通过最新回调引用分发 |
| `MainSwitchPreference(title, checked, onCheckedChange)` | `PrismNode.Toggle`（`TileSpan.Banner`） | 作为页首主开关，在磁贴网格下优先占宽横幅 |
| `SwitchPreferenceRow(title, summary, checked, onCheckedChange)` | `PrismNode.Toggle` | `checked`/`enabled` 双向同步 |
| `PrimarySwitchPreferenceRow(title, summary, checked, onCheckedChange, onClick)` | `PrismNode.Toggle(onSecondaryDetail = onClick)` | 完整保留“开关 + 点击进二级页”双交互 |
| `CheckboxPreferenceRow(title, checked, onCheckedChange)` | `PrismNode.Toggle` | 映射为开关状态节点 |
| `RadioPreferenceRow(title, selected, onSelect)` | `PrismNode.Toggle` | 选中状态映射，点击触发 `onSelect()` |
| `SettingsTopIntro(text)` / `SettingsFooter(text)` | `PrismNode.Metric`（`CollectionRole.Details`） | 以说明信息节点保留，不丢文案 |

### 4.3 Compose 响应式与防死循环机制

语义收集采用 **隔离捕获 + 结构指纹提交**，避免在 Compose 重组中出现死循环或陈旧闭包：

1. **隔离捕获**：在独立子 Composable `PrismSemanticCapture` 中提供 `LocalPrismSettingsCollector`，运行调用方 `content()`；此时各兼容组件只向收集器写入本帧节点数据，不发射原生 Material UI。
2. **回调热引用**：所有 `onClick` / `onCheckedChange` / `onSecondaryDetail` 写入按节点 ID 索引的可变回调表；渲染层总是通过节点 ID 间接调用最新闭包，不会因 lambda 实例变化引发无效重组。
3. **结构指纹比对**：`SideEffect` 中计算本帧所有 Section 与 Node 的纯数据指纹（id、kind、title、subtitle、checked、enabled、value）；仅当指纹变化时更新状态并触发 `PrismHost` 重组。
4. **空树回退**：若首帧捕获后 `sections` 为空（说明页面内部全部是自定义绘制，没有标准设置项），自动切回原生 `SettingsPageScaffold` 正常渲染，避免白屏。

---

## 5. 最小闭环验收记录

- **源码与重放（已通过）**：改动落在 `source/uwu-sdk/uwuCompose`，已同步导出至 `patches/uwu/prism-system-apps/uwu-sdk-prism.patch`（878 行），`git apply --check --reverse` 校验通过。
- **零业务修改验证（已通过）**：`uwuSettingsExt` 中未做过任何 Prism 重写的现成页面（如 `SettingsExtActivity`、`LockscreenWeatherSettingsActivity`、`ExternalDesktopSettingsActivity` 等）未改一行代码，直接通过兼容层编译。
- **编译与产物取证（已通过）**：
  - 独立后台编译 `./build/soong/bin/uni -j8 uwuComposeSettingsLib uwuSettingsExt` → **`EXIT=0`**（用时 `04:46`，日志 `/tmp/uni-prism-compat.log`）。
  - 最终产品 APK `source/out/target/product/cerro/system_ext/priv-app/uwuSettingsExt/uwuSettingsExt.apk` 的 DEX 校验命中：`PrismSettingsCollector`（6）、`PrismSemanticCapture`（1）、`LocalPrismSettingsCollector`（1）、`PrismSettingsHost`（1），`dexpreopt` 同步完成。
- **真机验收记录（2026-12-04，设备 `cerro` / `NX721J` / `320243913409`，`CP2A.260605.016`，电量 56%、35.0℃）**：
  - 安装方式：`adb install -r -d` 覆盖安装 `uwuSettingsExt.apk`（未触碰 `/system_ext`，随时可卸载回退）。
  - **默认 MD3E 主题**：启动 `SettingsExtActivity`（冷启动 244 ms），原生插画、圆角分组卡片、图标、开关均与原版 MD3E 一致，无崩溃（证据：`docs/features/evidence-compat-md3e.png`）。
  - **切换 `win10-metro` 主题（零业务代码修改）**：
    - `SettingsExtActivity`（冷启动 170 ms）自动重排为 Win10 Mobile `PanoramaPivot`（`系统与界面` / `隐私` 横向枢轴）+ `TileGrid` 磁贴网格 + 底部指挥栏（证据：`docs/features/evidence-compat-metro-home.png`）。
    - `LockscreenWeatherSettingsActivity`（122 ms）自动重排为 `开关` / `显示内容` 枢轴 + 亮蓝/深灰状态磁贴（证据：`docs/features/evidence-compat-metro-weather.png`）。
  - **真实交互验证**：
    - 首页磁贴点击跳转通过：点击“后台管理”磁贴成功进入 `BackgroundManagementActivity`。
    - 在 `LockscreenWeatherSettingsActivity` 点击“显示风力”磁贴时，`lockscreen_weather_wind_info` 未从 `1` 变为 `0`（见下方待优化项 1）。
  - **回退验证**：恢复原 `md3-expressive` `active.prism` 后重启 `uwuSettingsExt`，恢复原生 MD3E，logcat 零异常，设备温度 34.0℃。
  - **真机发现的待优化点（后续迭代）**：
    1. `PrimarySwitchPreferenceRow` 在部分页面（如 `LockscreenWeatherSettingsActivity`）被用作纯开关并传入空 `onClick = {}`，在 Metro 磁贴下点按优先触发了 `onSecondaryDetail` 导致开关未切换；后续需调整 Metro 磁贴交互（点按切换开关、长按或角标进二级详情，或在兼容层过滤空详情回调）。
    2. Metro 磁贴当前尚未透传 `uwuCompose` 的 `ImageVector`/`iconContent` 图标名（磁贴居中图标位空白），可在兼容层补充语义图标映射。

---

## 6. 阶段 2 验收记录（AOSP `SettingsLib/Spa` / `SpaLib`）

- **源码与重放（已通过）**：
  - 新增 `source/frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/PrismSpaCompat.kt`。
  - 透明接入 `SettingsTheme`、`RegularScaffold`、`Category`、`Preference`、`SwitchPreference`、`MainSwitchPreference`、`TwoTargetSwitchPreference`、`CheckboxPreference`、`SliderPreference`（原生映射 `PrismNode.Slider`）、`TopIntroPreference`。
  - `SpaLib` `Android.bp` 接入 `aurora_prism_runtime` 静态库（`min_sdk_version` 调整为 `33`）。
  - 已导出独立可重放补丁 `patches/uwu/prism-spa-compat/frameworks-base-spa-prism.patch`（811 行）与 `series.json`，`git apply --check --reverse` 校验通过。
- **编译与产物取证（已通过）**：
  - 独立后台编译 `./build/soong/bin/uni -j8 SpaLib` → **`EXIT=0`**。
  - 产物 `source/out/soong/.intermediates/frameworks/base/packages/SettingsLib/Spa/spa/SpaLib/android_common/kotlin/SpaLib.jar`（1.2M）类校验命中：`PrismSpaCollector`、`PrismSpaCompatKt`、`SettingsThemeKt`（含 Prism 字体解析）、`RegularScaffoldKt`。
- **真机验收状态（未验收）**：
  - 遵守项目规范**禁止热推 `Settings.apk`**；AOSP `Settings` 的 Spa 页面（关于手机、应用管理、通知等）双态真机验收将在下次完整镜像构建/刷写后执行。

---

## 7. 2026-12-07：17.0.184 re-baseline、footer 回归与 Prism MD3E 测试开关

- **footer 回归（已修）**：17.0.184 把 `SettingsFooterLegacy` 并入 `SettingsFooter.kt` 并新增 `SettingsFooter(text)` 重载；解冲突时只在 `SettingsFooterLegacy(text)` 上保留 `LocalPrismSettingsCollector` 钩子，导致 `uwuSettingsExt` 多页页脚（`ExternalDesktopSettingsActivity`、`KeyAttestationSettingsActivity`、`CustomFontActivity` 等）在 Prism 路径丢失说明节点。已在 `SettingsFooter(text)` 补回 `addInfo`，重导 `patches/uwu/prism-system-apps/uwu-sdk-prism.patch`，`git apply --check --reverse` 通过。
- **Prism MD3E QA 开关**：`Settings.Secure.prism_settings_force_host`（默认 `0`，无 UI）。开启且当前为 `md3-expressive` 包时，强制走 `PrismHost` 且 archetype 固定 `BaselineMd3eArchetype`，用于先验收「Prism 渲染的 MD3E」再验收 Metro；关闭即恢复原生直通。落点：uwuCompose `SettingsTheme.kt` / `PrismSettingsCompat.kt` / `SettingsScaffold.kt`；Spa `SettingsTheme.kt` / `PrismSpaCompat.kt` / `RegularScaffold.kt` / `HomeScaffold.kt`。
- **可重放**：`prism-system-apps` 与 `prism-spa-compat` 的 `series.json` 更新到 17.0.184 各仓库 HEAD；新增 `scripts/apply-uwu-prism-spa-compat.py` 并接入 `scripts/apply-uwu-prism-all.sh`。其余 prism 系列 pin/补丁仍停留在 17.0.182，属独立债务。
- **构建系统**：17.0.184 起 `uni` 已弃用，改用 `mio`/`meow`。
- **验收**：阶段 2 真机验收仍未完成，执行计划见 [20261207-prism-settings-md3e-first-and-p0-p1.md](20261207-prism-settings-md3e-first-and-p0-p1.md)。

### 2026-12-07 真机验收结果（Prism MD3E → Metro）

- 已刷入含本轮改动的 `system` + `system_ext`（四个 APK md5 与本地一致，无崩溃）。
- Prism MD3E（`prism_settings_force_host=1` + `BaselineMd3eArchetype`）：
  - 通过：uwuSettingsExt 首页、外接屏桌面（含页脚）、伪装设置；
  - **页脚回归修复已验证**：`SettingsFooter(text)` 的说明文字在 Prism MD3E 与 Metro 下均出现在页面末尾；
  - 未覆盖：`CustomFontActivity` 使用 `SettingsAppBarScaffold`，不经过兼容层入口；锁屏天气/界面设置等自定义页面按设计不参与；AOSP Settings 的真实 Spa 路由在本 ROM 多指向 XML/自定义页，阶段 2 仅能以 SpaLibGallery 验证（且未命名 Category 导致页签重名）。
- Metro：首页枢轴+磁贴、页面页签、页脚、二级详情均通过；普通 Toggle 点按可写回设置；dual-target 行的开关控件点按待复测。
- 详细清单与证据见 [20261207-prism-settings-md3e-first-and-p0-p1.md](20261207-prism-settings-md3e-first-and-p0-p1.md) §10。
