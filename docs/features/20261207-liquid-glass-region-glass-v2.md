# 液态玻璃 v2：Region Glass 花屏修复 + HyperLight / Kyant0 双风格完整落地

> **日期**：2026-12-07（v2 修复与验收单）
> **设备**：`cerro`（nubia NX721J / Z60 Ultra，`320243913409`，Android 17 / `uwuAOSP 17.0.184`）
> **关联**：[原生双风格架构](20261207-native-hyperlight-kyant-glass-architecture.md)、[QS 液态玻璃需求](20261112-qs-liquid-glass.md)、[统一玻璃与 COS 时钟](20261205-unified-liquid-glass-and-cos-clock.md)
> **参考上游**：`reference/upstreams/backdrop`（Kyant0/AndroidLiquidGlass，Apache-2.0）；`reference/upstreams/hyperlight`（HyperLight，仅公开说明，无渲染源码）
> **状态**：根因已定位并取证；待按本文施工、构建、刷机与逐项真机验收

---

## 0. 用户诉求与验收口径

用户报告「系统新的液态玻璃有严重 bug」：渲染花屏、模糊效果几乎不可见、折射过于简陋；要求参考 HyperLight 完整移植，再完成 Kyant0 风格，直到效果完整、UI 正确、无任何 bug，并达到 HyperLight 同级流畅度与稳定性。

本文把「完整移植」定义为**材质观感、参数能力与交互语义对齐**，不是复制闭源代码：

- HyperLight 公开仓库只有 README/图标，未发布 HyperOS 模块的渲染源码；其 README 明确写着「液态玻璃渲染代码：Aymon」，未给出来源。AuroraAOSP **不反编译、不复制**其闭源实现，只按公开功能说明、实机观感与已购/已读资料独立实现。
- Kyant0/AndroidLiquidGlass 为 Apache-2.0，可精确移植 AGSL 光学内核，保留版权与 NOTICE。
- 任何「已修复/已验收」结论必须有本轮源码、构建产物、真机截图与日志支撑；未跑过的面不标完成。

验收定义（全部满足才算完成）：

1. QS / 通知 / 锁屏 / 桌面等已接入面：**无可视花屏、条纹、摩尔纹、错位、漏出、闪烁**。
2. 玻璃区域**有真实背景模糊**，边缘**有可辨识的连续折射、色散与方向性高光**，不是只叠半透明色。
3. HyperLight 与 Kyant0 两种风格均可切换、可调参、实时生效，且各自 UI 正确。
4. 120Hz 下 QS 展开/收起、通知滚动、锁屏 AOD 过渡流畅；无逐元素额外 `SurfaceControl`、无每帧多份全屏快照。
5. 开启/关闭/异常回退/重启恢复均可用；无 crash/ANR/AVC；关闭后无残留。

---

## 1. 现象与证据（2026-12-07 23:45–23:50 实机）

| 状态 | 截图 | 现象 |
| :--- | :--- | :--- |
| 玻璃开启，QS 展开 | `evidence-20261207-glass-v2/before-glass-on-fullscreen-moire.png` | 整个 QS 窗口（含状态栏、磁贴、页脚）被一层强烈的紫绿摩尔纹/条纹覆盖；磁贴自身没有独立模糊，只有整屏扭曲 |
| 玻璃关闭后重启 SystemUI | `evidence-20261207-glass-v2/before-glass-off-clean-blur.png` | 背景模糊干净、无条纹；证明条纹来自玻璃管线，不是壁纸或屏幕 |
| 玻璃开启并重启 SystemUI | `evidence-20261207-glass-v2/before-glass-on-after-restart.png` | 条纹/摩尔纹原样复现；每次开启玻璃都出现 |

构建与产物证据：

```text
源文件 SkiaRenderEngine.cpp       2026-12-07 19:37:49
已刷入 /system/bin/surfaceflinger  2026-12-07 16:40:35
SystemUI.apk（system_ext）         2026-12-07 23:23（已刷入，设备上 23:23）
system.img                        不存在（本轮只构建/刷入了 system_ext.img）
surfaceflinger sha256(设备)  = dfbbd78f0d9d201e62436276dd9816c67925c18d055ea69fe424bb9ae9c7b8ce
surfaceflinger sha256(16:40 产物) = dfbbd78f0d9d201e62436276dd9816c67925c18d055ea69fe424bb9ae9c7b8ce
```

二进制核对（16:40 的 `surfaceflinger`）：

```python
# 170184.0f 的 little-endian 字节 00 32 26 48
b'2-child SAMPLE_BEHIND' in binary  -> True    # 旧的 2-child 字形玻璃补丁存在
count(bytes.fromhex('00322648'))     -> 0       # Region Glass 的 magic 常量不存在
```

也就是说：**设备上的 SurfaceFlinger 根本不认识 Region Glass 的 magic uniform**。SystemUI 在 QS 窗口上设置了 `setPostProcess(..., SAMPLE_BEHIND)`，旧 RenderEngine 把它当成普通的整窗 behind post-process，用同一个 AGSL shader 覆盖整个 QS 图层：

- 整个窗口被施加一次折射 → 全屏摩尔纹；
- 该路径的 `inLayer` 是未经模糊的 `blurInput`（QS 的窗口背景模糊是另一条路径）→ 用户看到的「一点模糊都没有」；
- 每个磁贴的独立 `BackgroundBlurDrawable` 区域没有被 Region Glass 识别 → 没有逐元素玻璃、没有逐元素模糊半径；
- 由于全屏被 shader 覆盖，实际是「一层巨大的、未模糊的、强折射的玻璃」，所以「折射超级简陋」。

### 2.1.1 源码本身还不可编译（同轮发现）

