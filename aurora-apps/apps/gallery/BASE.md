# gallery — 图库

| 项 | 内容 |
|----|------|
| 基座 | Fossify Gallery（3762★，2026-10 活跃） |
| 上游 | https://github.com/FossifyOrg/Gallery.git |
| license | GPL-3.0 |
| 构建 | `setup-app.sh gallery` → `./gradlew assembleRelease` |

## 功能核对

相册/时间线、图片编辑（裁剪/旋转/滤镜）、视频播放、EXIF、隐藏文件夹、回收站（系统权限）、
设为壁纸、幻灯片。

## 改造要点

- 图标走 `icons/` 管线；主题对齐 Aurora 取色。
- 回收站/隐藏需要 platform 签名 + `WRITE_MEDIA_STORAGE` 级权限：预装 priv-app 时在 `voltage_cerro.mk` 补 privapp-permissions。
