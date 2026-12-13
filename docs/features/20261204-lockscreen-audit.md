# 锁屏液态玻璃与锁屏能力审计（2026-12-04）

状态：**审计完成，修复未开始**。本文只记录实测证据、错误定位与修复方案，所有条目在真机复验前一律视为"未修复"。

设备：nubia NX721J / Z60 Ultra（`320243913409`，1116×2480，Android 17 / SDK 37，构建 `uwu_cerro-cp2a-userdebug`）
证据：`docs/features/evidence-lockscreen-glass.png`（旧极值参数）、本轮锁屏实拍、`uiautomator` 94 节点转储

---

## 一、实测证据

1. **锁屏当前状态**：时钟 `19:35`、Smartspace 日期 `12月4日…` + 天气 `9°C`、一张 QQ 群通知卡、屏幕中部一个孤立的解锁图标、底部充电说明。
2. **玻璃板实际落位**：贴着时钟文字的外框，右侧被日期/天气的边界切掉一截（板子边界与可见内容不对齐）。
3. **锁屏视图树**（`uiautomator dump`，94 节点）关键 id：
   - `com.android.systemui:id/scene_window_root`、`scene_container_root_composable`（Scene 锁屏宿主，`ComposeView`）
   - `notification_stack_scroller`、`notificationShelf`、`expandableNotificationRow`、`shared_notification_container`
   - `date_smartspace_view`、`time`、`keyguard_header`、`keyguard_indication_area`
   - `cutout_space_view`、`backgroundDimmed`、`backgroundNormal`
   - **不存在**：`end_buttons`、`keyguard_bottom_shortcuts`（手电/相机）、任何 media 容器、锁屏小组件容器
4. **Studio 会话目录** `/data/data/org.prismengine.studio/files/prism/` 为空 → `PackSnapshot.pack == null`（与锁屏无关，但同一轮发现，见附录）。

---

## 二、液态玻璃的八处错误（现实现 `frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt`）

### 错误 1：挂载目标选错

- 现状：`findLockClockView()` 全树挑"最大且可见的 `*Clock*` 视图"，即时钟文字本身；`PrismGlassSupport.attachLockToShade(LocalView.current.rootView)` 把板子钉在它身上。
- 为什么错：玻璃板必须覆盖"有内容可折射"的区域，并且要能在边缘露出背景偏移。挂在一个只描文字外框的 `TextView`/`FlexClockTextView` 上，板内全是壁纸、板边正好压着相邻的日期与天气，既看不到透镜也看不到边光，还被相邻元素边界切出直边。
- 正确做法：玻璃属于**容器级**元素，不属于文字级元素。时钟玻璃板应挂在"时钟组容器"（时钟 + Smartspace 的整体 frame），或干脆挂在通知堆叠、媒体卡、底部快捷区。

### 错误 2：折射只在边缘成立，板内位移恒为 0

- 现状：`rim = 1 - smoothstep(0, max(0.55R, 2), -d)`，`bend = normal * depth * refraction * rim * rim`。
- 为什么错：`rim` 在板内部为 0，位移为 0，等于"一块圆角模糊 + 一圈凸起"。真实玻璃的位移场沿 SDF 法线连续变化：中心 0，向边缘单调增大，并在边缘处有最大偏折（按透镜剖面，通常是 `pow`/`1-cos` 型而非 `smoothstep` 的二次衰减）。
- 正确做法：用归一化 SDF（`nd = clamp(-d / thickness, 0, 1)`）构造位移剖面 `profile = pow(nd, p)`，位移沿法线积分；边缘再叠加一层"压缩感"（外向法线 + 反向采样），这才是 iOS 26 / Kyant 那种"玻璃厚边"。

### 错误 3：模糊是 8-tap 盒式，不是高斯

- 现状：`blurSample()` 用 1 + 4 + 4 个点、权重 `4/2/1`、归一化 1/16。
- 为什么错：小半径尚可，半径 20+ 时出现方形块、方向性重影与色带；玻璃的"厚度感"依赖平滑的高斯尾部。
- 正确做法：可分离高斯（横竖各一趟，9–13 tap，`sigma ≈ radius/2`），或用 `SurfaceControl` 的原生 `setBackgroundBlurRadius` 做背景层、shader 只做折射与边光（两层分工）。若必须单 pass，至少 16–25 tap 环形采样并按半径调制权重。

