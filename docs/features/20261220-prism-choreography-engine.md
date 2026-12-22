# Prism 系统级规则化非线性动效编排引擎（Choreography Engine）

- **日期**：2026-12-20
- **适用范围**：NEXTAOSP（Android 17）自研应用、系统应用与 Prism 生态
- **相关仓库**：
  - `NEXTAOSP/platform_vendor_auroraos_prism-engine`（Phase 1：`feat/prism-choreography-phase1`）
  - `NEXTAOSP/NEXT-patches`（`AuroraKit`、架构文档、系统补丁）
  - `NEXTAOSP/packages_apps_Settings`（Phase 2：跨 Activity 桥接）
  - `NEXTAOSP/frameworks_base_new` & `NEXTAOSP/packages_apps_Launcher3`（Phase 3：WM Shell 窗口与桌面联动）

---

## 1. 设计初衷（对齐 Prism 哲学）

Prism 的核心原则是**“逻辑与表现数据化、安全沙盒、零硬编码、跨应用可热切换”**：
- 传统系统动画把过渡曲线和共享元素写死在每个页面的代码里，换主题只能换颜色/图标，无法重塑“页面间元素如何变形、如何呼应、如何退让”的动效语言。
- **Prism Choreography Engine** 将页面过渡拆解为标准的三段式数据驱动管线：
  1. **Extractor（自动布局与语义捕获）**：在切页触发瞬间与目标页首帧完成布局时，自动收集视口内可见元素的包围盒、圆角、表面色、语义角色、文本、图标和点击触发源（`triggerId`），无需每个业务页手写共享元素动画代码。
  2. **Matcher（规则驱动配对引擎）**：按 `.prism` 主题包声明的优先级规则（`matchRules`）进行确定性打分与配对，区分“显式共享键 / 点击触发容器→目标主卡 / 标题飞入顶栏 / 同图标连贯 / 未匹配元素围绕触发锚点上下错峰退场与进场”。
  3. **Choreographer（可打断非线性物理投影）**：使用解析解阻尼弹簧（`SpringSolver`）+ **Layout Projection 逆缩放补偿**（容器形变时按 `(1/scaleX, 1/scaleY)` 补偿子内容，彻底杜绝文字与图标拉伸变形）+ 二次贝塞尔弧线轨迹 + 可选沙盒 AGSL 过渡着色器。

---

## 2. 三层统一与分期落地路线

| 阶段 | 涉及仓库 | 覆盖载体 | 核心交付物 | 状态 |
|---|---|---|---|---|
| **Phase 1** | `platform_vendor_auroraos_prism-engine` | Compose / `PrismHost` 自研应用（`AuroraProxy`、`PrismStudio`、Settings Prism 域页等） | `prism-core` 编排引擎 + 物理求解器 + 自动挂载进 `PrismRecipeSurface`/`SemanticRenderer`/`PrismProgressiveCard`；`prism-runtime` `system/choreography.json` & `apps/<pkg>/choreography.json` 契约、`MotionVm` 表达式集成与单测 | **已完成** |
| **Phase 2** | `NEXT-patches` (`AuroraKit`), `packages_apps_Settings` | View / 跨 Activity 系统应用（Settings 二级页、SubSettings、AuroraKit 套件） | `PrismActivityTransitionBridge`（点击源捕获 + `startActivity` 剪枝快照 + 目标页 `postponeEnterTransition` / `OnPreDraw` 抓树 + 顶层 Overlay 播放） | 规划中 |
| **Phase 3** | `frameworks_base_new`, `packages_apps_Launcher3`, `platform_vendor_auroraos_prism-studio` | 桌面 ↔ 应用窗口级过渡 & 可视化编辑器 | 基于 Android 17 WM Shell `ITransitionPlanner` 的 `PrismWindowTransitionPlanner`；Launcher3 图标/文件夹锚点同步与预测性返回；Prism Studio 动效规则与弹簧实时调试面板 | 规划中 |

---

## 3. Phase 1 实现架构详解

### 3.1 `prism-core`（`org.prismengine.core.choreography`）

- **`ChoreographyModels.kt`**：
  - 定义 `ElementSnapshot`、`SceneSnapshot`、`SpringTuning(dampingRatio, responseSec)`、`ChoreographyRule`、`UnmatchedMotionSpec`、`ChoreographyBudget`。
  - 内置 4 套开箱即用预设（`ChoreographyPresets`）：
    - `fluid_morph`：均衡柔和的弧线变形与逆缩放保护（默认）；
    - `crisp_projection`：高阻尼干脆利落的快速投影；
    - `liquid_breath`：轻回弹、较宽错峰的液态呼吸感；
    - `off`：零开销关闭编排。
- **`LayoutProjectionMath.kt`**：
  - `SpringSolver`：二阶阻尼谐振子精确闭式解析解（覆盖欠阻尼 / 临界阻尼 / 过阻尼），在 60/90/120/144Hz 或掉帧场景下绝对数值稳定；中途打断时直接把实时 `(position, velocity)` 移交给新目标弹簧。
  - `LayoutProjectionMath`：以 `TransformOrigin.Center` 计算目标布局到当前动态框的 `(translationX, translationY, scaleX, scaleY)` 与子内容精确逆缩放 `(inverseScaleX, inverseScaleY)`；并提供端点自动归零的二次贝塞尔弧线偏移 `arcOffset`（`Linear / ArcUp / ArcDown / ArcAuto`）。
