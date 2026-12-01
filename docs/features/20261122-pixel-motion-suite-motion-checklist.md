# PixelMotionSuite · 范围 1：桌面动效（Motion）完整功能清单

> 状态：**§6.1/§6.2 通过**（主机单测 + `Launcher3QuickStep` 编译）；**§6.3 真机未签**（设备曾在 recovery，未跑动效对照）  

> 对照上游：`reference/upstreams/pixelmotionsuite` @ `a44acb2`（2.3.16）  
> 本文件是 Motion 移植与验收的唯一勾选表。未列入的代码（死代码/他范围）不得顺带搬入。  
> 总计划：[20261122-pixel-motion-suite.md](20261122-pixel-motion-suite.md)  
> 自检（2026-11-22）：对照 `a11/motion` 全部 11 个源文件与 `install()` 调用树；三开关覆盖；死代码 `installRecentsDock`/`syncToSpring`/`staggeredWorkspace` 已排除；Splash/Dock/AOD 已划出。认为无漏项后开始移植。

## 0. 范围边界

### 0.1 属于本范围（设置页「桌面动画」三开关）

| 原 prefs key | 默认 | 用户文案 | Aurora 拟议 Secure/prefs |
|--------------|------|----------|---------------------------|
| `motion_icon_transition` | 开 | 应用开关动画 | `launcher_pixel_motion_icon` |
| `motion_workspace_dip` | 开 | 桌面元素错落下沉 | `launcher_pixel_motion_workspace` |
| `motion_page_recoil` | 开 | 翻页超出回弹 | `launcher_pixel_motion_page` |

总闸：`LAUNCHER_PIXEL_MOTION=1`（apply 链）；总闸关则三开关均不生效，且不得改动默认开合曲线。

### 0.2 明确不属于本范围（禁止本轮实现）

| 项 | 归属 | 说明 |
|----|------|------|
| `motion_splash_layers` 启动页图标分层 | 范围 4 Splash | `HomeSplash` / `ShellSplash` / `LaunchOrigin` |
| Overview Dock / 任务搁架 / Dock 小窗 | 范围 2 Recents | `RecentsMotion` 等；`Motion.installRecentsDock` **无调用点**，勿搬 |
| 全屏息屏壁纸 / AOD 亮度 / 十秒 | 范围 3 AOD | `AmbientAodModule` |
| `syncToSpring` / `staggeredWorkspace` | 死代码 | 2.3.16 `install()` 未调用；现行路径是 `shiftWorkspace` |
| LSPosed / 模块 APK / XSharedPreferences | 交付禁区 | 改为源码补丁 + Settings |

### 0.3 互斥与前置

- 与 `LAUNCHER_COLOROS_APP_TRANSITION_SPRING` **互斥**：开启 Pixel Motion 图标动效时，ColorOS 开合弹簧不得同时改同一批弹簧/时长。
- 目标桌面：uwu **Launcher3 QuickStep**（非 NexusLauncher 907 包名）。
- 关闭任一子开关后，对应行为必须恢复库存 Launcher 路径；关闭总闸后无残留 translation / 自定义 OverScroller。

---

## 1. `motion_icon_transition` — 应用开关动画

### 1.1 打开：Android 10（Launcher 701）时序（普通全屏图标）

**适用条件**（`OpeningIconSource.matches`，须全部满足）：

- [ ] 点击视图是 `BubbleTextView`
- [ ] 父链上存在 `Workspace` **或** `Hotseat` **或** `ActivityAllAppsContainerView`（主屏 / 底栏 / 抽屉）
- [ ] 目标窗口矩形近似全屏：`left/top == 0`，宽高等于 root 宽，高度与 root 差不超过底部 stable inset
- [ ] 目标最短边大于图标源矩形最长边
- [ ] 不匹配：非 BubbleTextView、非全屏、文件夹/小部件/跨用户等 → **不**走 A10 时序，走 1.2 默认曲线

**时序选择**（`OpeningTiming.select`）：

| 条件 | 代号 | 横移(ms) | 纵移(ms) | 图标淡出(ms) |
|------|------|----------|----------|--------------|
| 图标上沿在目标中心下方，**或** 图标中心与目标中心纵距 &lt; 一格 `cellHeightPx` | `LOWER_OR_NEAR_CENTER` | 250 | 450 | 50（自第 25ms） |
| 其余 | `UPPER` | 360 | 200 | 40（自第 25ms） |

**公共时长**（相对 450ms 总时钟）：