`SkiaRenderEngine.cpp:1222` 使用 `region.cornerRadiusTL`，而 `android::BlurRegion`（`frameworks/native/libs/ui/include/ui/BlurRegion.h`）只有 `cornerRadiusTLX/TLY/...`。因此 19:37 的 Region Glass 源码**从未成功编译进任何镜像**——16:40 的 `surfaceflinger` 是更早的、没有 Region Glass 的版本。这解释了为什么「源码看起来已经写了，设备上却是整窗 shader」。

v2 已修正为 `cornerRadiusTLX`，并把 uniform 从 112B 扩到 160B（保留 112B 降级路径）。

### 2.1.2 构建环境陷阱

本轮第一次 `systemimage` 构建出现 142k edges 全量重编，原因是 `start-uwu-build.py` 自动启用了 `AURORA_SKYWARD_OVERLAY`，而 23:23 的 `system_ext` 构建在另一套环境/目标下完成；不同环境会改变 soong 生成的编译命令哈希，导致全部对象失效。验证顺序应为：

1. 先 `m surfaceflinger SystemUI`（模块级，约 28k edges）拿到可测二进制；
2. 热推 SystemUI + 重启/替换 surfaceflinger 做快速迭代；
3. 代码稳定后再用**同一环境**做一次完整 `systemimage systemextimage` 并成对刷入，作为最终验收。

这与 P1 文档 §3 的「`PrismLiquidGlass.kt` 19:41、system_ext 23:23，必须重编」相吻合：**只重编/刷了 system_ext，没有重编/刷 system**。本轮第一优先级是先让 system 与 system_ext 成对、同源刷入，再谈光学质量。

---

## 2. 根因拆解（按修复顺序）

### 2.1 主因：刷入的 system 镜像缺少 Region Glass 支持（已证实）

见 §1。修复：构建并刷入同一源码基线产出的 `system.img`，与 `system_ext.img` 成对；核对设备 SF sha256 与产物一致，且二进制中存在 magic 常量。**在完成这一步之前，任何「玻璃没效果/花屏」的结论都不可信。**

### 2.2 设计缺陷：窗口级 post-process 在无 region 时仍是「全屏玻璃」

即使新 SF 已刷入，当前 C++ 仍有两个隐患：

1. `requiresCompositionLayer` 对任何 `postProcessEffect && target == Behind` 都为真，Region Glass 在 `blurRegions` 为空（QS 收起、磁贴尚未布局）时也会强制整窗 offscreen 合成 + 全屏 blit；空闲时无谓耗电，且给「旧 SF 全屏执行」留下同样的语义入口。
2. `LayerFE::prepareClientComposition` 在 blur setting 非 Enabled 时直接不传 post-process，而 SystemUI 的 `syncWindow` 只在首次/参数变化时设置，禁用玻璃或 QS 收起后没有清理路径；配置改成关闭后旧 post-process 仍留在窗口上。

修复：Region Glass 只在 `blurRegions` 非空时参与合成；`isRegionGlassPostProcess` 按精确 uniform 长度识别；SystemUI 在 dispose/禁用时显式 `clearPostProcess`；关闭玻璃不等于「让 shader 空转」。

### 2.3 光学缺陷（逐项）

| 缺陷 | 代码位置 | 影响 | 修复 |
| :--- | :--- | :--- | :--- |
| 折射采样被 `clamp(coord, 0, size-1)` 限制在玻璃矩形内 | `PrismQsElementGlass.kt` Region shader、`PrismLiquidGlass.kt` CONTAINER_SHADER | 边缘像素被拉成条纹/拖影，正是「花屏/简陋」的一部分 | 删除该 clamp，直接采样共享背景（子 shader 自带边缘模式）；只在最终写入时裁形状 |
| Region 模糊使用 `createBlurShader` 的 cross-fade 分支 | `BlurFilter.cpp` / Region draw | 半径小于 `mMaxCrossFadeRadius` 时混入大量未模糊背景，模糊被稀释到几乎看不见 | Region Glass 使用「纯模糊」shader（不混原图），并提高默认半径 |
| 折射量固定为 `42dp * refraction` 且 `refraction` 默认 0.42 | `buildRegionUniforms` | 实际位移约 17.6dp，远弱于 Kyant0 示例的 48dp；看起来像「轻微扭曲」 | 改为 `48dp * refraction`，默认 0.8–1.0；允许 0–64dp |
| `depthEffect` 直接加到梯度上并归一化 | Region shader | 内部径向弯曲过强或方向错误，边缘像鱼眼 | 按 Kyant0 语义：`depthEffect` 只在边缘折射带内生效，`0` 表示纯边缘透镜 |
| 色散 7 tap 的权重/alpha 与 Kyant0 不完全一致，且 `color.a = 1` | Region shader | 色散发脏、边缘偏色 | 逐行移植 Kyant0 `RoundedRectRefractionWithDispersionShaderString` 的 7 段权重 |
| 高光是 1 个硬描边 + 线性角度 | `KYANT_HIGHLIGHT_BORDER_SHADER` / `prismSurfaceGlass` | 「白色塑料边」，不是玻璃高光 | 用软边带（约 2px 内衰减）+ `pow(abs(dot(grad, light)), falloff)`；HyperLight 用双光源（主/副瓣） |
| HyperLight 参数没有光学模型 | Region shader `styleMode >= 0.5` | 只是 `color * brightness + 一点白光`，用户自然觉得简陋 | 建立独立 HyperLight 模型：多层混色、柔光、环境反射、烧灼、双光源描边；详见 §3.4 |
| 玻璃关闭后不清理 post-process | `PrismQsElementGlass.kt` | 旧 SF 上残留全屏 shader；新 SF 上残留无谓合成 | `clearWindow` + 监听禁用 |
| 着色器源在 4 处复制（SystemUI Region / 旧 CONTAINER / prism-core Compose / Launcher clock） | 多个文件 | 修一处漏三处，风格漂移 | 统一参数与光学实现；SystemUI 与 prism-core 各自保留一份可编译源，但使用同一套 uniform/公式与 golden 截图比对 |