### 错误 4：色散是假的

- 现状：`color.r = blurSample(p - bend * (1 + split)).r`，R/B 通道共用同一采样点，只缩放位移系数。
- 为什么错：真实色散是不同波长折射率不同 → 沿法线方向的**位移量差**。现在只有在大位移（≥几十 px）的边缘才见 1px 彩边，日常几乎不可见。
- 正确做法：三通道各用独立位移场 `bend_r = bend * (1 + k)`, `bend_b = bend * (1 - k)`，`k` 与 `refraction`、`nd` 相关，中心为零、边缘最大；色散强度做成参数（`chromatic` 0–0.25）。

### 错误 5：边缘高光是均匀环，没有朝向

- 现状：`highlight = pow(rim, 4) * edgeHighlight`，无论上下左右一样亮。
- 为什么错：看起来像白色描边，不是玻璃的 Fresnel 边光；真实边光与法线朝向、观察方向相关，且上边缘通常最亮（受光方向）。
- 正确做法：`fresnel = pow(1 - dot(normal, viewOrLightDir), n)`，再叠加一层"内侧极窄的高光带"（`1 - smoothstep(0, 1.5, -d)`）与一层"外侧细描边"。参考 penguin `GlassRim.kt` 的双层结构。

### 错误 6：没有形变与按压响应

- 现状：参数只读 `glass.json`，无 press / drag / morph。
- 为什么错：液态感的核心是"形状会跟随交互流动"，静止的圆角矩形永远像贴纸。
- 正确做法：接 `liquidGlassPress` 那一套（弹簧 `dampingRatio 0.62 / stiffness 520`，松手回落 `0.38 / StiffnessMediumLow`），对 `cornerRadius`、`tint alpha`、`refraction` 做联动插值；滚动通知时按位移做轻微 skew。

### 错误 7：捕获通道靠"骗过 opaque 判定"

- 现状：`setBackgroundBlurRadius(layer, 1)` + `setPostProcess(..., SAMPLE_BEHIND)`，注释里明说是为了让 SurfaceFlinger 走离屏捕获。
- 为什么错：依赖 SF 内部对 "opaque solid fill" 的判定细节，换个版本/换个合成路径就失效；而且 1px 模糊会污染采样源。
- 正确做法：glass layer 必须位于捕获源之上并显式请求 backdrop：`setPostProcess(SAMPLE_BEHIND)` 且 `setBackgroundBlurRadius(0)`；若 SF 要求非空 layer 才走捕获，就改为"下层 blur layer + 上层纯 shader layer"两层结构（penguin `GlassBackdrop.kt` 即是这种分工），不要用 1px blur 当开关。

### 错误 8：降级路径有死代码，且没有真正的能力探测

- 现状：`applyBlurOnly(params, density, depth, radius)` 里算出的 `depth` 完全未使用；能力判定靠"抛异常再降级"。
- 为什么错：异常驱动的降级会在首帧吞掉一帧并留下半初始化 layer；`depth` 死参数说明降级路径没真正设计过。
- 正确做法：启动时探测（`SurfaceControl.registerShader` + 一次 1×1 试渲染），结果缓存；不支持则直接走 blur-only 且不建 shader；所有参数都进 `glass.json`。

---

## 三、挂载矩阵（修好光学之后按此落位）

| 区域 | 挂载目标（id / 类型） | 现状 | 备注 |
| --- | --- | --- | --- |
| QS 面板 | `quick_settings_panel`（回退 `qs_frame`） | 已接 | 整块胶囊，参数可独立 |
| 锁屏时钟组 | 时钟 + Smartspace 的**容器**（Scene `ComposeView` 内的 clock container，非 `FlexClockTextView`） | 错（挂在文字） | 需先在 Scene 树里定位容器 |
| 通知卡片 | `notification_stack_scroller` 内每张 `expandableNotificationRow` | 未接 | 逐卡玻璃，圆角跟随卡片 |
| 通知 Shelf | `notificationShelf` | 未接 | 单块玻璃 |
| 底部快捷区 | `end_buttons` / `keyguard_bottom_shortcuts` | **树内不存在** | 需先补控件 |
| 媒体卡 | media 容器 | **树内不存在** | 需先补控件 |

---

## 四、锁屏缺失能力清单（按实测树对照）