- [ ] 总主动画 **450 ms**（非 500/635）
- [ ] 窗口缩放 `SCALE`：450ms，A10 exaggerated 曲线（Piecewise 控制点见 `MotionCurve` / `OpeningContentTest`）
- [ ] 裁切中心/宽高/圆角 `CROP_AND_RADIUS`：375ms，同一 A10 exaggerated
- [ ] 横/纵位移用 A11 aggressive 立方（0.2,0,0,1）按上表本地时钟
- [ ] 有系统启动遮罩时：窗口仍用上述运动时序；遮罩取色/分层属范围 4，本项只保证运动曲线仍套用

**起步对齐**（`OpeningStart.advance`）：

- [ ] 匹配到 A10 时序后，读取外层 AnimatorSet 中图标 ValueAnimator 所在子组的 `startDelay`
- [ ] 将根动画 `currentPlayTime` 推进到 `delay + 16` ms（模拟 701「第 16 毫秒」）
- [ ] 仅当根已 start、delay==0、且尚未越过该帧时推进；否则跳过
- [ ] 日志可核对：`A10 icon start` / `A10 LOWER_OR_NEAR_CENTER` / `A10 UPPER`

**窗口裁切**（2.3.16 README）：

- [ ] 从桌面/底栏/抽屉打开时，窗口内容使用启动器计算的裁切范围（勿再引入会破坏裁切的旁路）

**上游单测锚点**：`test/OpeningContentTest.java`（曲线采样 + 源匹配）

### 1.2 打开：非 A10 匹配时的默认曲线

- [ ] 总时长：库存 500ms × **1.27** → **635 ms**
- [ ] 各属性本地时钟同比例放大：dx 360→≈457，dy 200→≈254，scale 450→≈572，crop 375→≈476
- [ ] 曲线：位置 A11 aggressive；scale/crop A11 exaggerated（Piecewise）
- [ ] `windowRadius` 用未分段的 A11 exaggerated 全长

### 1.3 回桌：图标锚定与弹簧参数

触发：`RectFSpringAnim.start`，且弹簧监听器中存在**关闭中**的 `FloatingIconView`（`mIsOpening==false` 且有 `mOriginalIcon`）。

- [ ] 几何门槛：起止矩形有正宽高；且（有拖拽进度 **或** `iconGeometry`：起点高>宽，终点相对起点明显缩小）
- [ ] 若库存 tracking 为 CENTER(1) 或 BOTTOM(2)：改为 TOP(0)，`mCurrentY = start.top`
- [ ] 标记该弹簧为 fixed home icon target（禁止随后 reveal 再改目标）
- [ ] 启动后将 X/Y 弹簧刚度 **200**、阻尼比 **0.8**（替换 Pixel 17 的 450/400 近临界）
- [ ] 按松手速度(dp/ms)与拖拽比例算 `landingTarget` 过冲目标；用 `landingDamping` 二分求 Y 轴阻尼
- [ ] 每一帧跟踪过冲峰值；首次越过目标且速度反向后，将阻尼打到 **1.0**（保留一次过冲、抑制二次晃动）
- [ ] `cancel` / 结束时清理 fixed/landing 状态

### 1.4 回桌斜抛方向（2.3.8 / `HomeFling.redirect`）

- [ ] 仅当 `calculateEndTarget` 判定为 **快速回桌**（`HOME` + fling + 未取消）且随后 `createWindowAnimationToHome` 产出的弹簧
- [ ] 在 `RectFSpringAnim.start` 之后：保留原生弹簧合速度模长，方向改为松手速度 `(releaseX, releaseY)` 的二维方向
- [ ] **不改**：正上抛（releaseX==0）、纯水平、慢拖、切应用、进多任务、PiP、非 fling
- [ ] **不改**：图标落点、缩放、前后景回弹逻辑本身（只改起步速度矢量）
- [ ] 上游单测：`test/HomeFlingTest.java`

### 1.5 斜抛 vs 水平快切（2.3.9 / `HomeFling.diagonalSwitch`）

条件（须全部满足才把 `NEW_TASK` 改成 `HOME`）：

- [ ] 原生结果已是 `NEW_TASK`
- [ ] fling 且未取消
- [ ] 末速度竖直分量 == 传入的 endVelocity，且 `vy < 0`
- [ ] `|vx| > -vy`（偏水平）且 `-vy > |vx| * tan(15°)`（偏离水平超过 15°）
- [ ] 竖屏、内屏 displayId=0、非 atomic、非触控板、全手势导航、home 未禁用
- [ ] `getHomeTarget()` 允许为 `HOME`
- [ ] 15° 以内保持 `NEW_TASK`；慢拖/停顿/向下/横屏等不改判
- [ ] 跟随 `motion_icon_transition`；不扩张触摸区；不强行边缘任务翻页

