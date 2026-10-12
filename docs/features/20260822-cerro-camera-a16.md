# Cerro A16 相机 blob 对齐（NubiaCamera / CamX）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-22 |
| 开关 | `CERRO_CAMERA_A16_BLOBS`（`docs/aurora-patch-toggles.md`） |
| 上游基线 | VoltageOS 17 + `device/nubia/cerro` Lineage extract-files |

## 1. 用户能看到什么

- 努比亚相机（`com.android.camera`）应能打开预览，识别多颗镜头，人像/SAT 不再立刻「无法连接相机」。
- 设置路径：系统相机应用（非 GCam / Aperture）。
- **不做**：不替换 `camera.qcom.so` 为单独的 `camera.qcom.sm8650.so`；不热推 vendor HAL；不改 SystemUI。

## 2. 为什么做成补丁

干净 `repo sync vendor/nubia/cerro` 会回到 NebulaAIOS **1.0.26（A15）** blob。A16 类原生必须从 NebulaAIOS 2.0.13 重抽并 `patchelf`，否则 apply 链无法重放。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| staging（blob 真相源） | `vendor/auroraos/device/cerro-opt/overlays/camera-a16/` |
| 文件清单 | `vendor/auroraos/device/cerro-opt/configs/camera-proprietary-files.txt` |
| ELF 修复 | `vendor/auroraos/device/cerro-opt/patches/patch_cerro_camera_elf.py` |
| Soong 安全网 | `vendor/auroraos/device/cerro-opt/patches/patch_cerro_camera_bp_elf.py` |
| APK smali | `vendor/auroraos/device/cerro-opt/patches/nubia-camera-apk/` |
| extract | `scripts/extract-nebula-a16-camera-thermal.sh` |
| apply | `scripts/apply-aurora-cerro-device-opt.sh`（`CERRO_CAMERA_A16_BLOBS=1`） |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` → cerro-opt |

```bash
# 仅当 9008 包尚未解过、或 staging 被删时
bash scripts/extract-nebula-a16-camera-thermal.sh
# 写入 source/vendor/nubia/cerro（apply-all 默认会做）
bash scripts/apply-aurora-cerro-device-opt.sh
```

幂等：`patchelf` 只改仍 NEEDED V1 的 `.so`；`check_elf_files: false` 带 `AuroraOS: CERRO_CAMERA_CHECK_ELF`。`YES_CAMERA_A16=0` 可跳过 rsync。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `vendor/nubia/cerro/proprietary/vendor/lib64/hw/camera.qcom.so` 等 | rsync staging | A16 HAL + CHI feature2 + ZTE node |
| `vendor/nubia/cerro/proprietary/vendor/firmware/CAMERA_ICP.*` | rsync | 与 A16 HAL 配套，A15 ICP 会断连 |
| `vendor/nubia/cerro/proprietary/system/priv-app/NubiaCamera/NubiaCamera.apk` | rsync | `11.0.001-master_newUI.2603241205` |
| `vendor/nubia/cerro/Android.bp` | python | `check_elf_files: false`（勿同时写 V1+V2 shared_libs） |

不要改：`vendor/auroraos/systemui/`、PowerLayers、`camera.qcom.so`←单独改名 sm8650。

## 5. 实现要点

- Lineage `extract-files.py` 把 `allocator-V1-ndk.so` **patchelf 成 V2**。原始 A16 blob 是 V1；Soong 不能在同一模块写 V1+V2。
- 旧 extract 只拷了 `etc/camera` + `lib64/camera` + 少量 HAL，**缺 `com.qti.feature2.*` / `libchifeature2.so` / `CAMERA_ICP.*`**。只打 HAL 会把 A16 CamX 和 A15 CHI 混在一起。
- `libtensorflowlite_gpu_jni` 在 `vendor/nubia/sm8650-common`（`soc_specific: true`），不要再当 axion 重复件删掉。
- `libcsextimpl.so` 官方 vendor/system 都没有，人像不依赖它。

## 6. 上游更新后怎么做

1. `repo sync vendor/nubia/cerro` 后 staging 仍在，跑 `bash scripts/apply-all.sh`
2. 若 staging 被删：先 `extract-nebula-a16-camera-thermal.sh`（WORK 目录约 24G）
3. 失败记 `docs/TROUBLESHOOTING.md`

已知易漂移点：`vendor/nubia/cerro/Android.bp` 由 `setup-makefiles.py` 重生会丢掉 `check_elf_files`；apply 会再打。

## 7. 验证

- `readelf -d source/vendor/nubia/cerro/proprietary/vendor/lib64/hw/camera.qcom.so` 含 `allocator-V2-ndk`，无 V1
- `source/vendor/nubia/cerro/.plasma-camera-a16-applied` 存在
- APK `versionName` 含 `2603241205`（或已 apktool 打过 SettingHighFps）
- 真机：打开努比亚相机 → 切换超广角/长焦 → 人像；logcat 无 `libmfnr_network.so dlopen failed`、无 provider SIGSEGV

## 8. 搜索关键词

`AuroraOS: CERRO_CAMERA_CHECK_ELF`、`allocator-V1-ndk`、`com.qti.feature2.fusion`、`CAMERA_ICP`、`2603241205`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md` — 2026-08-22 cerro 相机 A16 未真正写入
- `docs/features/20260820-cerro-device-opt.md`
- `docs/aurora-patch-toggles.md` — `CERRO_CAMERA_*`
