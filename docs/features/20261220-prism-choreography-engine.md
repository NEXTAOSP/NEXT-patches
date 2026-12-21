# Prism Choreography：系统级可编程非线性元素变形引擎（2026-12-20）

- **目标仓库**：
  - `NEXTAOSP/platform_vendor_auroraos_prism-engine`（分支 `feat/prism-choreography-phase1`，基于 `aurora-17.0`）
  - 后续联动：`NEXTAOSP/platform_vendor_aurora-proxy`、`NEXTAOSP/packages_apps_Settings`、`NEXTAOSP/frameworks_base_new`、`NEXTAOSP/packages_apps_Launcher3`、`NEXTAOSP/platform_vendor_auroraos_prism-studio`
- **设计初衷**：对齐 Aurora Prism「渲染载体与规则完全解耦、所有动效与交互皆可由 `.prism` 规则包编程定制」的原则，先打通自研与系统应用（Compose `PrismHost` + View 跨 Activity + WM Shell 窗口层），在页面切换瞬间自动捕获前后两页元素与布局，按优先级规则包执行**可随时打断、无文字拉伸、支持 `MotionVm` 表达式与沙盒 AGSL 特效**的连贯非线性变形动画。

---

## 1. 三层架构总览

```text
[页面载体层]
  ├── Compose / PrismHost 应用（Phase 1，已落地）
  │     ├─ PrismChoreographyHost 自动挂载于 PrismRecipeSurface
  │     ├─ SemanticNode / LargeTopAppBar / RenderSection 自动上报元素布局快照与点击触发源
  │     └─ 顶层 PrismChoreographyOverlay + graphicsLayer 逆缩放投影渲染（零重组、零二次布局）
  ├── View / 跨 Activity 系统应用（Phase 2，AuroraKit & Settings）
  │     ├─ dispatchTouchEvent 记录触发源 + startActivity 前剪枝采集源页快照
  │     └─ 目标页 postponeEnterTransition + OnPreDrawListener 采集目标快照并挂载 Overlay
  └── 窗口与桌面联动（Phase 3，WM Shell ITransitionPlanner + Launcher3）
        └─ 复用 ActivityPlanner / AnimationPlan 同步桌面图标/文件夹锚点与预测性返回

                    │ 统一输入：SceneSnapshot (from, to, trigger, direction)
                    ▼

[Prism 编排引擎层（prism-core + prism-runtime）]
  1. Extractor（特征提取）：过滤视口内元素，提取 bounds / corner / role / sharedKey / title / icon / surfaceColor
  2. ElementMatcherEngine（确定性规则匹配）：按规则优先级 + 几何距离与尺寸相似度打分，划分 matched / exiting / entering
  3. Choreographer（非线性物理与投影）：
       ├─ SpringSolver：解析解闭式阻尼弹簧（欠/临界/过阻尼），打断时无缝继承实时位置与速度
       ├─ LayoutProjectionMath：容器缩放 + 子内容逆缩放补偿 (1/scaleX, 1/scaleY) + 二次贝塞尔弧线轨迹
       └─ MotionVm：动态计算未匹配元素的错峰延迟、位移与缩放表达式
```

---

## 2. `.prism` 规则包契约（`system.choreography.v1`）

### 2.1 包内路径与作用域
- **系统全局默认规则**：`system/choreography.json`（需在 `manifest.json` 声明能力 `"system.choreography.v1"`）。
- **逐应用覆写规则**：`apps/<packageName>/choreography.json`（如 `apps/com.android.settings/choreography.json`），仅覆盖目标应用，无需修改核心文档结构。
- **兼容性**：未包含 `choreography.json` 的旧版 `.prism` 包自动回退至 `ChoreographyPresets.FluidMorph`；可通过 `PrismPack.withSystemDoc("choreography", obj)` 动态挂载。

### 2.2 完整字段示例

```json
{
  "version": 1,
  "preset": "custom",
  "parameters": { "staggerStep": 12 },
  "budget": {
    "enabled": true,
    "maxTrackedElements": 20,
    "maxMorphPairs": 10,
    "captureTimeoutMs": 16,
    "enableAgslTransitionFx": true,
    "respectAnimatorDurationScale": true
  },
  "springs": {
    "hero":    { "dampingRatio": 0.86, "responseSec": 0.42 },
    "title":   { "dampingRatio": 0.90, "responseSec": 0.36 },
    "cascade": { "dampingRatio": 0.84, "responseSec": 0.44 },
    "dismiss": { "dampingRatio": 0.92, "responseSec": 0.30 }
  },
  "rules": [
    {
      "id": "explicit_shared_key",
      "priority": 100,
      "from": { "requireHasSharedKey": true },
      "to":   { "requireHasSharedKey": true },
      "relation": { "sameSharedKey": true },
      "action": {
        "mode": "layoutProjection",
        "spring": "hero",
        "path": "arcAuto",
        "arcCurvature": 0.16,
        "morphCorner": true,
        "morphSurface": true,
        "scaleContentCompensated": true
      }
    },
    {
      "id": "trigger_to_hero",
      "priority": 90,
      "from": { "roles": ["Card", "Row", "Tile", "Action", "Hero"], "requireTrigger": true },
      "to":   { "roles": ["Hero", "Container", "Card", "Overlay"] },
      "action": {
        "mode": "containerMorph",
        "spring": "hero",
        "path": "arcAuto",
        "shader": "transition_glass_sweep"
      }
    }
  ],
  "enterUnmatched": {
    "spring": "cascade",
    "translateYExpr": "20 + distRank * staggerStep",
    "delayMsExpr": "clamp(distRank * 16, 0, 96)",
    "scaleExpr": "0.96"
  },
  "exitAboveTrigger": {
    "spring": "dismiss",
    "translateYExpr": "-28 - distRank * 8"
  },
  "exitBelowTrigger": {
    "spring": "dismiss",
    "translateYExpr": "32 + distRank * 10"
  }
}
```

