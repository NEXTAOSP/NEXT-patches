# 原生 QS 的实时液态玻璃

更新于 2026-11-14。首个 QS 区域已接入源码，统一构建与真机验证待执行。

## 用户目标

在 uwuAOSP 的类原生 QS 面板上实现 HyperLight 风格的液态玻璃，保留 QS 的功能、布局与操作逻辑。首批覆盖的具体材质区域在接线时明确，可包含磁贴、亮度条、媒体卡片；不顺带更换整套 QS 框架。

- 玻璃采样真实后景，按形状与厚度改变采样坐标，产生边缘透镜、放大/压缩和可调色散。
- 高光与玻璃形状、光照方向和后景协同；仅叠白边、渐变或提高透明度不足以满足目标。
- 后景随实际内容变化更新，QS 展开、滑动、旋转时保持采样位置连续。只折射壁纸或展开时截一张图不等于动态跨窗口效果。
- 模糊是可选辅助参数。将模糊半径设为 0 后，折射仍须可见。
- 文字、图标、触控目标与无障碍语义保持正确；折射材质后面的画面，而不是把前景文字和整个 QS 内容一起扭曲。

HyperLight 是用户指定的效果参考；目前仅取得其公开说明仓库，未读取实现或完成实机效果对照，不能宣称已经复刻相同算法和视觉结果。

## 已核对的参考源码

- **Backdrop / AndroidLiquidGlass**：Apache-2.0，revision `eb4a0ea2e17542ea28c2e71088f7dd9acf77aad5`。实际透镜实现位于 [Lens.kt](https://github.com/Kyant0/AndroidLiquidGlass/blob/eb4a0ea2e17542ea28c2e71088f7dd9acf77aad5/backdrop/src/commonMain/kotlin/com/kyant/backdrop/effects/Lens.kt)。适合参考透镜数学、形状与材质组合；Compose 中存在背景 source，不代表它能自动读取其他应用窗口。
- **HyperSpring**：Apache-2.0，revision `0d83979a1199edd69666d511877cb6402f750180`。[GlassShader.java](https://github.com/olilio3/HyperSpring/blob/0d83979a1199edd69666d511877cb6402f750180/app/src/main/java/com/icehome/up/cc/GlassShader.java) 存在采样坐标位移及分 RGB 采样，确有折射/色散逻辑；[CcGlass.java](https://github.com/olilio3/HyperSpring/blob/0d83979a1199edd69666d511877cb6402f750180/app/src/main/java/com/icehome/up/cc/CcGlass.java) 用排除自身窗口的截图作为背景，并以至少 300ms 的间隔限制采样。它的光学效果可以参考，这条截图输入路径不能直接作为 Aurora 实时 QS 的最终方案。
- 本地检出分别为 `reference/upstreams/backdrop/` 与 `reference/upstreams/hyperspring/`，通过项目代理下载。保留来源和许可声明，实际采用的代码在实现文档中逐项标明。

## 技术方向与待验证项

核心问题包含两部分：**获得正确的 QS 后方画面，以及对这份画面执行折射着色器**。仅给 QS View/Compose 添加 RenderEffect，通常只能处理该绘制层已有的输入内容，不能因此假定其他应用的 Surface 已包含在输入中。

优先评估合成端的区域背景效果：

1. SystemUI 提供材质区域的形状、位置、圆角、透明度与光学参数，跟随 QS 动画更新。
2. 在 SurfaceFlinger / RenderEngine 的合成路径中，针对这些区域采样后方已合成画面，执行折射、高光与可选模糊，再合成清晰的 QS 前景。
3. 保持原有模糊能力独立；不能通过全局替换 BlurFilter 使所有窗口改变材质，也不能让“blur=0”同时关闭玻璃。
4. 复用纹理/渲染资源，按内容和区域变化更新，避免常规路径反复 CPU 截屏、Bitmap 回读或每块磁贴独立抓屏。

## 当前源码

设置 → 显示 → 快速设置玻璃。开关按用户保存在 Secure `aurora_qs_glass`，默认关闭。经典通知栏的 `qs_frame` 是首个材质区域。展开时 SystemUI 在前景下方放置合成层，复用 `SurfaceControl.registerShader` 和 `setPostProcess(SAMPLE_BEHIND)`，以实时合成后景生成边缘折射与 RGB 色散。效果层接通后将该阶段的通知栏模糊半径设为零。关闭、退出 QS、锁屏、休眠、系统关闭跨窗口效果或合成层创建失败时，释放效果层并回到原有材质。

SurfaceFlinger 将后景着色器路由到客户端合成，RenderEngine 在首个后景效果前初始化离屏画面，后续效果读取独立快照。两条路径分别处理零模糊及多个效果的输入同步。源码通过 `frameworks-base.patch`、`frameworks-native.patch`、`settings.patch` 重放，待验证目标包括 `SystemUI`、`Settings`、`surfaceflinger`。其他 QS 容器以及多区域和应用底栏接入仍待移植。

需要特别验证：单个 QS Surface 内多个区域的正确输入、重叠材质的顺序、自身画面递归采样、屏幕旋转与缩放、HDR/色彩空间、受保护内容的既有系统规则，以及后台应用是否实际持续提供新帧。Compose 库不会自动完成这些跨窗口连接。

## 验收

- **零模糊测试**：用高对比网格/文字背景，模糊为 0 时，玻璃边缘仍产生可定位的线条弯折与放大/压缩。
- **折射消融测试**：同一背景下关闭折射、保留其他材质参数，确认几何位移消失；排除只有染色或高光的假象。
- **动态测试**：用持续渲染且带帧标识的测试背景验证更新，再验证实际应用/视频；区分背景生产者暂停与玻璃采样停滞，不能以静态壁纸演示代替。
- **交互测试**：验证展开/收起、磁贴点击与编辑、亮度拖动、媒体控制、方向切换、锁屏进入，以及关闭功能后的原版行为。
- **性能测试**：同机同条件对照关闭/开启效果的帧耗时、合成开销、输入更新延迟与持续功耗；按实测确定设备支持范围，不预先宣称全机型或 120fps。
- **失败与降级**：允许关闭或回到明确标示的基础材质，但基础模糊模式不能作为“液态玻璃已通过”的验收结果。

## 落地约定

当前阶段先验证原生 QS 区域的真实后景折射与同步，再扩展共用材质和应用适配。

相关记录：[新版设计](../AURORA-REBUILD.md)、[源码布局](../SOURCE-LAYOUT.md)、[排障记录](../TROUBLESHOOTING.md)。