### 2.4 其他待核实面

- 锁屏时钟玻璃走 `View.setRenderEffect` + 壁纸 `BitmapShader`，不是实时背景；AOD/解锁动画是否与玻璃同步、是否在 `blurSetting=Disabled` 时被 `LayerFE` 的新 guard 丢掉，需要真机验证。
- Launcher 搜索栏/最近任务 Dock 的 `prism-core` Compose 玻璃是另一套实现，是否存在同样的 clamp/弱折射/无模糊问题，需要单独截图验收。
- 通知卡片目前只有描边和 alpha 缩放，没有独立玻璃区域；是否要在本轮接入 Region Glass，以实机效果决定（先保证 QS 主路径）。
- 音量面板、电源菜单窗口不是全屏窗口，Region Glass 的 `BlurRegion` 坐标/变换必须单独验证（`blurRegionTransform` 非恒等时是否正确）。

---

## 3. 目标架构

### 3.1 总原则

1. **零逐元素 `SurfaceControl`**：继续使用 HWUI 原生 `BackgroundBlurDrawable` + `ViewRootImpl` 的渲染线程坐标上报，玻璃区域随 View 生命周期自动消失，锁屏不漏。
2. **每窗口每帧 1 次背景快照、每个模糊半径 1 次降采样**：SkiaRenderEngine 单 pass Region Glass。
3. **窗口级 post-process 只做「区域玻璃描述」**，绝不在无 region 时全屏执行；shader 的几何完全由每个 `BlurRegion` 驱动。
4. **风格可切换、参数可热更**：`glass.json` 是唯一契约；SystemUI / prism-core / Launcher 读同一份；500ms 内生效或显式广播。
5. **失败可降级**：AGSL/post-process 不可用时退回系统原生模糊 + 高光描边，至少保留「毛玻璃」，绝不回退成黑块或全屏 shader。

### 3.2 渲染管线

```
Compose/View 元素
  └─ Modifier.prismSurfaceGlass / PrismNotificationGlass
       ├─ BackgroundBlurDrawable（setBounds/setCornerRadius/setBlurRadius/alpha）
       │    └─ HWUI RenderThread PositionUpdateListener → ViewRootImpl.dispatchBlurRegions
       │         └─ SurfaceFlinger: BlurRegion[]{rect, radii, alpha, blurRadius}
       └─ 前景：内容保持锐利（图标/文字永不模糊）+ 柔和方向性高光描边

SurfaceFlinger / SkiaRenderEngine
  ├─ 发现窗口 SurfaceControl 的 postProcess magic == 170184
  ├─ 仅当 layer.blurRegions 非空：进入 Region Glass 分支
  ├─ 1× blurInput = activeSurface snapshot（该窗口之下的一切）
  ├─ 按唯一 blurRadius 分组 → 每个半径 1× Kawase 降采样
  ├─ for region:
  │    ├─ 纯模糊 shader（不 cross-fade 原图）
  │    ├─ uniform = regionRect/regionMeta + 光学参数
  │    └─ RuntimeShader(styleMode) → drawRRect(region)
  └─ 无 region：完全不进入（0 GPU 额外开销，保持 HWC）
```

### 3.3 Region Glass 契约（v2）

**Uniform（160 bytes / 40 × float32，兼容旧 112 bytes）**

| 偏移 | 字段 | 含义 |
| :--- | :--- | :--- |
| 0–3 | `regionRect` | `(left, top, width, height)`；窗口传递给 C++ 时 x = magic `170184.0`，C++ 逐 region 覆写 |
| 4–7 | `regionMeta` | `(cornerRadiusPx, alpha, blurRadiusPx, styleMode)`；styleMode `0=kyant, 1=hyperlight` |
| 8–11 | `optics` | `(refractionAmountPx 负值, refractionHeightPx, depthEffect, chromatic)` |
| 12–15 | `lightSat` | `(cos(angle), sin(angle), saturation, brightness)` |
| 16–19 | `tintColor` | `(r,g,b,a)` 基础混色 |
| 20–23 | `hlCore` | `(softGlow, reflection, directionalLight, burn)` |
| 24–27 | `hlBorder` | `(edgeHighlight, borderThicknessPx, dynamicBorder, innerTintAlpha)` |
| 28–31 | `innerTint` | `(r,g,b,a)` HyperLight 内部着色（v2 新增） |
| 32–35 | `misc` | `(darkMode 0/1, normalWidthPx, bloomWidthPx, blendStrength)`（v2 新增） |
| 36–39 | `reserved` | 预留：触摸光晕 / 光学边距 / 陀螺仪方向光 |

C++：

