# weather — 天气

| 项 | 内容 |
|----|------|
| 基座 | Breezy Weather（breezy-weather/breezy-weather，11607★，2026-10 活跃） |
| 上游 | https://github.com/breezy-weather/breezy-weather.git |
| license | LGPL-3.0 |
| 构建 | `setup-app.sh weather` → `./gradlew assembleRelease` |

## 功能核对

多天气源（默认 Open-Meteo 免费无 key；中国源和风/彩云等可配 key）、逐小时/逐日预报、
气象预警、空气质量、日出日落、桌面小部件、Material 3 风格。

## 改造要点

- 默认源设 Open-Meteo，位置定位默认关。
- 主题接 Aurora 取色；图标走 `icons/` 管线。
