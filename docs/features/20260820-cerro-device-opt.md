# Cerro 设备树优化（掉帧 / 功耗 / 相机）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-20 |
| 开关 | `CERRO_DEVICE_OPT` + `CERRO_OP12_*` / `CERRO_THERMAL_*` / `CERRO_CAMERA_*` / `CERRO_GPU_MOD_*` |
| 上游基线 | ASCP sixteen-qpr2 + `device/nubia/{cerro,sm8650-common}` |

## 1. 用户能看到什么

- 类原生滑动更接近一加 12（减少肉眼掉帧）；轻负载少空烧高刷。
- 相机抢核略减（cpuset）；A16 blob / thermal-engine / **NubiaCamera APK** 经 `extract-nebula-a16-camera-thermal.sh` 后 `YES_CAMERA_A16=1` 写入。
- **不做**：风扇、默认魔改 GPU `.so`、Oplus 专有 HAL。

## 2. 为什么做成补丁

对照 [OP12 waffle](https://github.com/LineageOS/android_device_oneplus_waffle) / [sm8650-common](https://github.com/LineageOS/android_device_oneplus_sm8650-common) 与 cerro：phase/peak 相同，差在 idle timer、smooth_motion、latch、backpressure、scroll_opt/framepacing、perf XML。详见 [`reference/device-trees/COMPARE-op12-cerro-jank.md`](../../reference/device-trees/COMPARE-op12-cerro-jank.md)。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 补丁 | `vendor/auroraos/device/cerro-opt/` |
| apply | `scripts/apply-aurora-cerro-device-opt.sh` |
| 挂载 | `scripts/apply-cerro-lunaris-build.sh` |
| A16 解包 | `scripts/extract-nebula-a16-camera-thermal.sh` |

```bash
bash scripts/apply-all.sh
# 或：bash scripts/apply-aurora-cerro-device-opt.sh
```

幂等：prop / init 用 `AuroraOS:` MARKER；重复 apply 跳过。

## 4. AOSP 落点

| 路径 | 改动 |
|------|------|
| `device/nubia/sm8650-common/vendor.prop` | SF + perf props |
| `device/nubia/cerro/vendor.prop` | idle/power/touch timers |
| `device/nubia/sm8650-common/common.mk` | perf XML PRODUCT_COPY_FILES |
| `device/nubia/sm8650-common/configs/perf/*` | 自 OP12 拷贝 |
| `device/nubia/sm8650-common/rootdir/etc/init.target.rc` | camera cpuset 0-5 |
| `vendor/nubia/.../thermallevel_to_fps.xml` | 144→120 |

## 5. 实现要点

- MARKER：`CERRO_OP12_SF` / `CERRO_OP12_PERF` / `CERRO_CAMERA_CPUSET`
- 不搬 `power-ext-oplus` / `vendor.oplus.hardware.performance-service`
- `CERRO_GPU_MOD_BLOB` / `CERRO_CAMERA_A16_BLOBS` 默认 0，写入需 `YES_*=1`

## 6. 上游更新后

1. `bash scripts/sync-ascp-upstream.sh` + sync `device/nubia/*`
2. `bash scripts/apply-all.sh`
3. 失败记 `docs/TROUBLESHOOTING.md`

## 7. 验证

- `vendor.prop` 含 `set_idle_timer_ms=80`、`use_smooth_motion=1`、`scroll_opt=1`
- `init.target.rc` 含 `cpus 0-5`
- `thermallevel_to_fps.xml` level1–4 为 120
- A16 相机：`vendor/nubia/cerro/proprietary/vendor/lib64/hw/com.qti.chi.override.so`；**全量 CHI feature2 + CAMERA_ICP** 见 [20260822-cerro-camera-a16.md](20260822-cerro-camera-a16.md)；保留 `camxoverridesettings.txt`
- 真机：滑桌面 vs OP12；购物 Web 温度；相机多摄/人像（需刷入 A16 blob 后的包）

### 回滚

| 关开关 | 效果 |
|--------|------|
| `CERRO_OP12_SF=0` | 不再打 SF props（需干净树或手动还原 vendor.prop） |
| `CERRO_OP12_PERF=0` | 跳过 perf XML / scroll_opt |
| `CERRO_CAMERA_A16_BLOBS=0` | 不再 rsync A16 相机 |
| `CERRO_GPU_MOD_*=0` | 默认已关 |

干净重放：`repo sync device/nubia/* vendor/nubia/*` 后 `bash scripts/apply-all.sh`（`CERRO_CAMERA_A16_BLOBS=1` 会 rsync staging；`YES_CAMERA_A16=0` 可跳过）。详见 [20260822-cerro-camera-a16.md](20260822-cerro-camera-a16.md)。

### 魔改 GPU `.so`（默认关）

见 `vendor/auroraos/device/cerro-opt/README.md`：解压模块 → `overlays/gpu-mod-vendor/` → `CERRO_GPU_MOD_BLOB=1 YES_GPU_BLOB=1`。

### A16 extract 工作目录

若用了 `CERRO_A16_WORK=/home/rong/nebula-a16-work`，用完可删以回收约 24G。

## 8. 搜索关键词

`AuroraOS: CERRO_OP12`、`set_idle_timer_ms`、`use_smooth_motion`、`framepacing`、`camera-daemon`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md` — cerro-opt 条目
- `reference/device-trees/COMPARE-op12-cerro-jank.md`
