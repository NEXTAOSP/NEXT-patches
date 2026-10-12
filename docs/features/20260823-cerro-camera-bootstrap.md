# Cerro 相机 bootstrap（多摄 / NubiaCamera 属性）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 |
| 日期 | 2026-08-23 |
| 开关 | `CERRO_CAMERA_BOOTSTRAP=1` |

## 问题

- **仅**努比亚相机（`com.android.camera`）切不了其它镜头；GCam 等第三方相机多摄正常 → HAL/物理镜头无问题，是原厂 App 逻辑依赖 ZTE 属性
- NubiaCamera 在 Android 17 上为 `platform_app_36`，sepolicy 只给旧 `platform_app` 开了 `vendor_zte_prop` → 读不到 `ro.vendor.feature.*`，镜头切换/SAT UI 失效
- 缺 `/data/vendor/camera` 水印与 `dualcam_cali.bin`（应从 persist 种子）
- 缺 `persist.vendor.camera.use_aux=1`（Z60 官方有；主要影响 HAL 对 aux 客户端白名单，努比亚 App 也在列表内）

## 实现

| 路径 | 说明 |
|------|------|
| `vendor/auroraos/device/cerro-opt/configs/camera-init/` | `init.cerro.camera.sh` + `.rc` |
| `vendor/auroraos/device/cerro-opt/sepolicy/private/platform_app_36.te` | **system_ext private** 侧 `get_prop` + transfer HAL |
| `patch_cerro_camera_bootstrap.py` | 写入 `device/nubia/cerro` + `sm8650-common/sepolicy/private` |

## 验证

- 刷机后：`ls /data/vendor/camera/water_mark*.argb`、`dualcam_cali.bin`
- `getprop persist.vendor.camera.use_aux` → `1`
- logcat 无 `avc: denied ... vendor_zte_prop`（com.android.camera）
- 努比亚相机可切换超广角/长焦/非 35mm 模式
