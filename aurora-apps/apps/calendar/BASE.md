# calendar — 日历

| 项 | 内容 |
|----|------|
| 基座 | Etar（Etar-Group/Etar-Calendar，2607★，2026-10 活跃） |
| 上游 | https://github.com/Etar-Group/Etar-Calendar.git |
| license | GPL-3.0 |
| 构建 | `setup-app.sh calendar` → `./gradlew assembleRelease` |

## 为什么是 Etar 而不是 Fossify Calendar

- Etar 原生走 **CalendarProvider**：系统日历必须（小部件、DAVx5、其它应用共享数据）。
- Fossify Calendar 用自有数据库，作为系统预装会割裂。

## 功能核对

月/周/日/议程视图、事件编辑、提醒通知、CalDAV（经 DAVx5）、桌面小部件。

## 验收

- CalendarProvider 读写、重复事件、全天事件、提醒准点不回归。
