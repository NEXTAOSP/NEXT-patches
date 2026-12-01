# 截图边框

源码已接入 uwuPrism，待统一构建和真机验收。

- Prism 截图页提供边框入口，可选石墨黑和瓷白，预览后保存。PNG 写入相册的 Pictures/uwuPrism，原截图保留。保存取消或失败时清理未完成的 MediaStore 项。
- 预览与导出共用边框比例和圆角计算。导出限制为长边 4096 px、约 800 万像素，限制额外 Bitmap 内存开销。
- 参考酷安 74210631 的带壳截图方向。当前为原创通用边框，帖子所用 Snapmod .mod 文件仍未取得。
- 重放使用 `prism.patch`，构建目标为 `uwuPrism`。验收覆盖竖屏、横屏、旋转、返回取消、相册可见性、存储失败与原图保留。[移植说明](../../patches/uwu/first-five/README.md)