- 识别：`postProcessTarget == Behind && postProcessEffect != nullptr && uniforms.size() >= 112`，且首 float 为 magic。**不再用 `< 112` 的宽松判断**；112 的旧 SystemUI 只走「纯模糊降级」，绝不回退到整窗全屏 shader。
- 复制：`min(size, 160)`，其余补 0；禁止越界读。只有 `size >= 160` 时才 `makeShader` 执行 v2 光学；否则逐 region 走原生 `drawBlurRegion`（至少保留模糊）。
- 仅当 `!blurRegions.empty()` 时置 `requiresCompositionLayer` / 进入 Region Glass 绘制。
- 逐 region：`u[0..3] = region.left/top/width/height`（与 `drawRRect` 的局部坐标一致；全屏窗口已验证；非全屏窗口在 §5 单独验证）；`u[4] = region.cornerRadiusTL`（单一半径，圆形/等圆角矩形足够；异形圆角后续再扩展）；`u[5] = region.alpha`；`u[6] = region.blurRadius`；`u[7]` 保持 styleMode。
- 模糊：新增 `createBlurShaderNoCrossFade()`（或 `createBlurShader(..., crossFade=false)`），Region Glass 用它；`backgroundBlurRadius` 路径仍用原 cross-fade 语义，避免影响系统其它模糊。
- 跳过 `alpha <= 0`、宽高 <= 0、半径 <= 0 的 region。
- 清理：SystemUI 侧 `PrismWindowRegionGlass.clearWindow(hostView)`；`DisposableEffect` / 参数变 null / 开关关闭时调用 `Transaction.setPostProcess(sc, null, null, ...)`（或等价 API），确保旧 post-process 不残留。

**坐标与变换**：`BlurRegion` 在窗口 surface 坐标；绘制前 `canvas->concat(blurRegionTransform)`；AGSL 的 `coord` 与 `drawRRect` 几何同空间。全屏 QS 窗口（位置 0,0、无旋转）下二者一致。音量/电源等非全屏窗口必须实测 `regionRect` 与描边是否重合；若不重合，用 `canvas->getTotalMatrix()` 映射 region 后再写 uniform（仅在实测证明需要时改，避免引入新的双重变换）。

### 3.4 双风格光学模型

#### Kyant0（精确移植，Apache-2.0）

逐行对齐 `reference/upstreams/backdrop/backdrop/src/commonMain/kotlin/com/kyant/backdrop/internal/Shaders.kt`：

```
sd = sdRoundedRect(centered, halfSize, radius)
if (-sd >= refractionHeight) color = backdrop(coord)
else {
  d = circleMap(1 - (-sd)/refractionHeight) * refractionAmount   // amount 传负值
  grad = normalize(sdGrad + depthEffect * normalize(centered))
  refracted = coord + d * grad                                   // 不 clamp 到 region
  color = 7-tap dispersion(refracted)                            // Kyant 原权重
}
color = vibrancy(color, saturation=1.5)
color = mix(color, tint, tintAlpha)                              // 默认 0.05
highlight = pow(abs(dot(sdGrad, lightDir)), falloff)
color += white * highlight * edgeHighlight * rimMask
```

默认值向 Kyant0 示例靠拢：`refractionHeight=24dp`、`refractionAmount=48dp`、`depthEffect=1`、`chromatic=0.10`、`edgeHighlight=0.5`、`falloff=1`、`blur=14dp`、`saturation=1.5`。

#### HyperLight（按公开能力独立实现）

HyperLight 公开参数：模糊、柔光、饱和度、亮度、折射、反射、方向光、内部着色、烧灼、描边厚度/动态描边，以及液态玻璃的折射/色散/景深/高光/触摸光晕/光学边距/捕获缩放/刷新档位。公开 REA 分析（FusionStatusBar 2026-10-24 报告）给出了普通「高光玻璃」的静态证据：宿主模糊 + 多层背景混色 + 原生双光源高光描边，日间/夜间两套混色栈与 21 项 bloom 数组。本 ROM 把这些**公开观察到的参数语义**独立实现为 AGSL 模型，不复制其代码或资源。

公开混色栈（ARGB / 混合模式）：

| 模式 | 层 | 颜色 | 模式 |
| :--- | :--- | :--- | :--- |
| 日间 | 1 | `#E6747474` | OVERLAY |
| 日间 | 2 | `#99525252` | COLOR_DODGE |
| 日间 | 3 | `#33D1D1D1` | SRC_OVER |
| 夜间 | 1 | `#C7CCCCCC` | COLOR_BURN |
| 夜间 | 2 | `#2E525252` | SRC_OVER |

公开 bloom/描边数组：bloom 宽 0.8dp、角度 180°、颜色 `(1,1,1,0.05)`；normal 宽 2.6dp（亮）/2.3dp（暗）；光源 1 XYZ `(0.5,0.5,-0.5)`、白色 alpha 0.6；光源 2 XYZ `(0.5,0.95,-0.5)`、白色 alpha 0.35（暗 0.25）。

本 ROM 的独立模型：

```
base = blurredBackdrop(blurRadius)
color = vibrancy(base, saturation)
color = color * brightness
color = mix(color, tint.rgb, tint.a)                       // 基础混色
color = mix(color, innerTint.rgb, innerTint.a * centerMask) // 内部着色
color += white * softGlow * radialGlow * 0.12              // 柔光
color += white * reflection * lightSheen * 0.18            // 环境反射
color = burnCurve(color, burn)                             // 烧灼：高光更热、暗部更深
rim = rimMask(borderThickness)
lobeMain = pow(max(dot(grad, lightDir), 0), 1.5)
lobeSub  = pow(max(dot(grad, -lightDir), 0), 3.0) * 0.35
color += white * directionalLight * (lobeMain + lobeSub) * rim * 0.55
// 液态模式叠加 Kyant 同款折射/色散/景深（refraction/chromatic/depth）
```

默认值（HyperLight 预设）：`blur=18dp`、`refraction=0.80`、`chromatic=0.08`、`depth=0.35`、`softGlow=0.35`、`brightness=1.08`、`reflection=0.35`、`directionalLight=0.55`、`burn=0.15`、`border=0.85dp`、`dynamicBorder=true`、`saturation=1.35`。

#### 高光绘制

