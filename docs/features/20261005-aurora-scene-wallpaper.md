# 场景天气壁纸（四姑娘山路线）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-10-05 |
| 开关 | `AURORA_SCENE_WALLPAPER=1`（`docs/aurora-patch-toggles.md`）；依赖 `AURORA_ALPHADROID_PERSONALIZATIONS` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- 功能一句话：选一张照片，机上抠主体，嵌进内置「山」分层场景；天空/色温跟日出日落走，雨雪雾云画在中景与人物之间。
- 设置路径：壁纸 / ThemePicker **Effects → Scene**（中文「场景」）。选图后可调天气类型与强度，点应用。
- 不做什么（边界）：不跑小米 MAML；不把静图生成短视频；v1 不做息屏—锁屏—桌面三屏连贯；抠图失败则退回「整图叠天气粒子」（不嵌山景）。

## 2. 为什么做成补丁

- 真相源在 `vendor/auroraos/`，`apply-aurora-alphadroid.sh` rsync WallpaperEffects / AlphaThemePicker；场景资产由 `apply-aurora-scene-wallpaper.sh` 生成并拷进 APK assets。
- 与现有 Pixel 风格 `WeatherService` 共存（新 `SceneWeatherService`，不替换）。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 场景包 | `vendor/auroraos/wallpapers/scene-mountain/` |
| 引擎 | `vendor/auroraos/alphadroid/WallpaperEffects/src/.../scene/` + `SceneWeatherService.kt` |
| 选择器 | `vendor/auroraos/alphadroid/AlphaThemePicker/.../WallpaperEffectsScreen.kt` |
| 生成脚本 | `scripts/generate-scene-mountain-assets.py` |
| apply | `scripts/apply-aurora-scene-wallpaper.sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` 在 alphadroid rsync **之后无条件**跑 `apply-aurora-scene-wallpaper.sh`（脚本内读 `AURORA_SCENE_WALLPAPER`：=1 拷资产，=0 从 source 拆 Scene） |
| 开关 | `AURORA_SCENE_WALLPAPER` |

干净树重放：

```bash
bash scripts/apply-all.sh
# 或：AURORA_ALPHADROID_PERSONALIZATIONS=1 时
bash scripts/apply-aurora-alphadroid.sh
bash scripts/apply-aurora-scene-wallpaper.sh
```

幂等：`packages/apps/WallpaperEffects/assets/scene/mountain/manifest.json` 存在且含 `"id": "mountain"`。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `packages/apps/WallpaperEffects/` | vendor 整树 rsync | 新 LiveWallpaper + assets |
| `packages/apps/AlphaThemePicker/` | vendor 整树 rsync | Effects 增加 Scene 页 |

不要改：`source/` 里 Google `weathereffects` 库本身。

## 5. 实现要点

- `SceneWeatherService` / `SceneEngine`：绘制顺序 sky(+grade) → far → mid → WeatherEffects 粒子 → 用户前景 PNG → near haze。
- `PortraitSegmenter`：导入时抠一次，缓存 `scene_fg.png`；mask 面积不在 3%–70% 视为失败。
- 天气：AxQuickLook；失败则 Open-Meteo（HTTPS，免 key）。
- 时间：经纬度太阳高度角，不是整点切昼夜。默认坐标四姑娘山附近（31.1°N, 102.9°E），有 last-known location 则用设备。
- MARKER：`// AuroraOS: scene wallpaper`
- 设置键：复用 `ax_effect_weather_type` / `ax_effect_weather_intensity`。

## 6. 上游更新后怎么做

1. `bash scripts/apply-all.sh`
2. 若 ThemePicker Effects 重构导致 Scene tab 丢失：对照 `WallpaperEffectsScreen.kt` 的 `EffectTab.SCENE`
3. 失败记入 `docs/TROUBLESHOOTING.md`

已知易漂移点：`RainEffect` 构造函数 `isPanAndZoomInExtendedWallpaperEffectsEnabled`；QuickLook AIDL。

## 7. 验证

- apply 后：`source/packages/apps/WallpaperEffects/src/com/android/axion/wallpapereffects/service/SceneWeatherService.kt`
- 编译：`mka AxWallpaperEffects AlphaThemePicker` 或刷 `system_ext`
- 真机：Effects → 场景；白天/夜晚色温；auto 下雨；风景大图抠失败应叠粒子不崩。

## 8. 搜索关键词

`SceneWeatherService`、`AuroraOS: scene wallpaper`、`PortraitSegmenter`、`scene/mountain`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：场景壁纸
- `docs/features/20260906-alphadroid-personalizations.md`（WeatherEffects 构造参数）
