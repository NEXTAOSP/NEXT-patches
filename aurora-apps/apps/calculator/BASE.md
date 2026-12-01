# calculator — 计算器

| 项 | 内容 |
|----|------|
| 基座 | **Vanilla**（sosauce/Vanilla，原 CuteCalc；300★，2026-10 活跃，F-Droid） |
| 上游 | https://github.com/sosauce/Vanilla.git |
| license | GPL-3.0 |
| 包名 | `org.auroraos.calculator`（namespace 保持 `com.sosauce.vanilla`） |
| 构建 | `setup-app.sh calculator` → `./gradlew :app:assembleDebug` |
| 补丁 | `patches/0001-aurora-vanilla-glass-and-rebrand.patch`（213 行纯文本）+ 图标部署 |

## 基座沿革（2026-10-08，一天三换，按用户要求）

1. OpenCalc（归档 `apps/calculator-opencalc/`）→ 用户要功能更强的
2. Multi-Calculator（归档 `apps/calculator-multi/`）→ 用户要 Vanilla 的 UI/动画；
   本基座遗留两个修复：FloatingWindow.exit 防 removeView 崩溃守卫（上游 bug）、
   Firebase/GMS 剥离方法（见 TROUBLESHOOTING）
3. **现役 Vanilla**：Kotlin/Compose，Material 3 Expressive（material3 1.5.0-alpha29 +
   BOM 2026.09），正中"安卓 17 MD3 + 动画"要求

## Aurora 定制（已真机验证 NX721J / API 37）

1. **毛玻璃历史卡片**：Vanilla 的历史 = 整个计算器屏拖手柄下滑移出、后面垫历史页。
   补丁把历史页标 `auroraHazeSource`，计算器屏加 32dp 顶部圆角 + Haze
   （surface 72% tint + blur 24dp）→ 拖动时历史在玻璃卡片后透出。中间态已真机截图确认。
2. **包名** `org.auroraos.calculator`；名称 Calculator/计算器（功能性命名）。
3. **图标**：Aurora 紫容器 #E9DDFF + M3 计算器 glyph（文本补丁内）。

## Multi-Calculator 功能移植评估（待办）

Vanilla 是纯计算器（标准+科学行+历史+小部件）。Multi-Calculator 独有：
程序员计算、单位换算、健康计算、工具箱（指南针/尺子）、悬浮窗、日期计算等
（均为 Java Views 独立 Activity）。移植策略：作为独立 Activity 拷入 Vanilla 工程
（M3 动态取色主题下观感可接受），入口加 Vanilla 侧边/长按菜单。工作量：每个
功能半天量级，按需排期。悬浮窗如需保留：先修 exit 崩溃（守卫写法见
`apps/calculator-multi/upstream` 的 FloatingWindow.java，已改好可直接拷）。

## 构建环境

同 `aurora-apps/README.md`。无 submodule、无额外本地配置；gradlew 缺执行位由
setup-app.sh 自动 chmod。AGP 9.4.1 自动补装 SDK 组件。