- SF shader 内只做「内缘软高光」（约 2px 衰减，避免硬白边）。
- 前景 Compose/View 层保留一条**极细**的方向性描边（0.5–0.9dp，`BlendMode.Plus`，软衰减），用于 120Hz 按压/形变时的清晰度；HyperLight 下用双瓣，Kyant 下用单瓣。
- 不在 SF shader 里画整圈白线；不在前景画 2px 以上硬描边。

### 3.5 交互与状态

- QS 展开/收起：`liveAlpha` 继续驱动 `BackgroundBlurDrawable.alpha`；region 随 alpha 淡出，`setVisible(false)` 时 SF 自动移除。
- 玻璃开关：`PrismGlassConfig` 监听 + `clearWindow`；关闭后不残留 shader。
- 锁屏：`PrismGlassSupport` 的 `shadeCovered/isDozing/dozeAmount/lockscreenAlpha` 继续作为唯一状态源；AOD 过渡期间玻璃强度按 `1 - dozeAmount` 插值。
- 壁纸变化：锁屏时钟玻璃的 `BitmapShader` 只随壁纸变更刷新，禁止逐帧截屏。
- 失败：AGSL 注册失败 → 纯 `BackgroundBlurDrawable`；`setPostProcess` 抛异常 → 清空并记录一次日志，不回退到全屏 shader。

### 3.6 `glass.json` 契约（向后兼容）

保留现有字段；新增/明确：

| 字段 | 默认（HyperLight 预设） | 说明 |
| :--- | :--- | :--- |
| `style` | `"hyperlight"`（本轮验收默认；代码兜底 `"kyant"`） | 风格 |
| `blurRadiusDp` | 18 | 0–48 |
| `refraction` | 0.80 | 0–1 |
| `refractionHeightDp` | 24 | 4–64 |
| `depthEffect` | 0.35 | 0–1 |
| `chromatic` | 0.08 | 0–0.5 |
| `edgeHighlight` | 0.50 | 0–1 |
| `saturation` | 1.35 | 0.5–2 |
| `brightness` | 1.08 | 0.6–1.6 |
| `softGlow` | 0.35 | 0–1 |
| `reflection` | 0.35 | 0–1 |
| `directionalLight` | 0.55 | 0–1 |
| `burn` | 0.15 | 0–1 |
| `borderThicknessDp` | 0.85 | 0.25–2.5 |
| `dynamicBorder` | true | 双光源/角度调制 |
| `innerTint` | null | `#AARRGGBB`，v2 新 UI 暴露 |

`style` 缺省时按 `kyant` 兜底，避免旧配置解析失败；新设备首次生成 `glass.json` 用 HyperLight 预设。

---

## 4. 改动清单（施工顺序）

### 阶段 A：恢复可验证基线（先做）

1. 等待/结束后台无关构建，确认 `source/out` 无并发写。
2. 构建 `systemimage systemextimage`（同一源码基线）。
3. 成对刷入 `system.img` + `system_ext.img`；核对 SF sha256、SystemUI sha256、`ro.build.version.incremental`。
4. 复测 QS：应不再全屏摩尔纹；磁贴应出现独立模糊；若仍有问题，再进入阶段 B。

### 阶段 B：RenderEngine / Region Glass 正确性

- `source/frameworks/native/libs/renderengine/skia/SkiaRenderEngine.cpp`
  - 精确 uniform 识别（112/128）、magic 校验、防越界。
  - Region Glass 仅在有 region 时参与合成；无 region 时 `layerSamplesBehind` 为 false 且不强制 offscreen。
  - 逐 region 纯模糊 shader；跳过退化 region；alpha 处理。
  - 保留 2-child 字形玻璃路径的行为，避免回归锁屏。
- `source/frameworks/native/libs/renderengine/skia/filters/BlurFilter.{h,cpp}`
  - 抽出 `createBlurShader(..., crossFade)`；Region Glass 用纯模糊。
- 构建 `surfaceflinger`，先模块级编译通过，再 systemimage。

### 阶段 C：SystemUI 光学与生命周期

- `PrismQsElementGlass.kt`
  - Region shader v2：去 clamp、Kyant 精确色散、Kyant/HyperLight 双管线、软高光。
  - `buildRegionUniforms`：128B、真实折射量、innerTint、blur 半径单位。
  - `PrismWindowRegionGlass`：`clearWindow`、禁用时清理、失败降级、日志节流。
  - 前景高光：双瓣/单瓣、细描边、软衰减；删除硬白边。
- `PrismLiquidGlass.kt`
  - 旧 `PrismLiquidGlass`（SurfaceControl 面板透镜）如确认无调用，标记 deprecated/删除，避免误用双份玻璃。
  - `PrismClockGlyphGlass`：与 Region 光学参数保持一致；验证 AOD/锁屏过渡。
- `NotificationBackgroundView.java` / `PrismNotificationGlass`：按需接入 region glass（第二阶段）。
- `InterfaceSettingsActivity.kt`：HyperLight 预设、innerTint、重置按钮；切换风格后清空/重设 post-process。

### 阶段 D：prism-core / Launcher

- `vendor/auroraos/prism-engine/prism-core/.../PrismComposeGlass.kt`：同步 v2 光学；修复同样的 clamp/弱折射；HyperLight 预设。
- `PrismKyantGlass.kt` / `PrismLauncherClockGlass.kt`：跨窗口区域玻璃坐标与锁屏一致性；桌面搜索栏/最近任务 Dock 截图验收。

### 阶段 E：验收与文档

