# clock — 时钟

| 项 | 内容 |
|----|------|
| 基座 | FossifyOrg/Clock（706★，2026-10 活跃） |
| 上游 | https://github.com/FossifyOrg/Clock.git |
| license | GPL-3.0 |
| 构建 | `setup-app.sh clock` → `./gradlew assembleRelease` |

## 功能核对（基座已具备）

闹钟（多组/重复/渐强）、计时器（多计时器）、秒表、世界时钟、息屏时钟、桌面小部件。

## 改造要点

- Views+Kotlin 栈：主题改 Material3 动态取色（Fossify commons 已有部分支持），底栏改悬浮胶囊（XML 布局 patch）。
- 图标走 `icons/` 管线。

## 验收

- 闹钟触发/贪睡、秒表圈速、计时器通知、世界钟时区列表不回归。