### 1.6 Reveal 缩放配合

- [ ] `ScalingWorkspaceRevealAnim` 与已标记的 home icon 弹簧配对时：workspace/hotseat 上使用 `SCALE_INTERPOLATOR` 的 ObjectAnimator 改为 **100ms + DecelerateInterpolator(1.35)**
- [ ] 禁止对该固定目标弹簧做 reveal-scale **retarget**（跳过 retarget 更新）

### 1.7 自适应图标分层运动（`IconLayers`，属开关动画，非启动页）

**开启动画路径**：

- [ ] 从 `FloatingIconViewHelper.getFloatingIconView` / 首次 `FloatingIconView.update` 建立 opening frame
- [ ] 仅自适应图标（非文件夹）：分别持有前景/背景 Drawable
- [ ] 打开时背景覆盖：`openingBackgroundCoverage`（约 progress 0.14→0.96 从满盖到揭开）
- [ ] 非「A10 且需整体淡出」时：强制 floating alpha/相关参数，使分层自绘主导
- [ ] 与范围 4：`HomeSplash.nativeFrame` 为真时本帧不抢绘（协调点，范围 4 未接入前保持可空实现）

**关闭/回桌路径**：

- [ ] 弹簧 start / icon factory `setAnimation` 时登记 closing frame
- [ ] 关闭背景覆盖：`backgroundCoverage`（约 0.04→0.80 淡入）
- [ ] A10 前景抛掷弹簧：`A10ForegroundSpring`（刚度 200，阻尼 21.213203，目标按窗口位置映射到 60×75px）
- [ ] 接近桌面图标尺寸且正在靠近时：把屏幕空间位置与速度交给 `LandingForegroundSpring`（ω=√200，阻尼比 0.55）
- [ ] 速度投影到行进方向 ≤0 时 `settle()` 抑制后续振荡
- [ ] `onAnimationEnd`：若落地回弹未结束，最多再等约 520ms×durationScale，每 16ms 轮询后再真正结束
- [ ] `fastFinish` / `recycle`：取消尾迹、抬代际，避免泄漏
- [ ] 绘制：先让库存画任务内容，再 clipPath 内画背景层 + 平移后的前景；关闭时前景跟窗口原点方块而非 A17 居中缩短路径

### 1.8 调试探针（可选，默认可编译进 debug）

- [ ] `HomeSwipeProbe` / 日志 tag `PixelFling239`：每次启动器进程最多 6 次左上快抛采样（指横移、窗心横移、松手、弹簧 16/48/96ms）
- [ ] 不含应用名与触摸内容；缺测不补零
- [ ] 正式 user 构建可关日志，但 1.4/1.5 行为仍须在

---

## 2. `motion_workspace_dip` — 桌面元素错落下沉 / 上升

现行实现入口：`shiftWorkspace`（**不是**未调用的 `staggeredWorkspace`）。

### 2.1 触发

| 场景 | 方向 | 触发点 |
|------|------|--------|
| 上滑回桌且存在 sibling 弹簧 + FloatingViewHomeAnimationFactory | **下沉 sink**（落到 translationY=0） | `playAtomicAnimation` 之后 |
| 侧滑返回提交回家 | **下沉**，固定强度速度 6 | `LauncherBackAnimationController.startTransition` |
| 匹配打开动画构造（含 A10/默认曲线 runner） | **上升 rise**（负向抬起） | 打开 runner 构造之后 |
| `Launcher.onResume` 且桌面仍抬起 | **下沉** 纠正 | resume |

### 2.2 运动对象与参数

- [ ] 当前页 shortcuts/widgets 容器（或整页）、**整个 Hotseat**、可选 workspace 搜索条（`search_container_workspace`，且不在 hotseat 内）
- [ ] 底栏额外延迟 15ms；搜索条 15ms；页内容 0ms
- [ ] 基础位移：`60dp * (0.2 + 0.9 * |v|/22)`；从底栏点开时底栏距离 ×**1.45**
- [ ] 弹簧：`SpringAnimationBuilder` 刚度 **150**、阻尼 **0.7**、minVisibleChange 1
- [ ] 页内按行额外位移：越靠上越多，`extra = offset * 0.35 * height`（height 由 cellY 归一化）
- [ ] rise：从 `min(current,0)` 抬到 `-distance`；sink：从抬起位置（或预置 `-distance`）落到 0
- [ ] 动画中暂时关闭 workspace/page/hotseat 及最多 5 层祖先的 clipChildren/clipToPadding/clipBounds，结束恢复
- [ ] 同一 Launcher 上新动画取消旧 `AnimatorSet`
- [ ] 打开时留下抬起；回桌/返回/resume 收回；关开关后不得残留非零 translationY