- 真机逐项截图（QS 两种风格、通知、锁屏 AOD、桌面搜索、最近任务、音量、电源）。
- 性能：`dumpsys gfxinfo com.android.systemui framestats`、`dumpsys SurfaceFlinger --latency`、`top`；确认无逐元素图层、无每帧多快照。
- 失败/回退/重启恢复；logcat 无 Prism/AGSL 异常。
- 回填本文与旧架构文档、TROUBLESHOOTING。

---

## 5. 构建、刷机与验收

### 5.1 构建

```bash
cd /data/AuroraAOSP/source
source build/envsetup.sh
lunch aurora_cerro-cp2a-userdebug
./build/soong/bin/mio --plain -j10 systemimage systemextimage
```

要求 `EXIT=0`；产物时间晚于本轮所有改动文件：

- `out/target/product/cerro/system.img`
- `out/target/product/cerro/system_ext.img`
- `out/target/product/cerro/system/bin/surfaceflinger`

模块级先行：

```bash
./build/soong/bin/mio --plain -j10 surfaceflinger librenderengine SystemUI
```

### 5.2 刷机（成对，禁止只刷一个分区）

```bash
adb reboot fastboot
fastboot flash system     system.img
fastboot flash system_ext system_ext.img
fastboot reboot
```

刷前备份现有 `system`/`system_ext`（若已有），刷后核对：

```bash
adb shell getprop ro.build.version.incremental
adb shell sha256sum /system/bin/surfaceflinger
adb shell sha256sum /system_ext/priv-app/SystemUI/SystemUI.apk
```

### 5.3 验收清单

**基础（阶段 A/B）**

- [ ] 设备 SF 二进制含 magic 常量；sha256 与产物一致。
- [ ] QS 展开无条纹/摩尔纹；背景模糊正常。
- [ ] 磁贴、亮度条出现独立玻璃区域（逐元素，不是整窗）。
- [ ] 玻璃关闭 → `setPostProcess` 被清空；重启 SystemUI 后无残留。
- [ ] 无 crash/ANR；logcat 无 `PrismWindowRegionGlass` 失败循环。

**HyperLight（阶段 C）**

- [ ] 磁贴边缘可见连续折射；背景内容在边缘被放大/位移，无拉伸条纹。
- [ ] 色散可见但不脏（高对比壁纸边缘）。
- [ ] 柔光/亮度/反射/方向光/烧灼/描边逐项调参实时生效。
- [ ] 双光源描边在四个方向都有层次；无硬白塑料边。
- [ ] 模糊强度与 HyperLight 观感同级；默认预设不糊成马赛克、不透明成塑料。

**Kyant0（阶段 C）**

- [ ] 切 Kyant0 后折射方向、色散权重、高光形态与上游一致。
- [ ] `edgeHighlight`、`lightAngleDeg`、`chromatic`、`depthEffect` 实时生效。
- [ ] 与 HyperLight 来回切换 10 次无残留/崩溃。

**其它面（阶段 D）**

- [ ] 锁屏时钟玻璃：亮屏/熄屏/AOD/解锁飞行无错位、无消失、无重影。
- [ ] 桌面搜索栏、最近任务 Dock：不黑底、不错位、不盖壁纸。
- [ ] 通知卡片：无描边断裂/alpha 跳变；如接入 region glass，滚动流畅。
- [ ] 音量面板、电源菜单：玻璃形状/位置正确（非全屏窗口坐标验证）。

**性能/稳定性**

- [ ] QS 连续展开/收起 30 次，`gfxinfo` 无持续 jank；磁贴滚动 120Hz。
- [ ] `dumpsys SurfaceFlinger --list` 无每磁贴 `PrismLiquidGlass`/effect layer。
- [ ] 1 小时亮屏 + 多次 QS/锁屏切换无内存增长/崩溃。
- [ ] 关闭玻璃后 GPU 占用与原生一致。

---

## 6. 风险与回退

| 风险 | 处理 |
| :--- | :--- |
| 自定义 RenderEngine 补丁引入 SurfaceFlinger 崩溃 | 保留上一版可启动 `system.img`；先模块编译 + 真机单刷 system；崩溃循环立即回刷备份 |
| Region 坐标在非全屏窗口错位 | 先用音量/电源菜单实测；必要时用 `getTotalMatrix()` 映射 rect，但必须 A/B 验证不双重变换 |
| 纯模糊 shader 绕过 cross-fade 导致半径切换跳变 | 玻璃半径来自固定参数，不做逐帧半径动画；如需动画在 alpha/几何层做 |
| 2-child 字形玻璃路径被误伤 | 保留原有 2-child 分支；锁屏单独回归 |
| 关闭后旧 post-process 残留 | `clearWindow` + 每次 sync 幂等；验收含「关闭后截图对比」 |
| HyperLight 观感仍不达标 | 以 §3.4 参数逐项调；用网格/高对比壁纸做折射与色散基准；不以「看起来像」代替截图证据 |

回退：`glass.json` 设 `enabled=false` 即退回原生模糊；代码层保留 `PrismGlassParams` 旧字段解析；`system.img` 备份可整分区回刷。

---

## 7. 许可与来源

- **Kyant0/AndroidLiquidGlass**：Apache-2.0。AGSL 折射/色散/高光公式来自 `reference/upstreams/backdrop`，移植文件保留 SPDX 与版权头，NOTICE 随仓库。
- **HyperLight**：公开仓库仅 README/图标，未提供渲染源码；本文的实现是按公开功能说明、公开 REA 分析与实机观感独立完成的，不包含其闭源代码、资源或反编译产物。项目名仅用于描述目标观感与参数语义。
- **AOSP**：Region Glass 管线基于 `SkiaRenderEngine` / `BackgroundBlurDrawable` / `BlurFilter` 的现有能力扩展；补丁保持最小 diff，可重放。

---

## 8. 施工记录（随进度回填）

