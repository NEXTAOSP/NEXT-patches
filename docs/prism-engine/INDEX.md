# Prism 引擎规范（上游同步目录）

- 同步日期：2026-12-04
- 来源：`/data/OpenMIUI`（上游仓库原名 OpenMIUI，现行名 PrismEngine），全仓 Apache-2.0
- 同步方式：整目录只读镜像，不得在本目录内修改内容；落地差异写进 docs/features 与本仓库 ADR

## 权威关系

| 文档 | 地位 |
| --- | --- |
| docs/prism-engine-architecture.md | 现行唯一架构依据（2026-11-27 确立） |
| docs/prism-refactoring-roadmap.md | 现行重构路线（M1–M6） |
| docs/prism-aosp-integration.md | 现行 AOSP / uwuAOSP 接入指南 |
| docs/prism-pack-v1.md + prism-pack-v1.schema.json | .prism 包契约 |
| notes/open-work.md、notes/status.md | 里程碑进度与真机验收记录 |
| AGENTS-upstream.md、README-upstream.md | 上游治理与总览 |
| docs/ui-kit-first-architecture.md | 已归档（2026-11-27），仅作演进脉络溯源 |
| docs/coolapk-research-openmiui.md、mi-theme-*、flclash-theme-research.md、minecraft-os-theme-plan.md、p0-theme-studio.md、studio-* | 调研与早期工作室记录，非现行为准 |

## 与树内模块的对应

| 上游 | 本仓库 |
| --- | --- |
| prism-core | external/aurora-prism-engine/prism-core → Soong aurora_prism_core |
| prism-runtime | external/aurora-prism-engine/prism-runtime → Soong aurora_prism_runtime |
| prism-studio / prism-system-bridge / prism-importers-legacy / bundled-themes | external/aurora-prism-studio/* |

## 落地差异与已做的取舍（2026-12-04）

1. PaletteMode.Dynamic 在树内是「壁纸动态色」：resolvePrismColorScheme() 走 dynamicDarkColorScheme/dynamicLightColorScheme，即 Monet 壁纸取色，不是固定 seed。树内已移除 MaterialKolor 依赖，这是唯一的动态实现。
2. 两套色板并存是矛盾的根源：Prism 页面跟壁纸 Monet 走，非 Prism 页面跟 Aurora 固定色（aurora_*）走，同一次浏览里两套配色并存。
3. 已加的配色策略（本仓库自有落地层，未改上游文本）：
   - 新增 prism-core/.../PrismColorPolicy.kt：PRISM_FOLLOW_SYSTEM_COLORS（Settings.Secure，默认 1）。
   - resolvePrismColorScheme() 优先级改为：主题包显式配色 > 用户开关 > 壁纸 Monet。
   - 「主题包显式」= palette != Dynamic（Seed/Exact/Oled），或 roles/darkRoles 写了任一角色；这种情况永远用包的颜色，用户开关不覆盖。
   - 「用户开关」默认开 = 跟随宿主 MaterialTheme.colorScheme，Prism 页与系统主题同色；关掉 = 回到壁纸动态色。
   - 开关入口：uwuSettingsExt 界面设置 → 外观 → 跟随系统配色。
4. 内置 md3-expressive.prism 的 tokens 只有 {"palette":"Dynamic"}，未给 seed，属于「跟随系统」范畴；要让某个包强制自己的配色，在 tokens.json 写 "palette":"Seed" 加 "seed":"#RRGGBB" 即可。
5. 全参数化控件配方与沙盒 AGSL 着色器（2026-12-05，已同步回上游 `/data/OpenMIUI` 架构与 Pack v1 规范）：
   - `archetype.json` 支持可选 `controlRecipe`（参数化 `switch` / `slider` / `choice` 几何与交互形态）及 `shaders`（绑定包内 `shaders/<name>.agsl`，32 KiB 上限，Android 13+ `RuntimeShader` 沙盒执行 + 失败哈希缓存回退）。
   - 三套现有主题（`md3-expressive`、`win10-metro`、`hyperos-miuix`）已全部用显式 `controlRecipe` 重写，`hyperos-miuix` 附带 `shaders/hyper_sheen.agsl` 示例着色器。详见 `docs/features/20261205-prism-parametric-controls-and-agsl.md`。

以上均为代码与构建通过、真机未验收状态。