### 2.3 打开来源记忆

- [ ] `QuickstepTransitionManager.getActivityLaunchOptions` 记录本次是否从 Hotseat 内点击，供底栏 1.45× 使用

---

## 3. `motion_page_recoil` — 翻页超出回弹

实现：`PageRecoil` 替换 Workspace 的 `OverScroller`。

- [ ] 仅 `Workspace`（不是任意 PagedView）
- [ ] 手指 UP 且正在拖拽时进入 releasing；`snapToPage` 在 releasing 且非即时、非 firstLayout、非切换状态、非 modal、页数≥2 时介入
- [ ] 保留原生目标页与 dx；仅在方向一致且 `start+dx==end` 时加过冲
- [ ] 过冲量：`pageOvershoot(width, spaceBeyond, releaseVx)` 后再 `min(abs(dx)/3)`，再 × **0.765**；&lt;3px 放弃
- [ ] 自定义插值：先越过目标再弹簧回落（`MotionCurve.PageSpring`）；避免中途落到精确最终像素导致 PagedView 提前停
- [ ] 边缘页：短暂放宽 min/maxScroll 画出 peek，帧后还原，不激活独立边缘/Google Feed 手势
- [ ] 保留触摸打断与目的页；关开关后恢复库存 scroller
- [ ] 上游逻辑锚点：`MotionCurve.pageOvershoot` / `PageSpring`

---

## 4. 总闸与设置 UX

- [ ] 设置入口（FeatureSettings / Launcher 杂项）：三个子开关 + 说明；改后重启 Launcher 生效（与上游一致）
- [ ] 三开关默认开（与上游 prefs 默认一致）
- [ ] apply：`LAUNCHER_PIXEL_MOTION`；与 ColorOS 弹簧互斥检测（一边开则另一边跳过或失败并明确日志）
- [ ] 不预置 LSPosed；不依赖 `dev.pixelmotion.a10.recents` 包名 prefs

---

## 5. Aurora 落点对照（移植时填「已接线」）

| 清单节 | uwu 落点（预期） | 状态 |
|--------|------------------|------|
| 1.1–1.2 打开曲线 | `QuickstepTransitionManager` + `PixelOpening` + `LauncherAnimationRunner` | **已接线** |
| 1.3 回桌弹簧 | `RectFSpringAnim` + `PixelHomeSpringController` | **已接线**（含 dragFraction） |
| 1.4–1.5 fling | `AbsSwipeUpHandler` + `HomeFling` | **已接线** decide/bind + 15° |
| 1.6 reveal | `ScalingWorkspaceRevealAnim.kt` | **已接线**（100ms + Decelerate + 禁 retarget） |
| 1.7 分层 | `FloatingIconView` / `ClipIconView` / `PixelIconLayers` | **已接线** |
| 1.8 探针 | `HomeSwipeProbe` | 可选；未接线（正式行为不依赖） |
| 2.x workspace | `PixelWorkspaceShift` | **已接线** rise/sink/back/resume/hotseat |
| 3.x page | `PixelPageRecoil` + `Workspace`/`PagedView` | **已接线** |
| 4 开关 | Settings + strings + `LAUNCHER_PIXEL_MOTION` 互斥 | **已接线** |

---

## 6. 验收程序（本范围完成定义）

每项勾选必须有**证据**（代码锚点或真机步骤结果）。缺一项不得进入范围 2。

### 6.1 静态 / 单测级

- [x] Opening 曲线与 `OpeningTiming` 选择与上游测试向量一致（`OpeningTimingHostTest` PASS，2026-11-22）
- [x] `HomeFling.redirect` / `diagonalSwitch` 断言与 `HomeFlingTest` 一致（`HomeFlingHostTest` 152 项 PASS）
- [x] `pageOvershoot` 单调性抽检（含于 OpeningTimingHostTest smoke）
- [x] 源码中无 Xposed API；无对 `installRecentsDock`/`syncToSpring`/`staggeredWorkspace` 的新调用（vendor/source pixelmotion 检索）
- [x] ColorOS 弹簧与 Pixel Motion 互斥：`apply-aurora-pixel-motion.sh` 双边开则 exit 1；toggles 默认 ColorOS=0 / PixelMotion=1