- **`ElementMatcherEngine.kt`**：
  - 按 `rule.priority` 降序遍历，对满足单元素谓词和跨页关系约束的候选对按几何连贯性（共享键、触发源、同角色/图标/标题、视口归一化距离与面积比）打分并贪心无重叠匹配。
  - 对未匹配的离开元素以触发源中心 `triggerCenter` 为锚点切分上下区，分别执行 `exitAboveTrigger` / `exitBelowTrigger`；对未匹配的新页元素按距主锚点距离排序生成 `enterUnmatched` 错峰进场计划。
- **`PrismChoreographer.kt`**：
  - `PrismChoreographyHost` + `Modifier.prismChoreographyElement` + `Modifier.prismChoreographyChild` + 顶层无裁剪 `PrismChoreographyOverlay`。
  - **性能与零重组保障**：`frameTick` 仅在 `graphicsLayer {}` 与 `Canvas {}` 绘制阶段读取，动画全程不触发 Compose 重组或二次测量布局。
  - **安全底线**：单页跟踪节点数上限（默认 20，最大 64）、配对数上限（默认 10，最大 32）、目标页布局捕获超时保护（默认 16ms / 最多等待 3 帧 vsync）以及系统 `ANIMATOR_DURATION_SCALE` 自动尊重。
- **零侵入自动接入**：
  - `RecipeSurface.kt` 自动在 `PrismRecipeSurface` 中安装 `PrismChoreographyHost`，并在 `StandardShell` / `PanoramaShell` 切页时自动触发过渡（手动拖拽 `HorizontalPager` 已就位时不重复触发）。
  - `SemanticRenderer.kt` 自动为每个 `SemanticNode` 注册元素元数据、点击时标记触发源，并为 `SemanticLeaf` 自动附加 `prismChoreographyChild` 逆缩放补偿。
  - `PrismProgressiveCard.kt` 展开/收起改用当前 `ChoreographyRecipe` 的 `hero` / `title` 弹簧。
  - `Semantics.kt` 为 `NodeLabel` 新增向后兼容的可选 `sharedKey: String? = null`，业务侧如需显式指定跨页一对一变形只需填一个字符串键。

### 3.2 `prism-runtime`（`.prism` 包契约与 `MotionVm` 联动）

- **能力声明**：新增 `system.choreography.v1`（`SystemCapabilities.CHOREOGRAPHY`）。
- **包内文档路径**：
  - 全局默认：`system/choreography.json`（要求 manifest 声明 `system.choreography.v1`）；
  - 逐应用覆写：`apps/<packageName>/choreography.json`（自动覆盖该应用的全局规则，未覆写应用继承全局配置）。
- **`MotionVm` 新增输入变量**：
  - `distRank`：元素距锚点的距离排序索引（0, 1, 2…）；
  - `distNorm`：元素距锚点的视口归一化距离（0..1）；
  - `navDir`：导航方向（`+1` 前进，`-1` 返回）。
  - 所有表达式在 `.prism` 包加载/校验阶段即通过 `MotionProgram.compile(...)` 严格编译并做数值范围钳制，确保运行期零崩溃。

---

## 4. `.prism` 规则包示例（`system/choreography.json`）

```json
{
  "version": 1,
  "preset": "fluid_morph",
  "parameters": {
    "stepY": 12.0,
    "baseDelay": 10.0
  },
  "budget": {
    "enabled": true,
    "maxTrackedElements": 20,
    "maxMorphPairs": 10,
    "captureTimeoutMs": 16,
    "enableAgslTransitionFx": true
  },
  "springs": {
    "hero":    { "dampingRatio": 0.86, "responseSec": 0.42 },
    "title":   { "dampingRatio": 0.90, "responseSec": 0.36 },
    "cascade": { "dampingRatio": 0.84, "responseSec": 0.44 },
    "dismiss": { "dampingRatio": 0.92, "responseSec": 0.30 }
  },
  "appendRules": [
    {
      "id": "custom_badge_flight",
      "priority": 95,
      "from": { "roles": ["badge"], "requireHasSharedKey": true },
      "to":   { "roles": ["badge"], "requireHasSharedKey": true },
      "relation": { "sameSharedKey": true },
      "action": {
        "mode": "layout_projection",
        "spring": "hero",
        "path": "arc_up",
        "arcCurvature": 0.20,
        "morphCorner": true,
        "morphSurface": true,
        "scaleContentCompensated": true
      }
    }
  ],
  "enterUnmatched": {
    "spring": "cascade",
    "translateXExpr": "24 * navDir",
    "translateYExpr": "20 + distRank * stepY",
    "delayMsExpr": "clamp(distNorm * 80 + baseDelay, 0, 110)",
    "scaleEdge": 0.96
  }
}
```

---

## 5. 本地验证清单

1. **构建库与宿主应用**：
   ```bash
   m aurora_prism_core aurora_prism_runtime AuroraProxy
   ```
2. **运行 JVM 单元测试**：验证 `ChoreographyEngineTest` 中弹簧三态收敛与打断速度继承、Layout Projection 逆缩放精度、规则匹配与上下分区、以及 `ChoreographyContract` + `MotionVm` 表达式和缺失 AGSL 着色器拒绝校验。
3. **真机交互验证（`AuroraProxy` 等 `PrismHost` 应用）**：
   - 点击底部胶囊或快捷卡片切换 Section：验证顶栏标题、同图标元素及主卡片按弹簧弧线连贯变形，文字无拉伸；
   - 快速来回点击不同 Tab 打断动画：验证无瞬移、无闪烁、动量连续转向；
   - 在开发者选项将「动画程序时长缩放」调至 `0x` 与 `2x`：验证 `0x` 立即关闭编排、`2x` 弹簧慢放且正常收敛。
