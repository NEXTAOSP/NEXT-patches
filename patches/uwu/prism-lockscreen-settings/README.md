# prism-lockscreen-settings

锁屏侧设置页面（天气、深度壁纸）与它们的首页入口，目标 A 与 C1 的补丁集。

## 组成

| 项目 | 补丁 | 内容 |
| --- | --- | --- |
| `packages/apps/uwuSettingsExt` | `settings-ext-lockscreen-depth.patch` | `weather/LockscreenWeatherSettingsActivity.kt`（天气设置页）、`depthwallpaper/`（`PortraitSegmenter`、`WallpaperSubjectExtractorService`、`DepthWallpaperActivity`）、首页两个入口行、`Android.bp`（tflite 依赖 + assets + `-0 .tflite`）、`AndroidManifest.xml`、两份 `res/values/*.xml` |

**模型不进补丁**：四个 `.tflite` 合计约 86 MB，二进制不适合放 diff。它们来自 `reference/upstreams/penguin/settings/assets/`（Apache-2.0），用

```bash
scripts/apply-uwu-depth-wallpaper-assets.sh [--source-dir source]
```

拷贝进 `source/packages/apps/uwuSettingsExt/assets/`。脚本可重复执行，缺文件会明确失败。

`reference/upstreams/` 是树外参考检修（未纳入 git），所以模型本身不在补丁集里：换机重放时要先把 Penguin 参考树同步出来，或从任一已构建的机器上取这四个 `.tflite`。

## 应用

```bash
cd source/packages/apps/uwuSettingsExt
git apply ../../../../patches/uwu/prism-lockscreen-settings/settings-ext-lockscreen-depth.patch
../../../../scripts/apply-uwu-depth-wallpaper-assets.sh
```

## 验收

编译：`uni -j10 uwuSettingsExt`；产物 `out/target/product/cerro/system_ext/priv-app/uwuSettingsExt/uwuSettingsExt.apk` 里应能在 dex 中查到 `DepthWallpaperActivity`、`WallpaperSubjectExtractorService`、`PortraitSegmenter`、`LockscreenWeatherSettingsActivity`，`assets/` 下有四个 `.tflite`，`AndroidManifest.xml` 里有三个新组件。细节与真机未验收项见 `docs/features/20261203-prism-lockscreen-glass-depth.md`。

## 20261204 更新

- 补丁扩到 10 个文件，新增 `privapp_whitelist_org.uwuaosp.settingsext.xml`（`READ_WALLPAPER_INTERNAL`）。缺这一条时 `system_server` 会因 `Signature|privileged permissions not in privileged permission allowlist` 反复重启，实测热区冲到 96℃。
- 深度壁纸改为真正的系统壁纸读写（`getBitmap/setBitmap(..., FLAG_SYSTEM)` + `DEPTH_WALLPAPER_BACKUP.png` 备份/还原），并补 `keyguardWidgetCount()` 的 `myUserId()` 与 `runCatching` 防首页崩溃。
- 真机验收：选图 → 抠图 → 应用 → 备份 → 撤销还原 → 错误态全通；缺视差渲染层，见特性文档 §8。
