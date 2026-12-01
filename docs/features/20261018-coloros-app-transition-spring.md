# ColorOS 17 应用开合弹簧（v2：打断 + 预见式 + 放慢）

> **状态（2026-10-18 v2.1）**：默认 **启用**（`LAUNCHER_COLOROS_APP_TRANSITION_SPRING=1`）。  
> 文件夹弹簧仍禁用（`LAUNCHER_COLOROS_FOLDER_SPRING=0`）。  
> v2.1：打断几何连接 + 开合背景模糊（待编推验收）。

## 范围

| 路径 | 改动 | ColorOS 锚点 |
|------|------|----------------|
| 关闭 / 回桌 `RectFSpringAnim` | XY/scale **200 / 0.82**（Y damp **0.8**） | `ji.u` |
| 打开进度时长 | `APP_LAUNCH_DURATION` **580**（v1 的 420 手感 FAIL） | `ji.o` stiff≠ms |
| 打开中打断回桌 | live `mColorOsLaunchWindowBounds`→`startRect` + cancel open + **`mColorOsBreakConnect`→ColorOsBreakSpringConfig** 400/1 | `ji.p` + `connectFromPriorAnimIfNeeded` 近似 |
| 预见式返回收口 | `fromPredictiveBack` → **ColorOsPredictiveSpringConfig** 200/0.85 | `ji.q` |
| 开合桌面模糊 | `getBackgroundAnimator` depth+effect-layer；关闭 `ScalingWorkspaceRevealAnim` blur layer（pref） | `OplusDepthController` BLUR 0..180 近似 |

未含：七通道 `CustomRectFSpringAnim` 整引擎；`OplusBlurManager` material。

## 开关 / 脚本

- Toggle：`LAUNCHER_COLOROS_APP_TRANSITION_SPRING`
- Patch：`vendor/plasmaos/launcher3/patches/patch_coloros_app_transition_spring.py`（维参同步；打断/时长以 source 树为准）

## 验收

1. 点图标打开：应明显慢于 v1（420ms），接近 ColorOS 尾段 settle。  
2. 打开中上滑：用更硬 400/1 收口，不断裂硬切。  
3. 预见式返回确认：用 200/0.85 收口到图标。  
4. 普通手势回桌：仍为 ji.u。

## 热推

```bash
m Launcher3QuickStep -j8
# adb root (ksu) 后
bash scripts/hotpush-launcher.sh
```
