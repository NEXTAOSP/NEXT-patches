# GOAL：液态玻璃光学内核修复 + 真机部署验收 + SpaLib 兼容层实测

> 日期：2026-12-04  
> 设备：nubia NX721J / Z60 Ultra（`cerro`，`320243913409`，Android 17 / `uwu_cerro-cp2a-userdebug`）  
> 基准审计：`docs/features/20261204-lockscreen-audit.md`、`docs/features/20261204-prism-settings-compat-layer.md`  
> 状态口径：未真机验收的一律标“未验收”；默认不 commit；禁止热推 `Settings.apk`。

---

## 目标 1：完整修复 `PrismLiquidGlass` 全部 8 处审计错误

以 `Kyant0/AndroidLiquidGlass`（Apache-2.0，来源 `/data/OpenMIUI/third-party/glass/liquify/src/main/kotlin/com/hakim/liquify/internal/Shaders.kt`）为光学算法蓝本，保留 Apache-2.0 版权与衍生声明，重写 `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt`：

1. **错误 1（挂载目标选错）**：
   - 锁屏时钟玻璃板不再直接紧贴 `FlexClockTextView` 文字边界，而是通过 `findLockClockRegion()` 优先计算**时钟 + Smartspace（`date_smartspace_view`）的联合外包容器框**并留出合理内边距（padding），确保板子边缘与可见内容齐整、不被日期/天气裁出直边；
   - QS 侧支持在 Scene 树里查找实际面板内容框（优先 `quick_settings_panel` / `qs_container` / 非全屏面板容器，带边距收束避免贴屏幕四边看不见折射边）。
2. **错误 2（折射仅在边缘成立）**：
   - 采用 Kyant0 `circleMap(1.0 - -sd / refractionHeight) * refractionAmount` 透镜剖面 + `gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord)` 连续法线场，实现从板内到厚边的真实凸透镜偏折。
3. **错误 3（8-tap 盒式模糊）**：
   - 拆分为 **下层 `blurLayer`（SurfaceFlinger 原生硬件高斯 `setBackgroundBlurRadius`）+ 上层 `lensLayer`（纯 AGSL 折射/色散/边光）** 双层分工，彻底消除 8-tap 盒式方格伪影与大半径重影，同时大幅降低 GPU 采样开销。
4. **错误 4（假色散）**：
   - 采用 Kyant0 7 波段连续光谱色散（红/橙/黄/绿/青/蓝/紫沿折射法线独立偏折并按对角象限强度调制），并夹取合理参数区间（`chromatic` 0..0.25、`refraction` 0..0.85），避免极值绿色畸变。
5. **错误 5（均匀白环高光）**：
   - 采用 Kyant0 方向性 Fresnel 边光（`dot(normal, lightDir)` 随受光方向衰减，上/左上缘最亮）+ 极窄内侧高光带 + 外侧细描边双层结构。
6. **错误 6（无交互与展开联动）**：
   - 玻璃折射、边光、圆角与背景模糊随 `expansion`（下滑展开进度）与 `press` 状态平滑联动插值；支持 `THEME_CHANGED` 热重载即时生效。
7. **错误 7（靠 1px blur 骗过 opaque 判定）**：
   - 双层结构下：下层 `blurLayer` 负责原生硬件模糊与 backdrop 捕获，上层 `lensLayer` 设置 `setBackgroundBlurRadius(0)` + `setAlpha(0.999f)`（或按 SF 捕获契约显式非透明）+ `setPostProcess(SAMPLE_BEHIND)`，不再用 1px 模糊污染采样源。
8. **错误 8（降级死代码与无能力探测）**：
   - 启动时一次性探测 `SurfaceControl.registerShader` 能力并缓存结果；删除 `applyBlurOnly` 未使用的死参数，不支持 AGSL 时直接单层走原生硬件模糊且不重复抛异常。

---

## 目标 2：编译与真机部署测试（安全优先）

1. **同步补丁**：更新 `patches/uwu/prism-consumers/frameworks-base.patch` 并 `git apply --check --reverse` 校验通过。
2. **独立后台编译**：`./build/soong/bin/uni -j8 SystemUI SpaLibGallery`，核对退出码 0 及最终产物 DEX。
3. **安全部署 `SystemUI.apk` 并验证**：
   - 确认原机备份 `/data/AuroraAOSP/.handoff/cerro-systemui-backup-20261202/` 完整、设备温度正常（< 38℃）；
   - 确认 `lock_screen_custom_clock_style=0` 避免坏表盘干扰；
   - 部署新版 `SystemUI.apk` 后检查 logcat 零崩溃，分别验证：
     - 默认参数下 **锁屏时钟组玻璃板** 与 **QS 玻璃板** 视觉截图（边界齐整、连续折射、方向性 Fresnel 高光、无方格模糊、无直边裁切）；
     - 调整 `glass.json` 参数热重载生效；
     - `lock:false` / `qs:false` 关闭开关后图层干净移除无残留；
   - 若发生任何 SystemUI 崩溃，**立刻回退原备份，绝不停留在崩溃循环**。

---

## 目标 3：同步真机测试阶段 2（AOSP `SettingsLib/Spa` 透明兼容层）

1. 使用独立测试 App **`SpaLibGallery`**（不碰 `Settings.apk`），通过 `adb install` 安装至 `cerro`。
2. 实测默认 MD3E 主题观感 → 切换 `win10-metro` 自动跨拓扑变形（含 `RegularScaffold`、`Category`、`Preference`、`SwitchPreference`、`MainSwitchPreference`、`SliderPreference`）→ 实际点击交互 → 恢复默认 MD3E。
3. 测完卸载 `SpaLibGallery`，系统零残留；全套截图证据与实测结论回填文档。