### 6.2 编译

- [x] `Launcher3QuickStep` 编译通过（`uwu_cerro-cp2a-user`，`aurora-uwu-build-20261122-090033-448356`，exit 0，~01:41；产物 `out/target/product/cerro/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk`）。此前 `getVelocity`/`getValue` 已改为 start 参数 + `OnAnimationUpdateListener`；`aop.img` Make/Soong 双轨已清 `vendor/nubia/cerro/Android.mk`
- [x] 总闸/子开关关闭路径：`apply-aurora-pixel-motion.sh` 在 `LAUNCHER_PIXEL_MOTION=0` 时 skip；运行时开合/错落/翻页均经 `PixelMotionPrefs.iconEnabled|workspaceEnabled|pageEnabled`（prefs 默认 true，关开关后走库存分支）

### 6.3 真机（逐条，关总闸对照）

**图标开合（1.x）**

- [ ] 主屏左上 / 右下同一应用：打开时序可区分（偏 UPPER / LOWER），手感接近 A10
- [ ] 底栏、抽屉网格打开普通应用同样走分层开合
- [ ] 非全屏/小部件等不误用 A10 全屏时序
- [ ] 回桌：一次过冲后稳定，无明显二次晃动
- [ ] 斜抛回桌：轨迹方向跟松手二维方向，不绕飞过图标
- [ ] 近水平快切仍切任务；偏上超过 15° 回桌
- [ ] 自适应图标开合过程中前景可相对背景位移；关闭后前景有短尾迹再落定
- [ ] 打开秒表 → 上滑停在多任务：卡片时间继续走（回归 2.3.16 裁切/上滑）
- [ ] 关 `motion_icon_transition`：上述定制消失，库存动效恢复

**桌面错落（2.x）**

- [ ] 打开应用：页/底栏上移；从底栏打开时底栏位移更大
- [ ] 上滑回桌 / 侧滑返回：整块下沉归位
- [ ] 异常抬起后回前台 resume 能收回
- [ ] 关 `motion_workspace_dip`：开合不再抬桌；无残留偏移

**翻页回弹（3.x）**

- [ ] 快速翻页越过目标后再回弹；慢速近目标几乎无过冲
- [ ] 边缘页轻微 peek，不误进负一屏手势
- [ ] 翻页中途手指按下可打断
- [ ] 关 `motion_page_recoil`：恢复库存吸附

**总闸**

- [ ] `LAUNCHER_PIXEL_MOTION=0` 或三开关全关：与移植前一致
- [ ] 与 ColorOS 弹簧不同时生效

### 6.4 完成签署

| 项 | 填写 |
|----|------|
| 清单条款总数（可勾选项） | §6 验收项为主；§1–4 为行为规格 |
| 已通过 | §6.1 全部；§6.2 全部（2026-11-22） |
| 未通过 / 豁免（须理由） | §6.3 真机未跑（cerro 当时在 recovery，无系统 UI 对照） |
| 签署「可进入范围 2」 | 否（待 §6.3 真机） |

---

## 7. 本范围源码文件索引（上游）

| 文件 | 角色 |
|------|------|
| `.../a11/motion/Motion.java` | 总装、回桌弹簧、打开曲线、workspace shift、fling 挂钩 |
| `OpeningTiming.java` / `OpeningStart.java` / `OpeningIconSource.java` | A10 打开 |
| `MotionCurve.java` | 曲线、落地阻尼、翻页弹簧、背景覆盖 |
| `HomeFling.java` / `HomeSwipeProbe.java` | 斜抛与 15° 规则 |
| `IconLayers.java` / `A10ForegroundSpring.java` / `LandingForegroundSpring.java` | 图标分层运动 |
| `PageRecoil.java` | 翻页回弹 |
| `test/OpeningContentTest.java` / `HomeFlingTest.java` | 回归向量 |

---

## 8. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-11-22 | 初版：自 2.3.16 源码与 README 拆出 Motion 全量可勾选清单；排除 Dock/AOD/Splash 与死代码 |
| 2026-11-22 | Motion 代码接线完成：`apply_pixel_motion.py` 可重放；主机单测 PASS；§6.2/§6.3 未签 |
| 2026-11-22 | §6.2 PASS：`Launcher3QuickStep` user 构建成功；SpringAnimation API 修复合入；§6.3 仍待真机 |
