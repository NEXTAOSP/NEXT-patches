# UDC 黑圆：常显验证 + 钉在当前界面视觉顶部

## 1. 背景

Nubia Z60 Ultra (`cerro`) 屏下前摄。为去掉横屏整侧 cutout 空隙，`patch_cerro_clear_udc_cutout.py` 清空了 `config_mainBuiltInDisplayCutoutRectApproximation`。之后系统自带的 HWC A8 / `DisplayCutoutView` 不再画出可见黑圆。

## 2. 黑圆一开始看不见：显示问题，不是镜头没开

前置 camera id 已是 `"1"`，和 overlay 配置一致。`CameraAvailabilityListener` 的 front-facing 回落只是保险。

真正挡住绘制的是：

1. 清空 bounding rect 后 `DisplayCutoutView.hasCutout()` 为 false → 窗体 `GONE` / `WRAP_CONTENT` 高度 0。
2. HWC decoration 走 **A8 coverage**，不是不透明 RGB 填色。
3. `PRIVATE_FLAG_IS_ROUNDED_CORNERS_OVERLAY` 会把 RGB fill 从截图/合成里藏掉。

验证手段：SystemUI 启动后常显一层 **不用** rounded-corners overlay flag 的 `View` 画黑圆。能看见 = 合成/窗口问题。位置确认后再改回仅前摄 `showCameraProtection` + `enableShowProtection` 缩放/人脸 rim。

## 3. 横屏贴充电口 / 应对调 90/270

WM 对 `TYPE_NAVIGATION_BAR_PANEL` 的 gravity 是**逻辑坐标**。自然顶边（UDC）对应：0→TOP，90→LEFT，180→BOTTOM，270→RIGHT。

误写成 90→RIGHT / 270→LEFT 时，两种横屏都会落在 USB 短边。180 的 BOTTOM 本来就是对的（倒置后镜头在逻辑底边）。

## 4. 真相源

| 路径 | 角色 |
|------|------|
| `vendor/plasmaos/systemui/patches/patch_udc_camera_protection.py` | ScreenDecorations overlay + 转屏 relayout |
| `vendor/plasmaos/systemui/patches/patch_cerro_clear_udc_cutout.py` | 横屏空隙：空 RectApproximation |

## 5. 验证

- 竖屏：黑圆在镜头/屏幕上方
- 两种横屏：黑圆在镜头所在短边，不在充电口
- 180°：黑圆仍在镜头处（逻辑底边）