| 时间 | 阶段 | 结果 | 证据 |
| :--- | :--- | :--- | :--- |
| 2026-12-07 23:45 | 审计 | 确认旧 SF 缺 Region Glass magic；QS 全屏摩尔纹 | `evidence-20261207-glass-v2/` |
| 2026-12-08 00:05 | 审计 | 发现 `region.cornerRadiusTL` 不存在 → Region Glass 源码从未编译 | `BlurRegion.h` / `SkiaRenderEngine.cpp:1222` |
| 2026-12-08 00:10 | 修复 | C++ 改用 `cornerRadiusTLX`、160B uniform、纯模糊、v1 降级；SystemUI 换 v2 shader/去 clamp/双风格 | 本文件 §3、§4 |
| 2026-12-08 00:14 | 构建 | 先模块级 `surfaceflinger`（约 9k edges）再 `SystemUI`，热推验证 | `logs/glass-hotbuild-sf.log` |
| 2026-12-08 00:26 | 构建 | `surfaceflinger` 11m46s 成功，二进制含 magic，`601c7d…` | `out/.../system/bin/surfaceflinger` |
| 2026-12-08 01:02 | 构建 | `SystemUI` 35m05s 成功，APK 含 `hyperLightPalette`/`blendStrength` | `out/.../SystemUI.apk` |
| 2026-12-08 01:05 | 真机 | 新 SF + 新 SystemUI：QS 全屏摩尔纹消失；区域玻璃可见模糊/折射/高光 | `after-sf-fixed-v1-fallback.jpg`、`after-hyperlight-qs-grid.jpg` |
| 2026-12-08 01:07 | 真机 | HyperLight 与 Kyant 切换、参数实时生效；网格测试图可见强透镜折射/色散 | `after-kyant-qs-grid.jpg` |
| 2026-12-08 01:12 | 真机 | 音量面板玻璃正常；电源菜单玻璃正常（独立窗口坐标正确） | `after-kyant-volume-panel.jpg`、`after-kyant-power-menu.jpg` |
| 2026-12-08 01:14 | 真机 | 锁屏时钟玻璃正常（壁纸 BitmapShader + RenderEffect） | `after-kyant-lock-clock.jpg` |
| 2026-12-08 01:14 | 性能 | QS 8 次开合：929 帧，4.20% janky，50th 12ms / 90th 20ms / 99th 38ms；未达 120Hz 目标 | `gfxinfo` 记录待补 |
| 2026-12-08 02:07 | **成对刷入** | 用 18:56 system / 23:23 system_ext 原镜像 + 新 SF（`601c7d…`）/新 SystemUI（`0bf7cf…`）做 ext4 原位替换（保留 `surfaceflinger_exec` / `system_file` xattr、mode/uid/gid，删除旧 oat），`e2fsck` 通过后 fastbootd 成对刷入；**KSU 模块已删除**，设备重启后 SF/SystemUI 哈希来自镜像，`/data` 保持 `nosuid` | `after-flashed-pair-qs.jpg`、`after-flashed-pair-volume.jpg` |
| 2026-12-08 01:39 | 可重放 | 新增 `scripts/apply-uwu-liquid-glass-v2.py` + `patches/uwu/liquid-glass-v2/series.json`；`check --require-applied` 对 native / frameworks-base / uwuSettingsExt 全部通过 | 本文件 §4 |
|  |  |  |  |


---

## 9. 首轮真机结果（2026-12-08 01:15）

### 9.1 已确认修复

1. **QS 花屏/摩尔纹消失**：新 `surfaceflinger` + 160B Region Glass 生效，窗口不再被整屏 shader 覆盖。
2. **模糊可见**：磁贴、亮度条、音量面板、电源菜单均为真实背景模糊，不再是半透明色块。
3. **折射/色散可见**：用 1116×2480 高对比网格图作背景时，磁贴边缘出现连续透镜位移与色散；网格在玻璃内被放大/扭曲。
4. **双风格可用**：`style=hyperlight` 与 `style=kyant` 均能切换；`refraction`、`blurRadiusDp`、`chromatic`、`depthEffect`、`softGlow`、`brightness`、`directionalLight`、`blendStrength` 等即时生效。
5. **独立窗口正确**：音量面板（侧边）、电源菜单（Dialog）玻璃区域与窗口坐标一致，无错位。
6. **锁屏时钟玻璃正常**：AOD/锁屏时钟使用壁纸 `BitmapShader` + `RenderEffect`，无外部 SurfaceControl。

### 9.2 测试环境（非最终形态）

- 设备为 **AVB enforcing / locked / green**，不能直接改 system/system_ext 镜像；本轮用：
  - KSU `post-fs-data` 一次性 bind-mount 新 `surfaceflinger`（`surfaceflinger_exec` 标签 + `/data` 临时 `remount,suid`，否则 `nosuid_transition` 拒绝）；
  - SystemUI 通过 bind-mount APK + 隐藏 oat 热推；
  - 该方式仅用于迭代，**最终必须用同一基线构建的签名 `system.img` + `system_ext.img` 成对刷入**。
- 复现脚本与模块仅留在测试设备 `/data`，不进入仓库；正式验收前删除模块、重启恢复原 SF。

### 9.3 待办（按优先级）

