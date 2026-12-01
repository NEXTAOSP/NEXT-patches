# files — 文件管理器

| 项 | 内容 |
|----|------|
| 基座 | Material Files（zhanghai/MaterialFiles，9148★，2026-09 恢复活跃） |
| 上游 | https://github.com/zhanghai/MaterialFiles.git |
| license | GPL-3.0 |
| 构建 | `setup-app.sh files` → `./gradlew assembleRelease` |

## 功能核对

复制/移动/压缩解压（zip/tar）、SAF、root 访问、OTG U 盘、多标签、书签、存储分析。

## 改造要点

- 图标走 `icons/` 管线；主题 M3 对齐。
- root 模式依赖用户自刷的 Magisk/KSU，功能保留但默认隐藏。