1. **没有手电/相机快捷按钮**（`end_buttons` 类节点缺失），屏中部只有一个孤立解锁图标，位置与语义都不对。
2. **没有媒体播放器卡片**，无 media session 宿主，锁屏无法控制播放。
3. 通知**没有"清除全部"**按钮，没有分组折叠/堆叠动画，`notificationShelf` 只有单层。
4. Smartspace 只显示 `9°C`，**没有降水/风力扩展**，没有点按进入天气，也没有"即将下雨"这类事件行。
5. **没有锁屏小组件容器**（Scene 支持但未开），用户无法在锁屏放小组件。
6. **AOD 与表盘联动未开**（`doze_always_on=0`），AOD 不显示时钟样式，也没有抬手渐显。
7. **时钟样式与天气行互斥**：用户手选样式（`lock_screen_custom_clock_style=73`）后，Prism 天气行不跟随该样式（`WeatherTextView` 只被 `keyguard_clock_*.xml` 引用，Scene 锁屏树里为 0）。
8. **指纹区只有静态图标**，无 UDFPS 光斑/波纹动效（本机未登记指纹，无法验收动效）。
9. **时钟下滑到通知区的过渡**没有模糊/透明度联动，文字与玻璃板没有一起位移。
10. 通知卡**没有深度阴影与玻璃叠层**，与壁纸背景直接贴合，层次单薄。

---

## 五、修复顺序与验收标准

### 阶段 1：光学内核重写

- 用 **Kyant0/AndroidLiquidGlass（Apache-2.0）** 的 AGSL 位移场/色散实现替换自写 shader；保留 NOTICE 与来源说明。
- 结构按 **penguin（Apache-2.0）** 拆三层：`blur region`（背景模糊）+ `rim`（边光）+ `press`（形变）。
- 验收：同一参数下与参考渲染并排对比（边缘偏移量、边光强度、色散宽度可量化）；`glass.json` 六个参数逐项扫描截图。

### 阶段 2：换挂载点

- 时钟玻璃板改挂时钟组容器；通知卡与 Shelf 增加玻璃；QS 保持。
- 验收：板子边界与可见容器严丝合缝（截图比对边缘像素），开关 `lock:false` 时能干净移除、无残留 layer。

### 阶段 3：补锁屏控件

- 底部快捷区（手电/相机）、媒体卡、"清除全部"、Smartspace 扩展行、锁屏小组件容器、AOD 联动。
- 验收：逐项开关可用、可关闭恢复默认，无 ANR/崩溃，AE（`dumpsys gfxinfo`）不高于基线 +2%。

### 阶段 4：过渡与联动

- 下滑过渡、通知滚动的玻璃流动、按压弹簧。
- 验收：连续 3 次下滑/上滑录屏，帧间无跳变；极值参数下不触发过热（温度与帧率同时记录）。

---

## 六、许可与红线

- **Kyant0/AndroidLiquidGlass**：Apache-2.0，可直接引入 shader 文本，保留 NOTICE。
- **penguin**：Apache-2.0（仓库内 `reference/upstreams/penguin`，`dialer/LICENSE` 为 AOSP Apache-2.0），可参照结构与参数。
- **liquidtab**：GPLv3，**禁止拷码**，只允许观感对照（`reference/upstreams/liquidtab`）。
- 自写代码保留 `SPDX-License-Identifier: Apache-2.0`。

---

## 七、已知遗留（本审计未覆盖）

- 极值参数（`refraction=1.0 blur=30 edge=1.0 chromatic=0.5 tint=#5514FF8A corner=40`）下的绿色透镜现象属于参数越界放大，修复时需重新给合理区间与夹取。
- QS 整窗覆盖问题（`R.id.quick_settings_panel` 在 Scene 取不到，回退 `qs_frame`）仍在。
- Scene 锁屏树与 `NotificationShadeWindowView` 不同源（时钟 hook 拿不到 detached 模板），容器定位必须在 Scene 树内做。

---

## 附录：同轮发现的 Studio 缺陷（与本审计同一轮真机测试）

`org.prismengine.studio` 的会话目录为空时 `snapshot.pack == null`，属性页显示"该主题未声明可编辑属性"，内置 MD3E 的 `properties.json`（10 项）永远读不到。修复：启动时若无 active pack，就激活内置 `md3-expressive.prism`；"恢复默认"也从 `session.reset()`（删除 active 文件，回落到无属性的编译期 baseline）改为激活内置包。