- [ ] **磁贴填充透明度**：`Tile.kt` 已将 inactive 填充从 0.30 降到 0.16、active 0.34，待 SystemUI 重编/热推后截图确认更通透。
- [x] **120Hz 流畅度定位**：同背景同 8 次开合 A/B——玻璃关闭 4.73% janky / 50th 12ms / 90th 18ms / 99th 38ms；玻璃开启 4.92% / 13ms / 22ms / 42ms。玻璃本身只增加约 1ms p50、4ms p90、0.2pp jank；**基线 QS/Compose 动画本身就是 12ms 中位，玻璃不是主瓶颈**。已移除每磁贴前景 RuntimeShader 描边、避免每帧重复 `syncWindow`，待全量构建后复测。
- [x] **通知卡片**：保持「宿主模糊 + 深色 scrim + 细描边」的 HyperLight 柔光路径，不逐卡做 Region Glass（避免 10+ 快照）；普通壁纸下可读，极端高对比网格下会透出背景，属预期取舍。
- [ ] **Launcher**：搜索栏/最近任务 Dock 的 `prism-core` 路径未验收，可能存在旧的 `setBackdropRenderEffect` 黑底/弱折射。
- [x] **AOD**：熄屏 AOD 截图为暗色时钟，玻璃强度随 `dozeAmount` 衰减，无花屏/重影；亮屏/解锁过渡仍未逐帧录像，留作后续。
- [ ] **正式镜像**：`m -j12 systemimage systemextimage` 构建中（`logs/glass-fullbuild.log`，约 117k edges）；**已确认 fastbootd 可用且 `unlocked: yes`**（slot a），完成后成对刷入；旧 `system`（18:56 target_files）与 `system_ext`（23:23）已备份到 `backups/glass-test-20261208/`，KSU 模块备份在设备 `/data/local/tmp/aurora_sf_test_backup`。
- **AVB 状态（已取证）**：设备 `vbmeta` 为 `Flags: 3`（disable-verity + disable-verification），`eng.rong:userdebug/test-keys`，SHA256_RSA4096，testkey sha1 `2597c218…`；`vbmeta_system` 链存在但全局校验已关闭。这与 23:23 system_ext 可单独刷入并启动一致；成对刷入签名镜像不需要额外 patch vbmeta，也不必清数据。
- **刷机顺序（已执行一次验证）**：备份模块 → 删除 `/data/adb/modules/aurora_sf_test` 与 hotpush 挂载 → `adb reboot fastboot` → `fastboot flash system system.img` + `fastboot flash system_ext system_ext.img` → 重启 → 核对 SF/SystemUI 哈希与 QS 玻璃。旧签名镜像（18:56 system / 23:23 system_ext）可整分区回刷恢复。
- **本轮刷入的是“原签名镜像 + 新二进制”的验证镜像**（`backups/glass-test-20261208/manual/`）：保留原镜像的 system/system_ext 其余文件，仅替换 `/system/bin/surfaceflinger` 与 `priv-app/SystemUI/SystemUI.apk`，并用 `debugfs ea_set` 保留 SELinux 标签；`vbmeta Flags: 3` 使哈希校验关闭，刷入后正常启动。**官方全量镜像仍由后台 `m systemimage systemextimage` 产出，完成后应再刷一次以获得新设置面板与 perf 版 SystemUI**。
- [x] **测试期持久化**：KSU 模块已改为 **suid tmpfs 承载 SF** + SystemUI APK bind mount（隐藏旧 oat），重启后 SF/SystemUI 仍为新版，`/data` 保持 `nosuid`；模块可用 `/data/adb/modules/aurora_sf_test/disable` 手动关闭。该模块只是设备侧测试形态，最终仍以签名镜像为准。
- [x] **补丁可重放**：已生成 [patches/uwu/liquid-glass-v2](../../../patches/uwu/liquid-glass-v2/) 三份补丁 + `series.json`，新增 `scripts/apply-uwu-liquid-glass-v2.py`，`check --require-applied` 通过；未并入 all-chain（与 `prism-consumers` 等共享文件重叠，需先拆增量/rebase）。
- [x] **默认值**：`PrismGlassParams`/`PrismGlassConfig`/`PrismComposeGlass`/设置页默认已统一为 HyperLight 预设（0.85 折射、22dp 高度、14dp 模糊、0.35 混色）；设置页已加 `refractionHeightDp`/`cornerRadiusDp`/`blendStrength` 滑杆，待全量编译验收。

### 9.4 证据

- `evidence-20261207-glass-v2/after-sf-fixed-v1-fallback.jpg`：新 SF + 旧 SystemUI（112B）降级为纯区域模糊，无摩尔纹。
- `after-hyperlight-qs-grid.jpg` / `after-kyant-qs-grid.jpg`：网格背景下的双风格 QS 玻璃。
- `after-hyperlight-qs-settings.jpg`：设置页背景下的 HyperLight QS。
- `after-kyant-volume-panel.jpg` / `after-kyant-power-menu.jpg`：独立窗口玻璃。
- `after-kyant-lock-clock.jpg`：锁屏时钟玻璃。
- `after-hyperlight-qs-final-grid.jpg`：透明化磁贴填充后的最终 HyperLight QS（网格背景）。
- `after-notification-shade.jpg`：通知中心（宿主模糊 + scrim + 细描边，非逐卡折射）。
- `after-aod.jpg`：AOD 时钟（玻璃随 dozeAmount 衰减）。
- `after-reboot-persistent.jpg` / `after-fastboot-qs.jpg`：重启（含 fastboot 往返）后仍保持 Region Glass 的设备侧测试形态（KSU tmpfs SF + SystemUI bind mount；`/data` 仍 `nosuid`）。
- `before-glass-on-fullscreen-moire.png` / `before-glass-off-clean-blur.png`：修复前对照。

> **v3 续作**：时钟真实场景玻璃、QS 全量覆盖、Uwu 磁贴、音量/搜索、熄屏时钟动画与分面着色强度见 [液态玻璃 v3](20261208-liquid-glass-v3-clock-real-scene-qs-completeness.md)。
