# UDC 黑圆：仅前置摄像头使用时显示，钉在镜头所在短边

## 1. 背景

Nubia Z60 Ultra (`cerro`) 屏下前摄。为去掉横屏整侧 cutout 空隙，`patch_cerro_clear_udc_cutout.py` 清空了 `config_mainBuiltInDisplayCutoutRectApproximation`。之后系统自带的 HWC A8 / `DisplayCutoutView` 不再画出可见黑圆。

## 2. 黑圆一开始看不见：显示问题，不是镜头没开

前置 camera id 已是 `"1"`，和 overlay 配置一致。`CameraAvailabilityListener` 的 front-facing 回落只是保险。

真正挡住绘制的是：

1. 清空 bounding rect 后 `DisplayCutoutView.hasCutout()` 为 false → 窗体 `GONE` / `WRAP_CONTENT` 高度 0。
2. HWC decoration 走 **A8 coverage**，不是不透明 RGB 填色。
3. `PRIVATE_FLAG_IS_ROUNDED_CORNERS_OVERLAY` 会把 RGB fill 从截图/合成里藏掉。

实现：`showCameraProtection`（前摄打开）时加一层不用 rounded-corners overlay flag 的 RGB `View` 画黑圆；`hideCameraProtection` 时 `removeView`。不要在 SystemUI 启动时常显。

**多机门闩**：SystemUI `config_plasmaUdcCameraProtect` 默认 **false**。只有 cerro 的 `SystemUIResCerro` RRO 设为 true。别的机编译这份 frameworks 不会出现软件黑圆。不要再用「cutout bounding 为空」当 UDC 检测。

## 3. 横屏 / 180°

WM 对 `TYPE_NAVIGATION_BAR_PANEL` 的 gravity 是**逻辑坐标**。自然顶边（UDC）对应：0→TOP，90→LEFT，180→BOTTOM，270→RIGHT。

误写成 90→RIGHT / 270→LEFT 时，两种横屏都会落在 USB 短边。180 的 BOTTOM 本来就是对的（倒置后镜头在逻辑底边）。转屏时若 overlay 仍在，走 `relayoutPlasmaUdcProtect()`。

## 4. 真相源

| 路径 | 角色 |
|------|------|
| `vendor/auroraos/systemui/patches/patch_udc_camera_protection.py` | ScreenDecorations overlay + 转屏 relayout；仅前摄；bool 门闩 |
| `vendor/auroraos/device/cerro-opt/overlays/SystemUIResCerro/` | cerro RRO：`config_plasmaUdcCameraProtect=true` |
| `devices/nubia/cerro/overlay/SystemUIResCerro/` | 同上，进产品 overlay |
| `vendor/auroraos/systemui/patches/patch_cerro_clear_udc_cutout.py` | 横屏空隙：空 RectApproximation（只改 sm8650 overlay） |

## 5. 验证

- 不开前摄：没有黑圆
- 竖屏开前摄：黑圆在镜头/屏幕上方
- 两种横屏开前摄：黑圆在镜头所在短边，不在充电口
- 180° 开前摄：黑圆仍在镜头处（逻辑底边）
- 关掉前摄：黑圆消失
- 无 `SystemUIResCerro` 的产品：`config_plasmaUdcCameraProtect=false`，开前摄无 Plasma 黑圆
