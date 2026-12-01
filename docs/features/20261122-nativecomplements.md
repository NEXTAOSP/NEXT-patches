# NativeComplements 原生移植

基线为 AuroraAOSP 的 uwuAOSP 17.0.182。界面组件来自 [NativeComplements 0.12.17 源码](https://github.com/AIXINJUELUOAI/NativeComplements/tree/f15c0b1007d25706c1a0cab2af4ef2a20530ee1b)，使用其 Compose Material 3 Expressive 主题、标题栏、分组、开关和滑块。准备脚本保留 Apache-2.0 许可证及上游署名。ROM 使用独立包名 `org.auroraaosp.nativecomplements`，可与用户原有的上游模块安装共存。

## 当前接入

- **状态栏上下位置**。普通状态栏内容及锁屏状态栏的图标和运营商文字支持 −32 到 +32 dp。偏移应用在内容视图，保留系统栏高度和刘海布局。
- **状态栏图标大小**。通知图标与指定系统状态图标可独立设为 80% 到 120%。放大受原生绘制范围约束。保持原生系统电池、时钟、信号及通知堆叠指示的绘制逻辑。
- **桌面双击息屏**。双击内置 Launcher3 Quickstep 的空白网格后由 SystemUI 请求休眠，默认关闭。桌面先校验手势、网格与当前页面，SystemUI 再校验当前用户、真实 Launcher UID、前台任务、显示器、锁屏和请求时效。触摸探索启用时维持原有手势。

设置按 Android 用户保存。状态栏三个值可在应用内恢复默认，恢复时删除显式值。SystemUI 在切换用户时重读设置。

## uwu 已有路径及移植进度

- 横屏双栏由 uwu 产品已继承的 SystemUI 横屏覆盖启用。保留其产品默认布局。
- 手电、短信验证码、剪贴板链接和蓝牙音频建议已有 SystemUI 原生入口和 uwu 设置。旋转建议已有 AOSP 控制器和 Aurora 开关；上游统一建议按钮的位置、尺寸、时长、拖拽以及小窗联动仍需按实际宿主核对。常亮和地点建议待接入。
- 当前 freeform 与外屏桌面是小窗的系统基础。扇形菜单、迷你窗、贴边隐藏、通知及链接路由、单窗静音仍待移植。
- 弹幕通知和历史、游戏助手、后台管理、图标适配、来电与短信规则、应用加速度传感器策略、边缘防误触、导航栏沉浸、信号显示及 Alive 场景仍待接入。系统的基础游戏、缓存冻结、屏蔽号码和壁纸管线是对应功能的复用点。
- Aurora 互联改为 NectarLink 派生会话加上系统 ZeroTier。待补齐本项目的原生功能后再接入 NativeComplements 入口和页面组件。

## 重放与验收

先准备界面组件，再重放三项目补丁。

```sh
bash scripts/prepare-uwu-nativecomplements.sh
python3 scripts/apply-uwu-nativecomplements.py check
python3 scripts/apply-uwu-nativecomplements.py apply
python3 scripts/apply-uwu-nativecomplements.py check --require-applied
python3 scripts/start-uwu-build.py --jobs 4 AuroraNativeComplements SystemUI Launcher3QuickStep
```

准备脚本接受已包含锁定提交的 Git 检出作为可选参数。已有目录与准备内容一致时可重复运行。撤销命令为 `python3 scripts/apply-uwu-nativecomplements.py revert`。

设备验收包含深浅色、动态取色、中文与英文、字体放大、横竖屏、锁屏与解锁切换、用户切换和恢复默认。双击息屏需检查空白格、图标或小组件、普通长按、快速翻页、多指、锁屏、外屏和触摸探索。