### 2.3 `MotionVm` 可用输入变量
- 已有变量：`i`（元素索引）、`n`（元素总数）。
- 新增编排变量：`distRank`（相对触发/锚点的距离名次 `0, 1, 2...`）、`distNorm`（相对视口对角线的归一化距离 `0..1`）、`direction`（前进 `1` / 返回 `-1`）。
- 常用函数：`clamp(x, min, max)`、`smoothstep(edge0, edge1, x)`、`min`、`max`、`abs`、`sin`、`cos`、`pow`、`exp`、`cubicBezier`。
- **AGSL 着色器约束**：`action.shader` 仅填写不含路径和扩展名的着色器名（正则 `[a-z0-9_-]{1,48}`），对应包内 `shaders/<name>.agsl`，在包编译阶段强制校验存在性。

### 2.4 内置预设
| 预设 ID | 特性 | `hero` `(dampingRatio, responseSec)` |
|---|---|---|
| `fluid_morph` | 默认均衡一镜到底，轻弧线 + 逆缩放内容保护 | `(0.86, 0.42)` |
| `crisp_projection` | 干脆低过冲，高频切换响应更快 | `(0.94, 0.30)` |
| `liquid_breath` | 欠阻尼柔和弹性，更强错峰与呼吸感 | `(0.78, 0.48)` |
| `off` | 完全关闭元素编排，零帧开销 | — |

---

## 3. 分期实施进度与验证

### Phase 1（已完成 PR）
- `prism-core`：
  - `choreography/ChoreographyModels.kt`（模型、规则、预算、内置预设）
  - `choreography/LayoutProjectionMath.kt`（解析解 `SpringSolver` + 逆缩放投影 + 二次贝塞尔弧线）
  - `choreography/ElementMatcherEngine.kt`（优先级规则匹配与未匹配分区错峰）
  - `choreography/PrismChoreographer.kt`（`PrismChoreographyHost`、`Modifier.prismChoreographyElement`、`Modifier.prismChoreographyChild`、`PrismChoreographyOverlay`）
  - 集成进 `Semantics.kt`、`RecipeSurface.kt`、`SemanticRenderer.kt`、`PrismProgressiveCard.kt`
- `prism-runtime`：
  - `MotionVm.kt` 新增 `DistRank`、`DistNorm`、`Direction` 输入符号
  - 新增 `ChoreographyContract.kt`（`StrictJson` 校验、`MotionVm` 编译、AGSL 资源存在校验、`ThreadLocal<MotionWorkspace>` 复用）
  - 接入 `PackIo.kt`、`SystemContracts.kt`、`PrismPack.kt`、`ProgrammableArchetype.kt`
  - 新增 `ChoreographyEngineTest.kt` 单元测试

### Phase 2（待启动）
- 在 `AuroraKit` 与 `packages_apps_Settings` 落地 `PrismActivityTransitionBridge`，接入六大域主页 → SubSettings / Spa 二级页跨 Activity 元素变形。

### Phase 3（待启动）
- 基于 `frameworks_base_new` 的 `ITransitionPlanner` / `ActivityPlanner` 实现 `PrismWindowTransitionPlanner`，联动 `Launcher3` 桌面图标/大文件夹锚点与预测性返回。
- 在 `PrismStudio` 增加编排规则可视化编辑与实时预览面板，支持导出至 `.prism` 包。

---

## 4. 本地验证清单

1. 编译 `aurora_prism_core` 与 `aurora_prism_runtime`（Soong）：
   ```bash
   m aurora_prism_core aurora_prism_runtime
   ```
2. 运行 `ChoreographyEngineTest` 与 `ComponentMixTest`（覆盖弹簧闭式解收敛、打断速度继承、逆缩放、规则优先级、包往返与异常校验）。
3. 在 `AuroraProxy` / `PrismStudio` 上验证：快速切换底部/胶囊 Section、连续点击打断、开启系统 `ANIMATOR_DURATION_SCALE = 0` 时自动直切、以及 `apps/<pkg>/choreography.json` 覆写即时生效。
