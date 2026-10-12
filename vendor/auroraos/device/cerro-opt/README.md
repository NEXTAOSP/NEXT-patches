# AuroraOS cerro-opt — device tree patches (truth source)

Apply: `bash scripts/apply-aurora-cerro-device-opt.sh`  
Toggles: `docs/aurora-patch-toggles.md`  
Feature doc: `docs/features/20260820-cerro-device-opt.md`  
Camera A16: `docs/features/20260822-cerro-camera-a16.md`

## Layout

| Path | Role |
|------|------|
| `patches/*.py` | Idempotent prop/init/mk patchers |
| `configs/perf/` | OP12 `perfboostsconfig.xml` + `perfconfigstore.xml` |
| `configs/display/thermallevel_to_fps.xml` | Peak 120 thermal FPS map |
| `overlays/thermal-engine.conf` | Filled by extract script (optional) |
| `overlays/camera-a16/` | A16 camera staging（全量 proprietary-files 相机集 + patchelf V1→V2） |
| `overlays/gpu-mod-vendor/` | Optional Magisk GPU .so tree (default off) |

## GPU mod blobs (default off)

1. Unzip `网络资源/魔改GPU驱动(第二版).zip`
2. Copy `system/vendor/{lib,lib64}` into `overlays/gpu-mod-vendor/`
3. Set `CERRO_GPU_MOD_BLOB=1` and run `YES_GPU_BLOB=1 bash scripts/apply-aurora-cerro-device-opt.sh`
